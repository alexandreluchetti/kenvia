# ADR 0008 — Ciclo do pedido, pagamentos e notificações

- **Status:** aceito (Fase 4)
- **Data:** 2026-12-02

## Contexto

Na Fase 3 o pedido nascia `CONFIRMED` e parava aí; Pix e link de cartão viravam "o restaurante vai enviar os dados". A Fase 4 fecha o ciclo:

- o pedido muda de estado;
- o cliente paga online;
- o pagamento é confirmado pelo provedor;
- dono e cliente ficam sabendo.

O aceite é: um pedido com Pix vira `PAID` quando chega o webhook do sandbox, e o dono recebe o resumo no WhatsApp.

Restrições:

- **Dependências entre módulos:** a `platform` não conhece nichos, e as capabilities e as verticais não dependem da `platform` (ADR 0001).
- **Cálculos:** o LLM nunca calcula nem escreve valores ou códigos.

## Decisão

### 1. Máquina de estados do pedido (`ordering`)

- **Status:**
  - `CREATED → CONFIRMED → PREPARING → OUT_FOR_DELIVERY → DELIVERED`;
  - qualquer estado aberto vai para `CANCELLED`;
  - `DELIVERED` e `CANCELLED` são finais.
- **Pagamento** (independente do status, porque o pedido vai para a cozinha antes de ser pago):
  - `PENDING → PAID | FAILED | PAY_ON_DELIVERY`;
  - `FAILED → PENDING | PAID | PAY_ON_DELIVERY`;
  - `PAY_ON_DELIVERY → PAID`;
  - `PAID → REFUNDED`.
- **Onde ficam as transições:** nos enums (`next()`, `canMoveTo`).
- **Como a mudança é gravada:**
  - por compare-and-set (`update … where status = :de`); uma corrida vira `409`;
  - pedir o estado atual de novo não muda nada e não publica nada (idempotente).
- **Histórico:** a tabela `order_events` (com RLS) guarda `tipo`, `de`, `para`, `ator` (`customer`, `payment` ou `user:<id>`) e o instante.
- **Eventos:** cada mudança publica `OrderStatusChanged` ou `OrderPaymentChanged`, depois do commit.
- **API do painel:**
  - `GET /api/orders/{id}` traz o pedido e o histórico;
  - `PATCH /api/orders/{id}/status`;
  - `PATCH /api/orders/{id}/payment-status` (por exemplo, `PAID` quando o entregador recebe o dinheiro);
  - acesso de owner e atendente.

### 2. Contratos novos em `platform-api`

| Contrato | Quem implementa | Para quê |
|---|---|---|
| `PaymentPort.charge(ChargeRequest)` | `platform` (`ChargeCustomerUseCase`) | Cobrar sem conhecer o provedor |
| `DomainEventPublisher.publish(event)` | `platform` (`VerticalEventDispatcher`) | Entregar eventos à vertical do tenant |
| `Vertical.onEvent(event)` (padrão: ignora) | cada vertical | Reagir a pagamento e a mudança de status |
| `ConversationNotifier` | `platform` (`NotifyConversationUseCase`) | Mandar mensagens fora do turno do agente |
| `ConversationAction.SendToCustomer(text)` | executado pela `platform` | Mensagem literal logo depois da resposta do turno |
| `PaymentStatusChanged` (evento) | publicado pela `platform` | O provedor confirmou, recusou ou estornou |

- **Entrega dos eventos:**
  - síncrona, no escopo do tenant e depois do commit;
  - uma falha no handler é registrada no log e não desfaz nada.
- **Por que não Kafka:** cada evento gera uma ou duas mensagens, que já saem pelo `messages.outbound`. Se surgirem muitos consumidores, um tópico `domain.events` substitui o despachante sem mudar os contratos.
- **Dependência circular:** o despachante resolve o registro de verticais sob demanda (`ObjectProvider`), porque as verticais usam o `OrderUseCases`, que publica eventos.

### 3. Pagamentos (`platform`, provedor plugável)

- **Gateway:** `PaymentProviderGateway`, com a implementação `MercadoPagoPaymentGateway` (REST, `RestClient`).
  - **Pix:** `POST /v1/payments` com `payment_method_id = pix`. A resposta já traz o "copia e cola", o QR e a expiração (30 min).
  - **Cartão:** `POST /checkout/preferences`, só cartões, expira em 2 h. Devolve o `init_point`.
  - **Referência:** o id da cobrança vai como `external_reference` e como `X-Idempotency-Key`.
  - **Sem `MERCADOPAGO_ACCESS_TOKEN`:** entra o `UnconfiguredPaymentGateway`. O pedido é confirmado assim mesmo, e a equipe é avisada para mandar os dados do pagamento.
- **Tabela `payment_charges`** (RLS):
  - campos: referência (o id do pedido), método, status (`PENDING`, `PAID`, `FAILED`, `REFUNDED`), valor, códigos, link e expiração;
  - a linha é gravada antes de chamar o provedor;
  - se o provedor falhar, a cobrança fica `FAILED`.
- **Idempotência:**
  - `charge` devolve a cobrança ainda pagável (`PENDING`, não expirada) com a mesma referência, o mesmo método e o mesmo valor. Pedir de novo nunca cobra duas vezes.
  - Expirou: cria outra.

### 4. Webhook `POST /webhooks/mercadopago?token=…`

1. **Autenticação:** o token na URL é obrigatório. Com `MERCADOPAGO_WEBHOOK_SECRET` configurado, o `x-signature` também é validado: HMAC-SHA256 do manifesto `id:…;request-id:…;ts:…;`.
2. **Filtro:** só interessa `type = payment`. O resto recebe `200 IGNORED`.
3. **Fonte da verdade:** o corpo do webhook não é confiável. O app consulta `GET /v1/payments/{id}` e usa o status, o valor e a `external_reference` de lá. Um webhook forjado ou repetido não marca nada como pago.
4. **Escopo do tenant:** o webhook não traz tenant. A cobrança é encontrada pelo id em escopo de sistema (`callAsSystem`, inevitável aqui), e o resto roda no escopo do tenant dela.
5. **Validações:**
   - um valor pago diferente do cobrado gera `AMOUNT_MISMATCH` e nunca marca o pedido como pago;
   - transições tardias, como `FAILED` depois de `PAID`, são ignoradas.
6. **Idempotência por estado:** o mesmo status de novo devolve `UNCHANGED`, sem evento. Se o Mercado Pago não puder ser lido, o webhook responde `5xx`, e ele tenta de novo.
7. **Status mudou:** o app publica `PaymentStatusChanged`, e a vertical move o pagamento do pedido.

### 5. Fluxo na vertical restaurante (`RestaurantPayments`)

- **`confirm_order`:**
  - avisa o dono com o resumo do pedido (`NotifyStaff`);
  - se o pedido for Pix ou cartão e a taxa for conhecida, cria a cobrança e devolve `SendToCustomer`: o texto do Pix, com valor e validade, e o código sozinho numa mensagem, pronto para copiar;
  - a resposta do modelo sai primeiro, e as mensagens literais logo depois;
  - um "sim" repetido não cobra de novo.
- **Taxa a confirmar:** não há cobrança automática, porque o total ainda não é final. O dono combina a taxa e manda os dados.
- **Tool `create_payment`:** reenvia o Pix ou o link do último pedido (a mesma cobrança, se ainda for pagável). Se o pagamento tinha falhado, gera outro e volta o pedido para `PENDING`.
- **`onEvent`:**
  - **`PaymentStatusChanged`:** muda o pagamento do pedido.
  - **`OrderPaymentChanged`:**
    - `PAID`: o cliente recebe "pagamento recebido", e o dono recebe "pedido pago";
    - `FAILED` vindo do provedor: avisa os dois.
  - **`OrderStatusChanged`** feito pela equipe: avisa o cliente (em preparo, saiu para entrega, entregue, cancelado).
- **Textos:** todos gerados por código (`PaymentText`, `OrderText`). O prompt proíbe o modelo de escrever códigos Pix ou links.
- **Mudança no contrato:** `ConversationResponder.respond` agora devolve a lista ordenada de mensagens do turno (resposta e mensagens literais).

## Consequências

- **Testes:**
  - unitários: transições, cobrança (reuso, expiração, falha), notificação (pago, duplicado, valor errado, referência estranha, status tardio) e assinatura;
  - contrato do adaptador Mercado Pago com `MockRestServiceServer`;
  - tools e `onEvent` da vertical;
  - E2E: pedido Pix pelo WhatsApp, cobrança de R$ 49,00, aviso ao dono, webhook (antes do pagamento, token errado, pago, duplicado), `PAID`, avisos, kanban e histórico, isolamento das tabelas novas. Nos ITs, o Mercado Pago é o `FakePaymentProvider`.
- **Uma conta Mercado Pago para a plataforma toda** (variável de ambiente): serve para o sandbox e o MVP. Em produção, o dinheiro precisa cair na conta de cada restaurante. Os caminhos são credenciais por tenant (cifradas) ou o modelo marketplace (OAuth). Ponto em aberto para antes de ir a produção.
- **E-mail do pagador:** o Pix exige um. Usamos `cliente-<telefone>@example.com`, um domínio reservado que nunca entrega nada (configurável em `kenvia.payments.mercadopago.payer-email-template`).
- **Teste com o sandbox real:** o webhook precisa de URL pública (`KENVIA_PAYMENT_WEBHOOK_BASE_URL`, via túnel). Sem ela, a cobrança é criada e o status só muda pelo webhook configurado no painel do Mercado Pago.
- **Notificações:** o painel em tempo real (WebSocket) fica para a Fase 5. Por enquanto, o dono é avisado pelo WhatsApp.

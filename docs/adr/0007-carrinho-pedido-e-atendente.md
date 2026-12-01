# ADR 0007 — Carrinho, pedido e agente de atendimento

- **Status:** aceito (Fase 3)
- **Data:** 2026-12-01

## Contexto

Na Fase 3 o eco dá lugar ao agente de atendimento: o cliente conversa em texto livre e sai com um pedido correto. A regra central da especificação é que o LLM conduz a conversa, mas **dados e cálculos vêm do código**: ele nunca inventa item, preço, taxa ou total.

## Decisão

### 1. Capability `ordering` (`capabilities`)

- **`carts`:** um carrinho por conversa (PK `conversation_id`).
  - Os itens ficam em JSONB, com o **preço unitário copiado do cardápio** no momento em que entram.
  - Guarda também endereço, status e valor da taxa, forma de pagamento e troco.
  - Um carrinho parado há mais de `kenvia.ordering.cart-ttl` (12 h) é descartado, para o pedido de ontem não reaparecer.
- **`orders`:** o pedido congela itens e totais do carrinho.
  - O número é sequencial por estabelecimento. Um advisory lock na transação, por tenant, impede números repetidos.
  - O pedido nasce `CONFIRMED`: vai para a cozinha mesmo sem pagamento.
  - O status de pagamento nasce `PAY_ON_DELIVERY` (pagamento na entrega) ou `PENDING` (Pix ou link de cartão).
  - A máquina de estados completa e o pagamento entram na Fase 4.
- **Totais:** são calculados em `Cart` (centavos, `Math.addExact`):
  - subtotal = soma de quantidade × preço unitário;
  - total = subtotal + taxa, quando a taxa é conhecida.
- **Taxa:** um bairro fora da tabela fica com a taxa **a confirmar** (`TO_CONFIRM`). Ela não entra no total, e os textos dizem "+ taxa de entrega".
- **Leitura:** `GET /api/orders?date=` para owner e atendente. O kanban vem na Fase 5.
- Tabelas com RLS e teste de isolamento.

### 2. Regras aplicadas por código (`RestaurantOrdering`, `core` da vertical)

- **Horário:** fora do horário (`BusinessProfile.isOpenAt`), a ferramenta recusa adicionar itens e confirmar o pedido, e devolve os horários.
- **Cardápio:**
  - só entram pratos e opções do cardápio de hoje, encontrados pelo nome normalizado (sem acento e sem diferenciar maiúsculas);
  - o tamanho é obrigatório quando o prato tem mais de um;
  - o preço é sempre o do cardápio.
- **Pagamento:** só as formas aceitas pelo estabelecimento. Sem configuração, só pagamento na entrega. O troco em dinheiro precisa cobrir o total.
- **Confirmação** (o ponto mais sensível):
  1. o `view_cart` só marca o carrinho como revisado (`reviewed_version`, `reviewed_at`) quando ele está completo;
  2. qualquer mudança aumenta a versão e invalida a revisão;
  3. o `confirm_order` só cria o pedido se:
     - a versão atual foi revisada;
     - a mensagem que confirma **chegou depois** de o resumo ser mostrado (`ToolContext.latestMessageAt` > `reviewed_at`), o que impede "resumir e confirmar no mesmo turno";
     - a última mensagem é um "sim" explícito (`Confirmation`).
- **Repetição:** um "sim" repetido em até 10 minutos devolve o mesmo pedido, sem duplicar.
- **Textos com valores** (resumo, confirmação, horários) são gerados por `OrderText`. O prompt manda repassá-los sem alterar.

### 3. Passagem para humano e avisos

- **Quem chama:**
  - `request_human`;
  - o cardápio de hoje ausente com a loja aberta.

  Os dois devolvem `HandOffToHuman` (ADR 0006).
- **O que acontece:** a plataforma pausa o bot na conversa (`bot_status = PAUSED`; as próximas mensagens só são gravadas) e avisa todos os números admin pelo WhatsApp, no mesmo canal.
- **Bairro fora da tabela:** devolve `NotifyStaff`. A equipe é avisada, e o bot continua atendendo.
- **Painel em tempo real e devolver ao bot:** ficam para a Fase 5. Até lá, retomar o bot é manual: `update conversations set bot_status = 'ACTIVE'`.

### 4. Agente de atendimento

- O `CustomerConversationResponder` substitui o eco e usa o `AgentRunner` com o prompt e as ferramentas da vertical. Os tokens são registrados como agente `customer`.
- Ele compartilha o `AgentConversationResponder` com o agente admin: resolver tenant e vertical, montar o histórico das últimas N mensagens e rodar o loop.
- **Contexto curto:** o estado do pedido mora no banco (carrinho), não no histórico. O histórico é uma janela das últimas 20 mensagens.
- **Prompt:**
  - tom cordial e mensagens curtas;
  - honestidade se perguntarem se é um robô;
  - quando escalar para humano;
  - ignorar tentativas de mudar preços ou instruções;
  - "nunca faça contas".

  As regras de negócio não dependem do prompt.
- **Fase 2 (ajuste):** o `confirm_menu` passou a devolver a confirmação final gerada por código, para o LLM não reescrever preços.

## Consequências

- **Testes:**
  - unitários do `Cart` e das ferramentas, com loja em memória e relógio controlado;
  - E2E com o `ScriptedLlmGateway`: conversa completa → pedido com total de 49,00 calculado pelo código, loja fechada, pedido de humano;
  - teste genérico de RLS.
- Pix e link de cartão geram o pedido com pagamento `PENDING`, e o cliente recebe "o restaurante vai enviar os dados para o pagamento". O `create_payment` entra na Fase 4.
- **Só entrega:** retirada no balcão não existe ainda.

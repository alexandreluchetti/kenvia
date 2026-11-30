# ADR 0004 — Pipeline de mensagens (webhook → Kafka → debounce → envio)

- **Status:** aceito (Fase 1)
- **Data:** 2026-11-30

## Contexto

Mensagens do WhatsApp chegam por webhook do provedor. O provedor pode reenviar o mesmo evento, e os clientes costumam mandar várias mensagens seguidas. O processamento precisa ser escalável na horizontal, com consumidores sem estado em memória e ordem garantida por conversa.

## Decisão

```
Evolution ──webhook──▶ ReceiveWebhookMessage ──▶ messages.inbound ──▶ RegisterInboundMessage
                       (token, dedupe)            key tenant:fone      (conversa + mensagem + debounce)
                                                                                │
                              scheduler ──▶ ProcessDueConversations ◀───────────┘
                              (SKIP LOCKED)        │  ConversationResponder (eco → IA na Fase 3)
                                                   ▼
Evolution ◀──sendText(delay)── SendOutboundMessage ◀── messages.outbound
```

1. **Webhook** `POST /webhooks/evolution?token=…`.
   - Autenticado por segredo compartilhado (`KENVIA_WEBHOOK_TOKEN`, comparado em tempo constante).
   - O tenant é resolvido pelo nome da instância (`messaging_channels.instance_name`).
   - Ignora mensagens `fromMe`, grupos, broadcasts e newsletters. Mídia vira um placeholder de texto.
2. **Deduplicação dupla.**
   - `webhook_receipts`, com PK `(tenant_id, provider, external_id)`: o insert e a publicação **síncrona** no Kafka ficam na mesma transação. Se o broker cair, o insert sofre rollback e o retry do provedor é aceito depois.
   - `messages`, com unique `(tenant_id, external_id)`: protege contra redelivery do Kafka e contra o caso raro de publicar e cair antes do commit.
3. **Ordem por conversa:** a chave Kafka é `tenantId:customerPhone`.
4. **Debounce sem estado em memória.**
   - Cada mensagem nova empurra `conversations.debounce_until` para `agora + janela` (4 s por padrão), limitado a `pending_since + maxWait` (15 s).
   - Um `@Scheduled` (1 s) faz `SELECT … FOR UPDATE SKIP LOCKED` nas conversas vencidas e marca o bloco como processado (`processed_at`). Várias instâncias da aplicação podem rodar ao mesmo tempo sem processar o mesmo bloco.
   - Se o processamento falhar, o claim é desfeito e a conversa é reagendada (`retry-delay`).
5. **Roteamento no processamento do bloco:**
   - bot pausado: só persiste;
   - ativo: chama o `ConversationResponder` (eco na Fase 1);
   - número administrador: agente admin, previsto para a Fase 2.
6. **Saída:**
   - A mensagem é gravada como `PENDING` e depois sai o evento em `messages.outbound`.
   - O consumer envia com `delay` (indicador "digitando", `typing-delay`) e marca `SENT` ou `FAILED`.
   - Mensagens que já estão `SENT` não são reenviadas.
7. **Erros no Kafka:** `DefaultErrorHandler` com backoff exponencial (~15 s). Depois disso, o evento vai para `<tópico>.dlt` na mesma partição. JSON malformado vai direto para a DLT.
8. **Provedor plugável:** `MessagingGateway` (`provision`, `sendText`). A implementação `EvolutionMessagingGateway` é selecionada por `kenvia.messaging.provider`. O adaptador da WhatsApp Cloud API entra na Fase 6.

## Consequências e limitações conhecidas

- **Dual-write na saída:** grava a mensagem e depois publica o evento. Se a publicação falhar, a mensagem fica `FAILED` e o bloco é reprocessado. Um outbox transacional pode substituir isso se a perda se mostrar relevante.
- **Polling de 1 s:** o debounce tem precisão de cerca de 1 s, aceitável para conversa por WhatsApp.
- `webhook_receipts` cresce sem limite. A limpeza entra com a política de retenção (LGPD) por tenant.
- A Evolution API é **só para testes**: há risco de banimento do número. Em produção comercial, usar a Cloud API oficial.

# ADR 0009 — Painel web e tempo real

- **Status:** aceito (Fase 5)
- **Data:** 2026-12-07

## Contexto

Até a Fase 4, o restaurante só via conversas e pedidos pela API ou pelo WhatsApp do dono. A Fase 5 entrega o painel.

O aceite é: um atendente assume uma conversa, responde pelo painel e devolve ao bot, e os pedidos aparecem em tempo real.

Restrições:

- **Dependências entre módulos:** a `platform` não conhece nichos (ADR 0001). Ela entrega eventos de pedido sem conhecer o tipo `Order`.
- **Multi-tenancy:** um painel nunca recebe nada de outro estabelecimento (ADR 0003).
- **Escala:** os consumidores são stateless, e o estado fica no banco.

## Decisão

### 1. Assumir, responder e devolver (`platform`)

- **Novos campos:** `conversations.assigned_user_id` e `bot_status_changed_at`, e `messages.author_user_id`. A migration `V2026_12_07_01` só adiciona colunas, e as tabelas já têm RLS.
- **Caso de uso `ConversationPanelUseCases`:**
  - **Assumir** (`POST /api/conversations/{id}/take-over`): bot `PAUSED`, com a conversa atribuída ao usuário. Assumir a conversa de outra pessoa passa para quem chamou. É idempotente.
  - **Devolver** (`POST /api/conversations/{id}/hand-back`): bot `ACTIVE`, sem atribuição.
  - **Responder** (`POST /api/conversations/{id}/messages`): só com o bot pausado; com ele ativo, a resposta é `409`. A mensagem é `HUMAN`, com o autor, e sai pelo mesmo `messages.outbound` do bot.
  - **Listar e histórico:** `GET /api/conversations` (por última atividade, com prévia da última mensagem e o campo `admin` para números da equipe) e `GET /api/conversations/{id}/messages?before=&limit=` (paginação para trás).
- **Mensagens com o bot pausado:** são guardadas e descartadas pelo processamento, como antes. Ao devolver, o bot não responde ao que ficou para trás, só às mensagens novas.
- **Atividade:** mensagens de saída também atualizam `last_message_at`, para a lista refletir a conversa.
- **Acesso:** owner e atendente do tenant. O administrador da plataforma não tem painel de conversas (`403`).
- **Aviso de atendimento humano:** o texto enviado ao dono agora manda assumir pelo painel e devolver ao robô no fim.

### 2. Tempo real: STOMP sobre WebSocket

- **Endpoint `/ws`** (WebSocket nativo, sem SockJS, porque todos os navegadores atuais suportam), com broker em memória e **um tópico por tenant**: `/topic/tenants/{tenantId}`.
- **Autenticação:** o handshake é público, porque o navegador não manda headers nele. O JWT vai no frame `CONNECT` (`Authorization: Bearer …`) e é validado pelo mesmo `JwtDecoder` da API. O `PanelStompInterceptor` aplica três regras:
  - `CONNECT`: só owner e atendente de um tenant;
  - `SUBSCRIBE`: só no tópico do próprio tenant;
  - `SEND`: sempre recusado, porque o painel escreve pela API REST.
- **Origens:** `kenvia.panel.allowed-origins` (`KENVIA_PANEL_ALLOWED_ORIGINS`). Como a sessão não usa cookie, uma origem estranha não ganha acesso sem o token.
- **Conteúdo do evento:** só identificadores.

  | Tipo | Quando | Campos |
  |---|---|---|
  | `MESSAGE` | mensagem recebida, escrita (bot ou atendente) ou com status de envio novo | `conversationId`, `messageId` |
  | `CONVERSATION` | bot pausado ou retomado (painel ou `request_human`) | `conversationId` |
  | `DOMAIN_EVENT` | qualquer evento de domínio: `OrderPlaced`, `OrderStatusChanged`, `OrderPaymentChanged`, `PaymentStatusChanged` | `name` |

  O painel recarrega pela API o que o evento tocou. Assim os dados continuam passando pelo RLS e pelas regras de acesso da API, e a `platform` repassa eventos de pedido só pelo nome, sem conhecer o tipo.
- **Novo evento `OrderPlaced`** (`ordering`): publicado depois do commit, para o kanban mostrar o pedido novo na hora.
- **Gateway `PanelNotificationGateway`** (core da `platform`):
  - é chamado depois do commit pelos casos de uso de mensagem e conversa, e pelo `VerticalEventDispatcher` para eventos de domínio;
  - é best effort: nunca lança erro, porque o painel recarrega tudo ao reconectar.
- **Agendador próprio:** os jobs `@Scheduled` (debounce) usam o bean `taskScheduler`, separado do agendador do broker. Um turno lento do agente não atrasa o heartbeat do painel.

### 3. Frontend (`/frontend`)

- **Stack:** React 18, TypeScript e Vite; TanStack Query para os dados; Tailwind 4 com componentes no estilo shadcn/ui (escritos no repositório); `@stomp/stompjs`.
- **Sessão:** o JWT fica no `sessionStorage` da aba e vai no header `Authorization` e no `CONNECT`. Um `401` volta para o login.
- **Telas:**
  - **Pedidos:** kanban por estado do dia escolhido, com status de pagamento, próximo passo, detalhe com histórico, "marcar como pago" e cancelar.
  - **Conversas:** lista, histórico, assumir, responder e devolver ao bot.
  - **Cardápio:** do dia, com criar, editar e copiar de outro dia; o atendente só lê.
  - **Estabelecimento** (owner): dados, horários, formas de pagamento, taxas por bairro, números administradores e equipe.
  - **Plataforma** (admin): estabelecimentos, criar restaurante e QR do WhatsApp.
- **Tempo real:** uma conexão por aba. Cada evento invalida as queries afetadas, e ao reconectar tudo é recarregado. Um selo "Ao vivo" mostra o estado da conexão.
- **Entrega:**
  - em dev, o proxy do Vite repassa `/api` e `/ws`;
  - no compose, o serviço `panel` (nginx) serve o build e repassa `/api` e `/ws` para o app, na mesma origem e sem CORS.

## Consequências

- **Testes:**
  - unitários: caso de uso do painel (8) e interceptor STOMP (5);
  - E2E REST (`ConversationPanelIntegrationTest`): assumir, bot calado, resposta do atendente entregue, histórico com autor, devolver e bot de volta, isolamento entre tenants, `403` para o admin da plataforma, números da equipe marcados;
  - E2E WebSocket (`PanelRealtimeIntegrationTest`), com servidor real: mensagem, pedido (`OrderPlaced`) e assumir chegam ao painel; assinatura no tópico de outro tenant derruba a sessão; conexão sem token, com token inválido ou de admin é recusada;
  - os ITs passaram a subir o app numa porta real (`RANDOM_PORT`);
  - frontend: Vitest (formatação, kanban, invalidação por evento, validação do cardápio e login).
- **Uma instância só:** o broker em memória entrega só aos painéis conectados à mesma instância. Para escalar horizontalmente, troca-se o `StompPanelNotificationGateway` por um fan-out (um tópico Kafka `panel.events` consumido por todas as instâncias, ou um broker relay como RabbitMQ). Os contratos não mudam. Ponto em aberto para antes de rodar mais de uma instância.
- **Token no `sessionStorage`:** é simples, mas fica exposto a XSS. O painel não usa HTML de terceiros. Um refresh token em cookie `HttpOnly` fica para depois.
- **Fora desta fase:**
  - notificação sonora ou do navegador;
  - comanda impressa (Fase 6);
  - abrir e fechar a loja e pausar o bot da loja inteira;
  - canais de notificação habilitáveis por tenant;
  - agente admin com taxas e pedidos do dia pelo WhatsApp.

# Kenvia — contexto para o Claude Code

Plataforma SaaS multi-tenant de atendimento automatizado via WhatsApp. A primeira vertical é restaurante de marmitas. A especificação completa está em `prompt-kenvia.md`; a visão de arquitetura, em `docs/resumo-arquitetura-kenvia.md`; as decisões, em `docs/adr/`.

## Estado atual

- **Fase 0 (Fundação): concluída** e mesclada em `dev`.
- **Fase 1 (Mensageria): concluída** e mesclada em `dev`. Ainda falta o teste manual com um número real (ver "Teste manual do eco").
- **Fase 2 (Cadastro e cardápio): concluída** e mesclada em `dev`. Testada com o Claude real em 2026-12-01 pelo webhook simulado. Falta só o teste com um celular de verdade.
- **Fase 3 (Agente de atendimento): concluída** e mesclada em `dev`. Falta o teste manual com o Claude real (ver "Teste manual do atendimento").
- **Fase 4 (Pedidos, pagamentos e notificações): concluída** e mesclada em `dev`. Falta o teste com o sandbox real do Mercado Pago (ver "Teste manual do pagamento").
- **Fase 5 (Painel): implementada** na branch `feature/phase-5-panel`, aguardando revisão (ver "Teste manual do painel").
- **Próxima: Fase 6 (Impressão e acabamento).** Trabalhar uma fase por vez. Ao fim de cada fase: rodar os testes, atualizar este arquivo e `/docs`, e parar para revisão.

## Comandos

```bash
# Build + todos os testes (unitários, ArchUnit, integração com Testcontainers; exige Docker)
cd backend && mvn -B verify

# Sobe tudo (Postgres, Kafka, Evolution API e app) com um comando
docker compose -f infra/docker-compose.yml up -d --build
# Só a infra, para rodar o backend pela IDE (perfil "local" é o padrão)
docker compose -f infra/docker-compose.yml up -d postgres kafka evolution-api
cd backend && mvn -pl app -am spring-boot:run

# Painel (React): dev server em http://localhost:5173, com proxy de /api e /ws para o backend
cd frontend && npm install && npm run dev
# Testes e build do painel
cd frontend && npm test && npm run build
```

- Painel: no compose, em `http://localhost:${KENVIA_PANEL_PORT:-3000}` (nginx, mesma origem da API). Em dev, o proxy do Vite aponta para `http://localhost:8082` (troque com `KENVIA_BACKEND_URL`).
- Variáveis: copie `infra/.env.example` para `infra/.env`. As portas de host são configuráveis (`KENVIA_DB_PORT`, `KENVIA_APP_PORT`, …). Nesta máquina, 5432 e 8080 já estão ocupadas por outro projeto: use, por exemplo, `KENVIA_DB_PORT=5433` e `KENVIA_APP_PORT=8082`. Rodando pela IDE com outra porta de banco, defina também `KENVIA_DB_URL`.
- Admin local: `admin@kenvia.local` / `admin12345`, criado no startup se não houver nenhum admin. Só para dev.
- Evolution API: `http://localhost:8081` (manager em `/manager`), chave `EVOLUTION_API_KEY`. No primeiro start ela roda migrations (cerca de 40 s).
- Git Bash: para `docker compose exec` com caminhos absolutos (por exemplo, `/opt/kafka/bin/...`), use `MSYS_NO_PATHCONV=1`.

### Teste manual do eco (Fase 1)

Use um número de **teste**: a Evolution não é oficial e há risco de banimento.

1. Suba tudo com o compose.
2. Faça login como admin e pegue o `id` do tenant em `GET /api/platform/tenants`.
3. Chame `POST /api/platform/tenants/{id}/whatsapp/connect` (Bearer do admin). A resposta traz `qrCodeBase64`.
4. Escaneie o QR no WhatsApp do número de teste, em "Aparelhos conectados". Se o QR expirar, repita a chamada, ou use o manager em `http://localhost:8081/manager`.
5. De outro celular, mande mensagens seguidas para esse número. Depois de cerca de 4 s sem mensagens novas chega **uma** resposta `Eco: …` com o bloco inteiro.

### Teste manual do cardápio (Fase 2)

Cada mensagem gera chamadas pagas ao Claude.

1. Defina `ANTHROPIC_API_KEY` em `infra/.env` e suba o app.
2. Como owner do tenant, cadastre o celular do dono: `PUT /api/settings/admin-phones` com `[{"phone":"55DDDNÚMERO","name":"Dono"}]`.
3. Desse celular, mande para o número do bot: `Hoje: frango assado, bife acebolado. P R$18, M R$22, G R$26`. A resposta é o resumo interpretado, e nada é salvo ainda.
4. Responda `ok`. O bot confirma, e `GET /api/catalog/menus/{hoje}` traz o cardápio com `source: WHATSAPP`.

**Sem um segundo celular:** `infra/scripts/simulate-message.ps1 -Admin "<texto>"` envia o webhook da Evolution como se o número admin `5511988887777` (do tenant `marmitaria-teste`) tivesse escrito. O app segue o fluxo real (debounce, agente admin, Claude) e o script mostra a resposta lida do banco. O envio ao WhatsApp fica `FAILED` se o canal não estiver conectado, e isso é esperado. No PowerShell, escape o `$` dos preços: ``R`$18``.

### Teste manual do atendimento (Fase 3)

Cada mensagem gera chamadas pagas ao Claude. Sem `-Admin`, o script fala como o cliente fictício `5521900000001` (troque com `-Phone`).

1. Como owner, configure o estabelecimento (`PUT /api/catalog/profile` com horários que incluam agora e `paymentMethods`) e as taxas (`PUT /api/catalog/delivery-fees`).
2. Garanta o cardápio de hoje (pelo agente admin ou `PUT /api/catalog/menus/{hoje}`).
3. Converse: `.\infra\scripts\simulate-message.ps1 "oi, qual o cardápio?"`, depois peça pratos, passe endereço e forma de pagamento, peça o resumo e responda `sim`.
4. `GET /api/orders` traz o pedido, com o total calculado pelo código.
5. Pedir "um atendente" pausa o bot nessa conversa e avisa os números admin. Para retomar: **Devolver ao bot** no painel, ou `POST /api/conversations/{id}/hand-back`.

### Teste manual do pagamento (Fase 4)

Use só credenciais de **teste** do Mercado Pago. Elas vão no `infra/.env`, nunca no chat nem em arquivo versionado.

1. No painel do Mercado Pago (Suas integrações > aplicação > Credenciais de teste), copie o access token para `MERCADOPAGO_ACCESS_TOKEN`.
2. Para o status mudar sozinho, o Mercado Pago precisa alcançar o app: abra um túnel para a porta do app (por exemplo, `cloudflared tunnel --url http://localhost:8082` ou `ngrok http 8082`) e coloque a URL em `KENVIA_PAYMENT_WEBHOOK_BASE_URL`. Opcional: configure o webhook no painel e copie a assinatura secreta para `MERCADOPAGO_WEBHOOK_SECRET`.
3. Reconstrua e suba o app. Com o perfil aceitando `PIX`, faça um pedido pelo `simulate-message.ps1` escolhendo Pix e responda `sim`. As duas últimas mensagens do bot são o texto do Pix e o código.
4. Pague em sandbox (a cobrança aparece em `payment_charges`), ou use o link de cartão com um cartão de teste do Mercado Pago. O webhook marca o pedido como `PAID` (`GET /api/orders/{id}`), e o cliente e o número admin recebem o aviso.
5. Mude o status com `PATCH /api/orders/{id}/status` (`PREPARING`, `OUT_FOR_DELIVERY`, `DELIVERED`). O cliente recebe cada aviso.

Sem token, o pedido é confirmado assim mesmo, e o dono recebe "não consegui gerar o pagamento online".

### Teste manual do painel (Fase 5)

1. Suba tudo com o compose e abra `http://localhost:3000`, ou rode o backend e `npm run dev` em `frontend/`.
2. Entre como owner. Em **Estabelecimento**, crie um atendente; em outra janela anônima, entre como ele.
3. Mande uma mensagem como cliente (`.\infra\scripts\simulate-message.ps1 "oi"`). A conversa aparece em **Conversas** sem recarregar a página (selo "Ao vivo" no topo).
4. **Assumir conversa**, mande outra mensagem pelo script (o robô fica calado) e responda pelo painel. Com o canal conectado, a resposta chega no WhatsApp; sem canal, fica "não enviada".
5. **Devolver ao bot** e mande outra mensagem: o robô volta a responder.
6. Faça um pedido pelo script (Fase 3). Ele aparece no kanban de **Pedidos** na hora; avance o status pelos botões.

## Fluxo de branches e PRs

- `main`: produção/estável. **Só recebe PR vindo de `dev`.**
- `dev`: integração. **Todo PR de desenvolvimento aponta para `dev`**, inclusive hotfix.
- Branches de trabalho saem de `dev`, com os prefixos `feature/`, `refactor/`, `bugfix/` e `hotfix/`.
- Nunca commitar direto em `main` ou `dev`. Nunca abrir PR de branch de trabalho para `main`.
- O workflow `.github/workflows/pr-target-guard.yml` falha qualquer PR que viole a regra. O CI roda em PRs e pushes para `main` e `dev`.

## Estrutura

```
backend/            Maven multi-módulo (Spring Boot 3.5.x, Java 21), pacote base com.kenvia
  platform-api/     contratos Java puros: Vertical, ToolDefinition, ToolResult/ConversationAction, TenantContext(Holder), PaymentPort, DomainEventPublisher, ConversationNotifier
  platform/         servidor genérico (tenants, usuários, auth/JWT, RLS, mensageria, agentes LLM); NÃO conhece nichos
  capabilities/     blocos reutilizáveis: catalog (Fase 2) e ordering (carrinho e pedidos, Fase 3)
  vertical-restaurant/  RestaurantVertical: prompts e tools do atendente e do agente admin; regras em RestaurantOrdering
  app/              ÚNICO deployável: KenviaApplication, application*.yml, Dockerfile em backend/, testes E2E e ArchUnit
frontend/           painel React + TS + Vite (TanStack Query, Tailwind, componentes estilo shadcn em src/components/ui, STOMP); Dockerfile com nginx
infra/              docker-compose.yml, postgres/init (cria o papel kenvia_app e o banco evolution)
infra/scripts/      simulate-message.ps1: simula mensagens de cliente ou admin pelo webhook, sem celular
docs/adr/           0001 monólito modular · 0002 clean architecture · 0003 multi-tenancy RLS · 0004 pipeline de mensagens · 0005 LLM e agente administrativo · 0006 interface de verticais · 0007 carrinho, pedido e atendente · 0008 pedidos, pagamentos e notificações · 0009 painel e tempo real
.github/workflows/  CI (mvn verify; build e testes do painel)
```

## Regras que não podem ser quebradas

1. **Dependências entre módulos** (garantidas pelos POMs e pelo ArchUnit): `platform` → só `platform-api`; `capabilities` → só `platform-api`; `vertical-*` → `platform-api` + `capabilities`; só o `app` agrega tudo.
2. **4 pacotes por módulo de negócio:** `configuration`, `core` (`domain`/`usecase`/`gateway`/`exception`), `entrypoint`, `dataprovider`.
   - O `core` é Java puro: só `java..`, `com.kenvia.api..` e `..core..`. Use cases são POJOs criados com `new` em `configuration`. Sem `@Transactional`: use `TransactionGateway`.
   - `entrypoint` só chama use cases. `@Entity` só em `dataprovider` (entidades JPA separadas do domínio). `@Configuration` só em `configuration`.
   - As regras estão em `backend/app/src/test/java/com/kenvia/architecture/ArchitectureRules.java`. O self-test prova que elas falham.
3. **Multi-tenancy (ADR 0003):**
   - Toda tabela de negócio nova precisa de `tenant_id` e `ENABLE` + `FORCE ROW LEVEL SECURITY`, com a política `tenant_id = app_current_tenant_id() or app_rls_bypass()`.
   - A aplicação conecta como `kenvia_app` (sem superuser, sem BYPASSRLS). O Flyway roda como owner.
   - Defina o escopo com `TenantContextHolder` **antes** de abrir a transação. Use `callAsSystem` só onde for inevitável.
   - Escreva um teste de isolamento para cada tabela nova.
4. **Migrations** ficam em `<modulo>/src/main/resources/db/migration/<modulo>/` com o nome `V<yyyy>_<MM>_<dd>_<nn>__descricao.sql`. Nunca editar uma migration já aplicada.
5. **Segredos** só por variável de ambiente. O `application-local.yml` tem apenas valores de dev.
6. **Idioma:** código, classes e commits em inglês; textos para o usuário final (mensagens de erro da API, bot) em pt-BR.
7. **O LLM nunca calcula** preço, taxa ou total: tudo vem de tools e código.

## O que existe (Fase 0)

- **Auth:**
  - Login: `POST /api/auth/login {email, password}` devolve um JWT HS256 com as claims `sub`, `tid`, `roles` e `email`.
  - Usuário logado: `GET /api/me`.
  - Admin da plataforma: `GET`/`POST /api/platform/tenants` (cria o tenant e o owner, valida se a vertical existe).
  - Owner: `GET`/`POST /api/users` (usuários do próprio tenant).
  - Erros em `ProblemDetail`.
- **Banco:** `tenants` (com `vertical_config jsonb`) e `users`, ambas com RLS. E-mail único em toda a plataforma.
- **Observabilidade:**
  - Header `X-Correlation-Id` e MDC (`tenantId`, `userId`, `correlationId`).
  - Actuator: `/actuator/health` (com probes) e `/actuator/info`.
  - Logs ECS em JSON no perfil `prod`.
- **Testes:** 205 no backend e 12 no painel, todos passando (o detalhamento por fase está abaixo).

## O que existe (Fase 1, ADR 0004)

- **Webhook:** `POST /webhooks/evolution?token=…`.
  - Público, mas autenticado pelo token.
  - Trata `messages.upsert` e `connection.update`.
  - Deduplica em `webhook_receipts` e publica em `messages.inbound`.
- **Conversas e mensagens:** tabelas `conversations` e `messages` (com RLS).
  - O debounce fica no banco: `debounce_until` e `pending_since` na conversa, `processed_at` na mensagem.
  - O scheduler usa `FOR UPDATE SKIP LOCKED`.
- **Respondedor:** o "cérebro" é o `ConversationResponder`. O eco da Fase 1 virou utilitário de teste; desde a Fase 3 os clientes falam com o `CustomerConversationResponder`. Bot pausado (`bot_status = PAUSED`) só persiste.
- **Saída:**
  - `messages.outbound` é consumido e o envio sai pelo `MessagingGateway`.
  - A implementação é a `EvolutionMessagingGateway`, com `delay` para mostrar "digitando".
  - Os estados da mensagem são `PENDING`, `SENT` e `FAILED`.
  - Quando os retries se esgotam, o evento vai para a DLT `<tópico>.dlt`.
- **Admin:** `POST /api/platform/tenants/{id}/whatsapp/connect`.
  - É idempotente: cria o canal `kenvia-<slug>` e a instância na Evolution, configura o webhook e devolve o QR.
  - `connection.update` atualiza `messaging_channels.status`.
- **Kafka:** chave `tenantId:customerPhone`. Os consumidores definem o escopo de tenant dentro do use case, pelo `tenantId` do evento. As DLTs são criadas no startup (`KafkaAdmin.NewTopics`).
- **Configuração:**
  - `kenvia.messaging.*`: provedor, `webhook-base-url`, `webhook-token`, `typing-delay`, Evolution e tópicos.
  - `kenvia.conversation.debounce.*`: `window` 4 s, `max-wait` 15 s, `poll-interval` 1 s e `retry-delay`.
- **Testes (83 no total):**
  - Unitários dos use cases e do debounce.
  - Contrato do cliente Evolution (`MockRestServiceServer`), com payloads capturados da Evolution 2.3.6 real.
  - Mapper do webhook.
  - E2E com Kafka e Postgres reais: rajada vira um eco só, duplicata é processada uma vez, isolamento das tabelas novas, `fromMe` ignorado, token inválido rejeitado.
  - Nos ITs, o provedor é substituído por `RecordingMessagingGateway`.

## O que existe (Fase 2, ADR 0005)

- **Capability `catalog`** (`capabilities`, migrations em `db/migration/capabilities/`).
  - **Tabelas:** `business_profiles`, `business_hours`, `delivery_fees`, `daily_menus` (itens em JSONB) e `menu_drafts`, todas com RLS.
  - **API do painel** `/api/catalog/*`:
    - `profile` (GET/PUT);
    - `delivery-fees` (GET/PUT, que substitui a lista inteira);
    - `menus/{date}` (GET/PUT);
    - `menus/{date}/copy-from/{source}` (POST).
  - **Permissões:** owner edita e atendente lê, via `@PreAuthorize`. A plataforma liga `@EnableMethodSecurity`.
  - **Dinheiro:** sempre em centavos (`Money`).
- **Números administradores:**
  - `PUT/GET /api/settings/admin-phones` (owner), na tabela `tenant_admin_phones`.
  - A comparação usa `PhoneNumbers.canonical`, que aceita o número com ou sem o 9º dígito.
  - No processamento do bloco, número admin vai para o `AdminConversationResponder`, mesmo com o bot pausado.
- **LLM:**
  - O `core` usa `LlmGateway` e o loop `AgentRunner`, limitado a 8 chamadas por turno.
  - O adaptador `AnthropicLlmGateway` (SDK `anthropic-java` 3.15.0) usa `claude-opus-5-5` com effort `medium`, system com cache e `fallbacks: "default"`.
  - No loop, o turno do assistente é reenviado intacto (`addMessage`), para preservar o thinking.
  - Sem chave, entra o `UnconfiguredLlmGateway`, que responde "indisponível".
  - Tokens por tenant ficam em `llm_usage`.
- **Contratos (`platform-api`):** `Vertical.adminSystemPrompt(ctx)`; `ToolContext.latestUserText`, para regras aplicadas por código.
- **Agente admin (vertical restaurante):**
  - Tools: `get_menu`, `propose_menu` (rascunho e resumo gerado por código em `MenuText`), `confirm_menu` e `discard_menu`.
  - O `confirm_menu` só publica se a última mensagem for um "sim" explícito (`Confirmation`).
  - O rascunho expira em 2 h.
- **Configuração `kenvia.llm.*`:** `ANTHROPIC_API_KEY`, `KENVIA_LLM_MODEL`, `KENVIA_LLM_EFFORT`, `KENVIA_LLM_REFUSAL_FALLBACK`, `max-model-calls` e `history-messages`.
- **Testes:**
  - Unitários: catalog, vertical, `AgentRunner` e roteamento admin.
  - Contrato do adaptador Claude contra um stub HTTP.
  - E2E: fluxo admin completo via WhatsApp e API do catalog, com papéis e RLS. Nos ITs, o LLM é o `ScriptedLlmGateway`.

## O que existe (Fase 3, ADRs 0006 e 0007)

- **Capability `ordering`** (`capabilities`):
  - **Tabelas:** `carts` (um por conversa, itens em JSONB com o preço do cardápio, expira em `kenvia.ordering.cart-ttl` = 12 h) e `orders` (número sequencial por tenant via advisory lock), com RLS.
  - **Totais** calculados em `Cart`, em centavos. Bairro fora da tabela: taxa `TO_CONFIRM`, fora do total.
  - O pedido nasce `CONFIRMED`. O pagamento nasce `PAY_ON_DELIVERY` ou `PENDING` (Pix ou link de cartão).
  - **API:** `GET /api/orders?date=` (owner e atendente).
- **Atendente** (`CustomerConversationResponder`, agente `customer` em `llm_usage`):
  - Compartilha o `AgentConversationResponder` com o agente admin.
  - Executa os `ConversationAction` das tools: `HandOffToHuman` pausa o bot e avisa os números admin (`StaffNotifier`); `NotifyStaff` só avisa.
  - O envio de mensagens do bot passa pelo `OutboundMessageSender`.
- **Contratos (`platform-api`):**
  - `ToolResult.actions` com `ConversationAction` (selado);
  - `ToolContext.customerName` e `ToolContext.latestMessageAt`;
  - `AgentRunner.Result.actions`.
- **Vertical restaurante:**
  - Tools: `get_business_info`, `get_today_menu`, `add_to_cart`, `update_cart_item`, `remove_from_cart`, `view_cart`, `set_delivery_address`, `get_delivery_fee`, `set_payment_method`, `confirm_order` e `request_human`.
  - Regras por código em `RestaurantOrdering`:
    - horário de funcionamento;
    - só itens e opções do cardápio de hoje;
    - formas de pagamento aceitas e troco suficiente;
    - o `confirm_order` exige que a versão atual do carrinho tenha sido mostrada (`view_cart`) **antes** da mensagem que confirma, e um "sim" explícito;
    - um "sim" repetido devolve o mesmo pedido.
  - Textos com valores gerados por `OrderText`.
  - Sem cardápio hoje com a loja aberta: passa para humano.
- **Ajuste da Fase 2:** o `confirm_menu` devolve a confirmação gerada por código, e o prompt admin manda repassá-la sem reescrever preços.
- **Testes:**
  - Unitários: `Cart`, tools de cliente com loja em memória e relógio controlado, `AgentRunner` (ações), responder e `StaffNotifier`.
  - E2E: conversa completa via WhatsApp → pedido de R$ 49,00 calculado pelo código; loja fechada; pedido de humano (pausa e aviso ao dono).
  - Guarda de RLS: toda tabela com `tenant_id` precisa de RLS `ENABLE` + `FORCE` e política.
  - O `ScriptedLlmGateway` faz o papel dos dois agentes por palavras-chave. Mensagens sem palavra-chave viram eco, o que mantém os testes do pipeline.

## O que existe (Fase 4, ADR 0008)

- **Ciclo do pedido** (`ordering`):
  - transições nos enums `OrderStatus` e `PaymentStatus`, gravadas por compare-and-set (corrida: `409`);
  - histórico em `order_events` (com RLS), com ator `customer`, `payment` ou `user:<id>`;
  - eventos `OrderStatusChanged` e `OrderPaymentChanged`, publicados depois do commit.
  - **API:** `GET /api/orders/{id}` (pedido e histórico), `PATCH /api/orders/{id}/status` e `PATCH /api/orders/{id}/payment-status`, para owner e atendente.
- **Contratos (`platform-api`):**
  - `PaymentPort`, `ChargeRequest`, `PaymentCharge`, `PaymentUnavailableException`;
  - eventos: `DomainEventPublisher`, `PaymentStatusChanged`, `Vertical.onEvent`;
  - `ConversationNotifier`;
  - `ConversationAction.SendToCustomer`.
  - `ConversationResponder.respond` agora devolve a lista ordenada de mensagens do turno.
- **Pagamentos (`platform`):**
  - `PaymentProviderGateway`, com as implementações `MercadoPagoPaymentGateway` (Pix por `/v1/payments`, cartão por `/checkout/preferences`) e `UnconfiguredPaymentGateway` (sem token);
  - tabela `payment_charges` (com RLS);
  - `ChargeCustomerUseCase`, idempotente: reusa a cobrança ainda pagável.
- **Webhook** `POST /webhooks/mercadopago?token=…` (`ProcessPaymentNotificationUseCase`):
  - valida o `x-signature` quando há segredo;
  - lê o pagamento na API do Mercado Pago, que é a fonte da verdade;
  - recusa valor divergente;
  - é idempotente por estado.
- **Eventos:** o `VerticalEventDispatcher` entrega cada evento à vertical do tenant, de forma síncrona e no escopo dele. Uma falha é só registrada no log.
- **Configuração `kenvia.payments.*`:** `MERCADOPAGO_ACCESS_TOKEN`, `MERCADOPAGO_WEBHOOK_SECRET`, `KENVIA_PAYMENT_WEBHOOK_BASE_URL` e `KENVIA_PAYMENT_WEBHOOK_TOKEN` (o padrão é o token do webhook de mensagens). Expiração: Pix 30 min, link 2 h.
- **Vertical restaurante** (`RestaurantPayments`, `PaymentText`):
  - o `confirm_order` avisa o dono com o resumo e, para Pix ou cartão com taxa conhecida, manda o Pix (texto e código sozinho) ou o link logo depois da confirmação;
  - taxa a confirmar: não há cobrança automática;
  - tool `create_payment`: reenvia ou gera de novo a cobrança;
  - `onEvent`: pagamento confirmado ou falho avisa o cliente e o dono; mudança de status pela equipe avisa o cliente.
- **Testes:**
  - unitários de pagamento (8), contrato do Mercado Pago (5), assinatura (2), tools e eventos da vertical (6 novos);
  - E2E `PixPaymentOverWhatsAppIntegrationTest`: pedido Pix pelo WhatsApp, aviso ao dono, webhook (antes de pagar, token errado, pago, duplicado), `PAID`, avisos, mudanças de status e histórico, isolamento das tabelas novas. Nos ITs, o Mercado Pago é o `FakePaymentProvider`.

## O que existe (Fase 5, ADR 0009)

- **API de conversas** `/api/conversations` (owner e atendente, `ConversationPanelUseCases`):
  - `GET /` (lista com última mensagem, responsável e flag `admin`), `GET /{id}`, `GET /{id}/messages?before=&limit=`;
  - `POST /{id}/take-over` (pausa o bot e atribui ao usuário), `POST /{id}/hand-back` (volta para `ACTIVE`);
  - `POST /{id}/messages {text}`: resposta humana (`sender_type = HUMAN`, com `author_user_id`), sai pelo `OutboundMessageSender`. Com o bot ativo: `409`.
  - Migration `V2026_12_07_01`: `conversations.assigned_user_id`, `bot_status_changed_at`; `messages.author_user_id`.
- **Tempo real:**
  - STOMP sobre WebSocket nativo em `/ws`, broker simples em memória, um tópico por tenant: `/topic/tenants/{tenantId}`.
  - O JWT vai no frame CONNECT. O `PanelStompInterceptor` só aceita owner e atendente, só deixa assinar o tópico do próprio tenant e recusa SEND.
  - Os eventos (`PanelEvent`: `MESSAGE`, `CONVERSATION`, `DOMAIN_EVENT` com o nome) levam só IDs. O painel invalida as queries e relê pela API.
  - Publicados depois do commit e best-effort (`PanelNotificationGateway`): mensagem recebida, enviada ou falha, assumir/devolver, handoff do bot e todo evento de domínio (inclusive o novo `OrderPlaced`).
  - Origens permitidas: `KENVIA_PANEL_ALLOWED_ORIGINS`. Um `taskScheduler` dedicado mantém os `@Scheduled` fora do pool do broker.
- **Painel** (`frontend/`): login; Conversas (lista, chat, assumir, devolver, responder); Pedidos (kanban por status, detalhe com histórico, marcar pago, cancelar); Cardápio (editar o do dia, copiar de outra data); Estabelecimento (perfil, horários, pagamentos, taxas, números admin, equipe); Plataforma para o admin (tenants e QR do WhatsApp). No compose, serviço `panel` (nginx) na porta `KENVIA_PANEL_PORT`.
- **Testes:**
  - unitários: `ConversationPanelUseCasesTest` (8), `PanelStompInterceptorTest` (5);
  - E2E: `ConversationPanelIntegrationTest` (assumir, responder, devolver, isolamento e números admin marcados) e `PanelRealtimeIntegrationTest` (cliente STOMP real: mensagens e pedido chegam no tópico; outro tenant e token inválido são recusados). Os ITs agora sobem com `RANDOM_PORT`;
  - painel (Vitest): formatação, kanban, invalidações do tempo real, conversão do cardápio e login.

## Pendências e observações para as próximas fases

- **Fase 4, limitações conhecidas:**
  - Uma conta Mercado Pago para a plataforma toda. Antes de produção, o dinheiro precisa cair na conta de cada restaurante: credenciais por tenant (cifradas) ou o modelo marketplace (OAuth).
  - Valor pago divergente só vai para o log; a equipe ainda não é avisada.
  - O e-mail do pagador do Pix é sintético (`cliente-<telefone>@example.com`).
  - Os eventos são síncronos e em memória. Se surgirem muitos consumidores, migrar para um tópico Kafka.
- **Fase 3, limitações conhecidas:**
  - Só entrega; retirada no balcão não existe.
  - O aviso ao admin abre uma conversa com o número como foi cadastrado. Se o WhatsApp entregar o número sem o 9º dígito, ficam duas conversas para a mesma pessoa.
- **Fase 5, limitações conhecidas:**
  - O broker STOMP é o simples, em memória: funciona com uma instância do app. Com mais de uma, trocar por um relay (RabbitMQ) ou publicar os eventos do painel via Kafka (ver ADR 0009).
  - O JWT do painel fica no `sessionStorage` e não há refresh token: expirou, faz login de novo.
  - Sem aviso sonoro nem notificação do navegador para conversa nova ou pedido novo.
  - Não há um botão de abrir ou fechar a loja fora dos horários; só editando os horários.
- **Ainda não dá para fazer pelo WhatsApp:** atualizar taxas, abrir ou fechar a loja, pausar o bot e consultar pedidos do dia. O agente admin diz que ainda não está disponível. Pelo painel, taxas, horários, pausa (assumir conversa) e pedidos do dia já existem.
- **Saída sem outbox:** gravar a mensagem e depois publicar (ver ADR 0004). Avaliar um outbox se houver perda.
- **Retenção (LGPD):** a limpeza de `webhook_receipts` e de mensagens antigas por tenant ainda não existe.
- **Infra AWS** (MSK vs. alternativas): ponto em aberto.
- **Bypass de RLS:** `app.bypass_rls` é uma variável de sessão que a aplicação pode definir. O RLS protege contra bugs de filtro, não contra uma aplicação comprometida.

# Kenvia — contexto para o Claude Code

Plataforma SaaS multi-tenant de atendimento automatizado via WhatsApp. A primeira vertical é restaurante de marmitas. A especificação completa está em `prompt-kenvia.md`; a visão de arquitetura, em `docs/resumo-arquitetura-kenvia.md`; as decisões, em `docs/adr/`.

## Estado atual

- **Fase 0 (Fundação): concluída** e mesclada em `dev`.
- **Fase 1 (Mensageria): implementada** na branch `feature/phase-1-messaging`, aguardando revisão. Falta o teste manual com um número real (ver "Teste manual do eco").
- **Próxima: Fase 2 (Cadastro e cardápio).** Trabalhar uma fase por vez. Ao fim de cada fase: rodar os testes, atualizar este arquivo e `/docs`, e parar para revisão.

## Comandos

```bash
# Build + todos os testes (unitários, ArchUnit, integração com Testcontainers; exige Docker)
cd backend && mvn -B verify

# Sobe tudo (Postgres, Kafka, Evolution API e app) com um comando
docker compose -f infra/docker-compose.yml up -d --build
# Só a infra, para rodar o backend pela IDE (perfil "local" é o padrão)
docker compose -f infra/docker-compose.yml up -d postgres kafka evolution-api
cd backend && mvn -pl app -am spring-boot:run
```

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

## Fluxo de branches e PRs

- `main`: produção/estável. **Só recebe PR vindo de `dev`.**
- `dev`: integração. **Todo PR de desenvolvimento aponta para `dev`**, inclusive hotfix.
- Branches de trabalho saem de `dev`, com os prefixos `feature/`, `refactor/`, `bugfix/` e `hotfix/`.
- Nunca commitar direto em `main` ou `dev`. Nunca abrir PR de branch de trabalho para `main`.
- O workflow `.github/workflows/pr-target-guard.yml` falha qualquer PR que viole a regra. O CI roda em PRs e pushes para `main` e `dev`.

## Estrutura

```
backend/            Maven multi-módulo (Spring Boot 3.5.x, Java 21), pacote base com.kenvia
  platform-api/     contratos Java puros: Vertical, ToolDefinition, TenantContext, TenantContextHolder, DomainEvent
  platform/         servidor genérico (tenants, usuários, auth/JWT, RLS…); NÃO conhece nichos
  capabilities/     blocos reutilizáveis (catalog, ordering); só esqueleto na Fase 0
  vertical-restaurant/  RestaurantVertical (stub) + RestaurantConfig
  app/              ÚNICO deployável: KenviaApplication, application*.yml, Dockerfile em backend/, testes E2E e ArchUnit
infra/              docker-compose.yml, postgres/init (cria o papel kenvia_app e o banco evolution)
docs/adr/           0001 monólito modular · 0002 clean architecture · 0003 multi-tenancy RLS · 0004 pipeline de mensagens
.github/workflows/  CI (mvn verify)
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
- **Testes:** 83 no total (o detalhamento por fase está abaixo).

## O que existe (Fase 1, ADR 0004)

- **Webhook:** `POST /webhooks/evolution?token=…`.
  - Público, mas autenticado pelo token.
  - Trata `messages.upsert` e `connection.update`.
  - Deduplica em `webhook_receipts` e publica em `messages.inbound`.
- **Conversas e mensagens:** tabelas `conversations` e `messages` (com RLS).
  - O debounce fica no banco: `debounce_until` e `pending_since` na conversa, `processed_at` na mensagem.
  - O scheduler usa `FOR UPDATE SKIP LOCKED`.
- **Respondedor:** o "cérebro" é o `ConversationResponder`, hoje o `EchoConversationResponder`. Na Fase 3 entra a IA atrás da mesma interface. Bot pausado (`bot_status = PAUSED`) só persiste.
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

## Pendências e observações para as próximas fases

- **Fase 2:**
  - Números administradores do tenant: o roteamento para o agente admin entra no processamento do bloco (`ProcessDueConversationsUseCase`), antes do respondedor.
  - A capability `catalog` fica em `capabilities` com migrations em `db/migration/capabilities/`.
- **Fase 5:**
  - Notificar o painel em tempo real (mensagens com bot pausado, todas as mensagens).
  - Endpoints para assumir e devolver a conversa (`bot_status`).
- **Saída sem outbox:** gravar a mensagem e depois publicar (ver ADR 0004). Avaliar um outbox se houver perda.
- **Retenção (LGPD):** a limpeza de `webhook_receipts` e de mensagens antigas por tenant ainda não existe.
- **Spring AI vs. abstração própria** para o `LlmGateway`: decidir na Fase 3 (ponto em aberto).
- **Infra AWS** (MSK vs. alternativas): ponto em aberto.
- **Bypass de RLS:** `app.bypass_rls` é uma variável de sessão que a aplicação pode definir. O RLS protege contra bugs de filtro, não contra uma aplicação comprometida.

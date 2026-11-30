# Kenvia — contexto para o Claude Code

Plataforma SaaS multi-tenant de atendimento automatizado via WhatsApp. A primeira vertical é restaurante de marmitas. A especificação completa está em `prompt-kenvia.md`; a visão de arquitetura, em `docs/resumo-arquitetura-kenvia.md`; as decisões, em `docs/adr/`.

## Estado atual

- **Fase 0 (Fundação): concluída**, aguardando revisão.
- **Próxima: Fase 1 (Mensageria).** Trabalhar uma fase por vez. Ao fim de cada fase: rodar os testes, atualizar este arquivo e `/docs`, e parar para revisão.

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
- Evolution API: `http://localhost:8081`, chave `EVOLUTION_API_KEY`.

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
docs/adr/           0001 monólito modular · 0002 clean architecture · 0003 multi-tenancy RLS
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
- **Testes:** 53 no total.
  - Unitários dos use cases.
  - ArchUnit: 11 regras, mais o self-test.
  - Isolamento RLS: 9 testes.
  - API E2E: 8 testes.
- **Kafka:** só no compose; ainda não é usado pelo código (entra na Fase 1).

## Pendências e observações para as próximas fases

- **Fase 1:**
  - Usar `spring-kafka` com chave `tenantId:customerPhone`.
  - Nos consumidores, definir o escopo de tenant antes do use case.
  - No webhook da Evolution, resolver o tenant pela instância e deduplicar pelo ID da mensagem.
- **Spring AI vs. abstração própria** para o `LlmGateway`: decidir na Fase 3 (ponto em aberto).
- **Infra AWS** (MSK vs. alternativas): ponto em aberto.
- **Bypass de RLS:** `app.bypass_rls` é uma variável de sessão que a aplicação pode definir. O RLS protege contra bugs de filtro, não contra uma aplicação comprometida.

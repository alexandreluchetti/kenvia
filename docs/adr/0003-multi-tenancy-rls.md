# ADR 0003 — Multi-tenancy por `tenant_id` + Row-Level Security

- **Status:** aceito (Fase 0)
- **Data:** 2026-11-30

## Contexto

Todos os tenants compartilham o mesmo banco e as mesmas tabelas. Um `WHERE tenant_id = ?` esquecido não pode vazar dados entre empresas.

## Decisão

1. **Toda tabela de negócio tem `tenant_id`** e `ENABLE` + `FORCE ROW LEVEL SECURITY`, com a política:
   ```sql
   using (tenant_id = app_current_tenant_id() or app_rls_bypass())
   with check (tenant_id = app_current_tenant_id() or app_rls_bypass())
   ```
   As funções `app_current_tenant_id()` e `app_rls_bypass()` leem as variáveis de sessão `app.tenant_id` e `app.bypass_rls`.
2. **Dois papéis no Postgres:**
   - *owner* (`kenvia`): roda o Flyway e é dono das tabelas.
   - *runtime* (`kenvia_app`): `LOGIN NOSUPERUSER NOBYPASSRLS`, usado pela aplicação. É criado fora do Flyway (`infra/postgres/init/01-roles.sh` ou pelo DBA). As permissões vêm de `ALTER DEFAULT PRIVILEGES` na primeira migration.
3. **`TenantContextHolder`** (ThreadLocal, em `platform-api`) guarda o escopo da thread: `TenantScope(uuid)`, `SystemScope` ou nenhum.
4. **`TenantAwareDataSource`** envolve o pool Hikari e, a **cada checkout de conexão**, executa `set_config('app.tenant_id', …)` e `set_config('app.bypass_rls', …)`. Os valores são sempre sobrescritos, então uma conexão reaproveitada nunca carrega o tenant anterior.
5. **HTTP:** o `TenantContextFilter`, depois da autenticação JWT, aplica escopo de tenant pela claim `tid` e escopo de sistema para `PLATFORM_ADMIN`. Requisição anônima fica sem escopo.
6. **Sem escopo = nada visível** (fail closed).
7. **Escopo de sistema é explícito e raro:** login (o tenant ainda não é conhecido), operações do admin da plataforma e a checagem de unicidade global do e-mail.
8. Os gateways ainda filtram por `tenant_id` quando faz sentido (defesa em profundidade). O RLS é a garantia.

### Regra importante

O escopo precisa estar definido **antes** de abrir a transação ou a conexão. Mudar o escopo dentro de uma transação já aberta não tem efeito até o próximo checkout. Em consumidores Kafka (Fase 1), defina o escopo antes de chamar o use case.

### Convenção de migrations

Todas ficam em `src/main/resources/db/migration/<modulo>/`, com versão em data: `V2026_11_30_01__descricao.sql`. Assim módulos diferentes não colidem no histórico único do Flyway. O Flyway usa conexão própria (`spring.flyway.url/user/password`), fora do pool tenant-aware.

## Testes

`TenantIsolationIntegrationTest` (Testcontainers, com os mesmos papéis de produção) prova:

- o papel da aplicação não é superusuário nem tem BYPASSRLS;
- `findAll()` e SQL cru, sem filtro, só retornam linhas do tenant corrente;
- sem escopo, nada é visível;
- não é possível inserir nem atualizar linhas de outro tenant.

`AuthAndTenantApiIntegrationTest` prova o mesmo via HTTP/JWT.

## Consequências

- Usuários `PLATFORM_ADMIN` têm `tenant_id NULL` e só aparecem em escopo de sistema.
- O e-mail é único na plataforma inteira, então o login não precisa do tenant.

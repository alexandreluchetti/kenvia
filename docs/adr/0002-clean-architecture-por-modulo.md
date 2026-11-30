# ADR 0002 — Clean Architecture com 4 pacotes por módulo

- **Status:** aceito (Fase 0)
- **Data:** 2026-11-30

## Decisão

Todo módulo de negócio (`platform`, `capabilities`, `vertical-*`) tem exatamente estes pacotes de primeiro nível:

| Pacote | Conteúdo | Regras |
|---|---|---|
| `core` (`domain`, `usecase`, `gateway`, `exception`) | Regra de negócio | Só depende de `java..`, `com.kenvia.api..` e de outro `core`. Sem anotações de framework. |
| `entrypoint` | Controllers, webhooks, consumidores, filtros HTTP, handlers de tools, DTOs | Chama use cases; nunca `dataprovider`. |
| `dataprovider` | Implementações dos gateways: JPA (entidades separadas do domínio), clientes externos | Não depende de `entrypoint`. `@Entity` só aqui. |
| `configuration` | `@Configuration`: instancia use cases (via `new`), segurança, DataSource, propriedades | `@Configuration` só aqui. |

### Detalhes adotados

- **Use cases são POJOs** instanciados em `*UseCaseConfiguration`. Os testes unitários usam gateways mockados, sem contexto Spring.
- **Transações:** o core usa o gateway `TransactionGateway` (implementado com `TransactionTemplate`), em vez de `@Transactional`.
- **Escopo de tenant:** o core pode usar `TenantContextHolder` (de `platform-api`, Java puro) para declarar quando uma operação roda em escopo de sistema (login, admin da plataforma).
- **Entidades JPA** implementam `Persistable` com flag `isNew`, porque os IDs (UUID) são gerados no domínio. Isso evita o `SELECT` antes do `INSERT`.
- **Filtros HTTP** (`TenantContextFilter`, `CorrelationIdFilter`) ficam em `entrypoint` e são instanciados/registrados em `configuration`, sem `@Component` (evita registro duplo).

### Garantia

`ArchitectureTest` aplica as regras de `ArchitectureRules` às classes de produção e quebra o build. `ArchitectureRulesSelfTest` prova que as regras **falham** com fixtures propositalmente erradas: um `core` que importa Spring e um `entrypoint` que acessa `dataprovider`.

## Consequências

Mais classes (gateways, mappers, DTOs), em troca de um core testável e independente de framework.

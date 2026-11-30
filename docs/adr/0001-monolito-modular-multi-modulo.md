# ADR 0001 — Monólito modular em multi-módulo Maven

- **Status:** aceito (Fase 0)
- **Data:** 2026-11-30

## Contexto

A IA chama ferramentas (tools) da vertical várias vezes por mensagem. Separar plataforma, capacidades e verticais em serviços diferentes traria latência de rede, transações distribuídas e custo operacional sem benefício no volume do MVP.

## Decisão

Um único deployável (`backend/app`) que agrega módulos Maven com fronteiras garantidas pelo compilador:

| Módulo | Pode depender de |
|---|---|
| `platform-api` | nada (Java puro) |
| `platform` | `platform-api` |
| `capabilities` | `platform-api` |
| `vertical-restaurant` | `platform-api`, `capabilities` |
| `app` | todos |

- A classe `@SpringBootApplication` fica no pacote raiz `com.kenvia`, para o scan de componentes, entidades e repositórios cobrir todos os módulos.
- Verticais implementam `com.kenvia.api.vertical.Vertical` e são registradas como bean na própria `configuration`. A plataforma as descobre (`SpringVerticalRegistry`). Uma vertical nova é só um módulo novo mais uma dependência no `app/pom.xml`.
- Testes ArchUnit (`app/src/test/.../architecture`) reforçam as mesmas regras no nível de pacote: `platform` não conhece `capabilities`/`vertical`, verticais não importam `com.kenvia.platform..`.

## Consequências

- Deploy e escala acoplados. Uma extração futura é possível porque a comunicação entre módulos já passa por `platform-api` e eventos.
- Migrations de todos os módulos compartilham um único histórico do Flyway (ver ADR 0003).

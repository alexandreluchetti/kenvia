# ADR 0006 — Interface de verticais (novos nichos sem alterar a plataforma)

- **Status:** aceito (Fase 3)
- **Data:** 2026-12-01

## Contexto

O Kenvia começa com restaurantes de marmita, mas precisa receber outros nichos (clínicas, salões…) sem mexer na `platform`. A especificação (§11) pede que a interface `Vertical` seja documentada na Fase 3, quando os dois agentes (atendimento e administrativo) passam a existir.

## Decisão

### 1. Contrato em `platform-api`

Uma vertical é um módulo Maven `vertical-<nicho>` que registra um bean `Vertical`:

```java
public interface Vertical {
    String id();                                 // "restaurant": gravado no tenant
    String systemPrompt(TenantContext ctx);      // atendente (clientes)
    List<ToolDefinition> customerTools();        // ferramentas do atendente
    String adminSystemPrompt(TenantContext ctx); // agente administrativo (números admin)
    List<ToolDefinition> adminTools();           // ferramentas do agente admin
    Class<?> configType();                       // configuração própria (JSONB no tenant)
}
```

- **`ToolDefinition`:** nome, descrição, JSON Schema dos argumentos e `ToolHandler`.
- **`ToolContext`**, que o handler recebe:
  - tenant e conversa;
  - telefone e nome do cliente;
  - `latestUserText`, o texto do turno;
  - `latestMessageAt`, quando a última mensagem do turno chegou.

  É o que permite aplicar regras **por código** (confirmação explícita, "o cliente viu o resumo antes de confirmar").
- **`ToolResult`:** conteúdo e flag de erro, mais uma lista de **`ConversationAction`**, os efeitos colaterais que só a plataforma sabe executar:
  - `HandOffToHuman(reason)`: pausa o bot na conversa e avisa a equipe;
  - `NotifyStaff(message)`: avisa a equipe sem pausar.

  A vertical descreve o que precisa acontecer; a plataforma executa depois do turno (`CustomerConversationResponder`). Assim a vertical não depende da `platform`, nem para pausar o bot nem para mandar mensagem ao dono.

### 2. O que a plataforma faz por qualquer vertical

| Responsabilidade | Onde |
|---|---|
| Webhook, deduplicação, Kafka, debounce | `platform` (ADR 0004) |
| Escolher o agente: número admin → admin; demais → atendente; bot pausado → só grava | `ProcessDueConversationsUseCase` |
| Montar o histórico, rodar o loop LLM ↔ ferramentas, registrar tokens | `AgentConversationResponder` + `AgentRunner` |
| Executar `ConversationAction` (pausar o bot, avisar os números admin) | `CustomerConversationResponder` + `StaffNotifier` |
| Isolamento por tenant (RLS) e escopo durante as ferramentas | `TenantContextHolder` (ADR 0003) |

### 3. O que a vertical faz

- **Prompts:** os dois prompts, em pt-BR. Para o prefixo do prompt continuar cacheável, só a data entra no texto; o que muda a toda hora (aberto agora?) vem das ferramentas.
- **Ferramentas:**
  - os handlers ficam em `entrypoint/vertical` e só convertem argumentos e textos;
  - as regras ficam no `core` da vertical (ex.: `RestaurantOrdering`), que usa as capabilities (`catalog`, `ordering`).
- **Textos com valores:** são gerados por código (`MenuText`, `OrderText`). O LLM só repassa o texto.

### 4. Como criar uma vertical nova

1. Criar o módulo `vertical-<nicho>`, dependendo só de `platform-api` e `capabilities` (o ArchUnit e os POMs garantem isso).
2. Implementar `Vertical` com um `id()` novo e registrar o bean num `@Configuration` do módulo.
3. Reaproveitar ou criar capabilities (por exemplo, `scheduling` para agendas). Tabelas novas seguem a ADR 0003: `tenant_id`, RLS `ENABLE` + `FORCE`, política padrão e teste de isolamento. O teste `everyTenantTableHasForcedRowLevelSecurity` falha se alguma tabela com `tenant_id` ficar sem RLS.
4. Adicionar o módulo como dependência do `app`.
5. Criar tenants com `verticalId = "<id>"`. A plataforma valida se a vertical existe.

Nada disso altera a `platform`.

## Consequências

- Os efeitos colaterais formam um conjunto fechado (`sealed`). Um efeito novo (por exemplo, "agendar retorno") exige mudar `platform-api` e a plataforma. Isso é aceitável: são capacidades da plataforma, não da vertical.
- A vertical restaurante continua chamando use cases das capabilities direto dos handlers nas ferramentas simples (`get_menu`). As regras ficam no `core`.

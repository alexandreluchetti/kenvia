# ADR 0005 — LLM plugável e agente administrativo

- **Status:** aceito (Fase 2)
- **Data:** 2026-12-01

## Contexto

A Fase 2 exige que o dono atualize o cardápio mandando texto livre pelo WhatsApp: o LLM interpreta, o bot devolve o resumo e só salva depois de uma confirmação explícita. O ponto em aberto "Spring AI vs. abstração própria" (resumo de arquitetura, §10) precisava de decisão nesta fase.

## Decisão

### 1. Abstração própria (`LlmGateway`) com o SDK oficial da Anthropic

- O `core` conhece só tipos neutros: `LlmRequest`, `LlmReply`, `LlmToolCall`, `LlmToolOutcome`, `LlmTokenUsage` e `LlmStop`.
- O loop de agente é o `AgentRunner` (modelo → tools → modelo…), em Java puro e testado sem Spring.
- O adaptador `AnthropicLlmGateway` (dataprovider) usa `com.anthropic:anthropic-java` (Messages API, loop manual).
- **Por que não Spring AI:**
  - precisamos controlar o loop: limite de chamadas, regras de negócio nas tools, registro de tokens por tenant por chamada;
  - precisamos reenviar o turno do assistente **sem alteração**: no Opus 5.5 o thinking é sempre ligado e os blocos de thinking/tool_use precisam voltar intactos;
  - a abstração extra do Spring AI atrapalharia nesses dois pontos.
- Trocar de provedor continua sendo implementar `LlmGateway`.
- **Sessão:** o adaptador guarda o builder da requisição e faz `addMessage(response)` a cada volta. Thinking e tool_use voltam idênticos, e o `core` nunca vê esses blocos.
- **Modelo padrão:** `claude-opus-5-5`, com effort `medium` (o padrão do modelo, definido explicitamente). Ambos são configuráveis (`KENVIA_LLM_MODEL`, `KENVIA_LLM_EFFORT`).
- **Prompt caching:** o system prompt vai com `cache_control`. O prefixo (tools + system) é estável durante o dia.
- **Recusas:**
  - `fallbacks: "default"` com o beta `server-side-fallback-2026-07-01`; desligável em `KENVIA_LLM_REFUSAL_FALLBACK=false`;
  - além disso, `stop_reason = refusal` vira uma resposta neutra.
- **Erros:**
  - 4xx (exceto 408/409/429) viram `LlmUnavailableException`: não adianta tentar de novo, o agente responde "indisponível";
  - 429/5xx/rede são transitórios: o SDK tenta 2 vezes e o bloco é reagendado (`retry-delay`).
- **Sem chave** (`ANTHROPIC_API_KEY` vazia): `UnconfiguredLlmGateway`. Os agentes respondem "indisponível" em vez de falhar.
- **Tokens:** a tabela `llm_usage` (com RLS) guarda uma linha por chamada (input, output, cache read/write, modelo, agente). É a base da cobrança por volume.

### 2. Roteamento de números administradores

- Ficam em `tenant_admin_phones` (platform), gerenciados pelo owner em `PUT /api/settings/admin-phones`.
- **9º dígito:** a comparação usa `PhoneNumbers.canonical`. Celulares brasileiros chegam do WhatsApp com ou sem o 9º dígito; os dois casos casam.
- **No processamento do bloco (debounce):**
  - número administrador vai para o `AdminConversationResponder`, mesmo com o bot pausado;
  - os demais números vão para o respondedor de clientes (eco até a Fase 3).
- O agente admin usa `Vertical.adminSystemPrompt(ctx)` e `Vertical.adminTools()` (contrato novo em `platform-api`), com as últimas 20 mensagens da conversa como contexto.

### 3. Cardápio com confirmação garantida por código

- **Tools da vertical restaurante:**
  - `propose_menu` grava um **rascunho** (`menu_drafts`, um por tenant, expira em 2 h) e devolve um resumo **gerado por código** (`MenuText`). Os preços mostrados são exatamente os que serão salvos;
  - `confirm_menu` publica o rascunho;
  - `get_menu` e `discard_menu` completam o conjunto.
- **"Só salva após confirmar" é regra de código, não do LLM.** `ToolContext` passou a carregar `latestUserText`, e o `confirm_menu` só publica se a última mensagem do administrador for um "sim" explícito (`Confirmation.isExplicitYes`). Mensagens com negação ou correção são recusadas.
- **Validação:** preços em centavos (`Money`), itens e opções sem duplicata, preço > 0 e data não passada. Os erros voltam ao modelo como tool error, para ele pedir a correção.

### 4. Capability `catalog`

- **Tabelas** (com RLS, sem FK para outros módulos): `business_profiles`, `business_hours`, `delivery_fees` (chave normalizada sem acento), `daily_menus` (itens em JSONB, substituição do dia inteiro) e `menu_drafts`.
- **API do painel** `/api/catalog/*`:
  - `profile` e `delivery-fees`;
  - `menus/{date}` e `menus/{date}/copy-from/{source}`.
- **Autorização:** por `@PreAuthorize` (owner edita, atendente lê). A plataforma ativa `@EnableMethodSecurity` e não precisa conhecer as rotas dos módulos.
- **Transações:** a capability tem o próprio `CatalogTransactionGateway`, para não depender da `platform`.

## Consequências

- O teste de contrato `AnthropicLlmGatewayContractTest` fixa o formato real da requisição (system com cache, tools, effort, fallbacks, reenvio do thinking com assinatura, `tool_result`) contra um stub HTTP.
- Os testes E2E usam `ScriptedLlmGateway`.
- O teste com o Claude real é manual e exige `ANTHROPIC_API_KEY`, que tem custo.
- O agente de atendimento (Fase 3) reutiliza o `AgentRunner`, o `LlmGateway` e o registro de tokens: falta só o prompt e as tools de cliente da vertical.

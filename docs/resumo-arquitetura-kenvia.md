# Kenvia — Resumo de arquitetura para avaliação

> Documento de visão técnica para revisão por engenharia antes do início da implementação.

## 1. O que é

Plataforma **SaaS multi-tenant** de atendimento automatizado via WhatsApp para pequenas e médias empresas. Um único servidor concentra toda a lógica; cada empresa cliente (tenant) é diferenciada por cadastro, configuração e **vertical** (nicho de negócio), nunca por deploys separados.

O atendimento combina **IA conversacional** (LLM) com **dados e cálculos determinísticos** feitos em código: o LLM entende o cliente e conduz a conversa; cardápio, preços, taxas, totais e cobranças vêm sempre de ferramentas (*tool calling*) que consultam o banco e APIs. O LLM nunca inventa preço ou item.

**Primeira vertical: restaurante de marmitas.** O bot apresenta o cardápio do dia, monta o pedido, coleta o endereço, informa a taxa de entrega, oferece Pix automático, link de cartão ou pagamento na entrega, confirma o pedido e o envia ao restaurante (painel, WhatsApp do dono e impressora). O dono atualiza o cardápio mandando mensagem para o próprio bot. Atendentes podem pausar o bot e assumir a conversa pelo painel.

**Modelo de negócio previsto:** assinatura mensal por empresa, com possível cobrança por volume (mensagens/tokens) no futuro.

## 2. Stack

| Camada | Escolha |
|---|---|
| Backend | Java 21, Spring Boot 3, Maven multi-módulo; pacote base `com.kenvia` |
| Arquitetura | Monólito modular, **um único deployável**; Clean Architecture em cada módulo |
| Banco | PostgreSQL + Flyway; multi-tenancy por `tenant_id` + Row-Level Security; JSONB para configs por vertical |
| Mensageria | Apache Kafka (KRaft; Docker no ambiente local) |
| LLM | Plugável; inicial: Claude (Anthropic), via Spring AI ou abstração própria |
| WhatsApp | Plugável; inicial: Evolution API (não oficial, só para testes); produção: WhatsApp Business Cloud API (oficial) |
| Pagamentos | Plugável; inicial: Mercado Pago (Pix + link de cartão) |
| Painel | React + TypeScript + Vite, TanStack Query, Tailwind/shadcn; tempo real via WebSocket (STOMP) |
| Auth | Spring Security + JWT; papéis `PLATFORM_ADMIN`, `TENANT_OWNER`, `TENANT_ATTENDANT` |
| Infra | `docker compose` no MVP; alvo AWS (a definir) |
| Testes | JUnit 5, Testcontainers, ArchUnit |

## 3. Módulos

```
backend/
├── platform-api/         contratos (Java puro)
├── platform/             servidor principal genérico
├── capabilities/         blocos de negócio reutilizáveis
├── vertical-restaurant/  nicho restaurante
└── app/                  único deployável
```

```mermaid
graph TD
    app --> platform
    app --> capabilities
    app --> vertical-restaurant
    platform --> platform-api
    capabilities --> platform-api
    vertical-restaurant --> platform-api
    vertical-restaurant --> capabilities
```

Regra central: **`platform` nunca depende de nenhuma vertical.** As dependências são garantidas pelos `pom.xml`.

| Módulo | Responsabilidade | Pode depender de |
|---|---|---|
| `platform-api` | Contratos entre as partes | nada |
| `platform` | O que vale para qualquer empresa | `platform-api` |
| `capabilities` | Regras de negócio compartilhadas por alguns nichos | `platform-api` |
| `vertical-restaurant` | O que é específico de restaurante | `platform-api`, `capabilities` |
| `app` | Montagem e inicialização | todos |

### 3.1 platform-api — contratos

Interfaces, records e eventos, sem lógica nem Spring. Quebra o ciclo plataforma ↔ vertical: ambos dependem dele, nenhum depende do outro.

- `Vertical`: interface implementada por cada nicho.
- `ToolDefinition`: nome, descrição, schema de parâmetros e handler de uma ferramenta da IA.
- `TenantContext` / `ToolContext`: tenant, conversa e cliente.
- Eventos: `OrderConfirmed`, `HumanRequested`, `PaymentRequested`.
- Portas para a vertical acionar a plataforma: `PaymentPort`, `HandoffPort`.

```java
public interface Vertical {
    String id();                              // "restaurant"
    String systemPrompt(TenantContext ctx);
    List<ToolDefinition> customerTools();
    List<ToolDefinition> adminTools();
    Class<?> configType();                    // persistido em JSONB
}
```

### 3.2 platform — servidor principal

Motor genérico; não conhece nenhum nicho.

- **Tenants e usuários:** cadastro, vertical do tenant, login, isolamento (RLS).
- **Mensageria:** webhook do provedor, deduplicação por ID, debounce de mensagens seguidas, Kafka inbound/outbound, envio. Provedor atrás de `MessagingGateway`.
- **Conversas:** histórico, estado, pausa do bot e atendimento humano.
- **Orquestração da IA:** `VerticalRegistry` resolve a vertical do tenant; executa o ciclo LLM → tool → LLM; registra tokens por tenant.
- **Pagamentos:** `PaymentGateway`, cobranças, webhook de confirmação.
- **Notificações:** painel (WebSocket), WhatsApp do dono, impressora.
- **API do painel:** endpoints REST genéricos.

### 3.3 capabilities — blocos reutilizáveis

Regra de negócio genérica, sem conhecimento de WhatsApp, conversa ou IA.

- `catalog`: perfil do estabelecimento (horários, endereço, formas de pagamento, taxas por bairro) e catálogo por data (itens, variações, preços).
- `ordering`: carrinho, pedido, cálculo de total, máquina de estados; publica `OrderConfirmed`.
- `scheduling` (futuro): agenda para clínicas e salões.

### 3.4 vertical-restaurant — nicho restaurante

Implementa `Vertical` (`RestaurantVertical`) e traduz o domínio de restaurante para as capabilities.

- Prompt do atendente (tom, horário de funcionamento, escalonamento).
- Ferramentas do cliente: `get_business_info`, `get_today_menu`, `add_to_cart`, `update_cart_item`, `remove_from_cart`, `view_cart`, `set_delivery_address`, `get_delivery_fee`, `set_payment_method`, `confirm_order`, `create_payment`, `request_human`.
- Ferramentas do dono: atualizar cardápio por texto livre (com confirmação), abrir/fechar loja, pausar bot, consultar pedidos.
- `RestaurantConfig` (JSONB): tamanhos de marmita, troco, tempo médio de entrega etc.

### 3.5 app — montagem

Único módulo com `@SpringBootApplication`. Contém `application.yml` (perfis `local`/`prod`), Dockerfile e testes de ponta a ponta. Nova vertical = nova dependência no `pom.xml`.

## 4. Clean Architecture em cada módulo

Todo módulo com regra de negócio usa quatro pacotes:

| Pacote | Conteúdo |
|---|---|
| `core` | `domain`, `usecase`, `gateway` (interfaces de saída), `exception`. **Java puro**, sem Spring/JPA/SDKs. |
| `entrypoint` | Controllers REST, webhooks, consumidores Kafka, WebSocket, handlers de tools; DTOs e mappers. Só chama use cases. |
| `dataprovider` | Implementações dos gateways: JPA (entidades separadas do domínio), clientes Evolution/Cloud API, LLM, Mercado Pago, produtores Kafka. |
| `configuration` | `@Configuration` do Spring: instancia use cases, segurança, Kafka, propriedades. |

Todas as dependências apontam para o `core`. Testes ArchUnit quebram o build em caso de violação. Use cases têm testes unitários puros com gateways mockados.

## 5. Fluxo de uma mensagem

```mermaid
sequenceDiagram
    participant C as Cliente (WhatsApp)
    participant W as Evolution API
    participant P as platform
    participant K as Kafka
    participant L as LLM (Claude)
    participant V as vertical-restaurant
    participant Cap as capabilities

    C->>W: "Quero uma marmita"
    W->>P: webhook
    P->>K: messages.inbound (chave tenant:telefone)
    K->>P: consumo + debounce
    P->>L: prompt da vertical + histórico + tools
    L->>P: tool call get_today_menu
    P->>V: executa handler
    V->>Cap: GetCatalogForDateUseCase
    Cap-->>V: itens e preços
    V-->>P: resultado da tool
    P->>L: resultado
    L-->>P: resposta final
    P->>K: messages.outbound
    K->>W: envio
    W->>C: cardápio do dia
```

Detalhes:

1. **Entrada:** webhook validado e deduplicado → Kafka `messages.inbound`, chave `tenantId:telefone` (ordem por conversa).
2. **Roteamento:** número administrador → agente administrativo; bot pausado → só persiste e notifica o painel; caso contrário → agente de atendimento.
3. **IA:** ciclo de tool calling até a resposta final; histórico resumido para controlar contexto.
4. **Saída:** `messages.outbound` → adaptador, com atraso e indicador de "digitando".
5. **Confirmação de pedido:** `confirm_order` (vertical) → `ConfirmOrderUseCase` (capabilities) calcula total e publica `OrderConfirmed` → plataforma gera cobrança se Pix/cartão e notifica painel, dono e impressora. O pedido vai para a cozinha mesmo sem pagamento (pagamento na entrega é permitido).

## 6. Pedidos e pagamentos

- Estados do pedido: `CREATED → CONFIRMED → PREPARING → OUT_FOR_DELIVERY → DELIVERED`, além de `CANCELLED`.
- Status de pagamento independente: `PENDING`, `PAID`, `PAY_ON_DELIVERY`, `REFUNDED`, `FAILED`.
- Taxa de entrega: tabela por bairro cadastrada pelo restaurante; bairro ausente → humano confirma.

## 7. Requisitos não funcionais

- Isolamento de tenant no banco (RLS), coberto por testes.
- Idempotência em todos os webhooks.
- Logs estruturados com `tenantId`, `conversationId`, correlation ID; Actuator.
- Segredos via variáveis de ambiente.
- LGPD: dados mínimos do cliente final e retenção configurável por tenant.
- Consumidores stateless, estado no banco → escala horizontal.
- Bot responde com honestidade se perguntado se é um robô; proteção contra prompt injection.

## 8. Plano de implementação

Desenvolvimento assistido por Claude Code, uma fase por vez, com revisão ao final de cada uma.

| Fase | Entrega | Critério de aceite |
|---|---|---|
| 0 — Fundação | Multi-módulo, docker compose, Clean Architecture, ArchUnit, Flyway, tenants, JWT, RLS, CI | App sobe com um comando; tenant não vê dados de outro; ArchUnit valida camadas |
| 1 — Mensageria | Gateway + Evolution, webhook, dedupe, Kafka, conversas, debounce, bot eco | Eco funciona; duplicadas não são reprocessadas |
| 2 — Cadastro e cardápio | Capability `catalog`, agente administrativo | Dono envia cardápio em texto livre, confirma e ele é salvo |
| 3 — Agente de atendimento | `LlmGateway` (Claude), tools, carrinho, vertical restaurante, ADR da interface `Vertical` | Conversa completa gera pedido com total calculado pelo código |
| 4 — Pedidos e pagamentos | Máquina de estados, Mercado Pago (sandbox), notificações | Pix vira `PAID` via webhook; dono recebe resumo |
| 5 — Painel | React: conversas em tempo real, assumir/devolver, kanban de pedidos, cadastro | Atendente assume e devolve conversa; pedidos em tempo real |
| 6 — Acabamento | Impressão de comanda (80 mm), adaptador WhatsApp Cloud API, uso por tenant | — |

**Fora do escopo do MVP:** cobrança da assinatura, app mobile, frete por distância, integrações com iFood/ERPs, múltiplos idiomas.

## 9. Decisões e trade-offs para avaliação

| Decisão | Motivo | Trade-off |
|---|---|---|
| Monólito modular em vez de microserviços | Tool calls frequentes entre IA e vertical; evita latência de rede, transações distribuídas e custo operacional | Escala e deploy acoplados; extração futura possível via `platform-api` + eventos |
| Multi-módulo Maven | Fronteiras garantidas pelo compilador | Mais configuração de build |
| Clean Architecture com 4 pacotes | Core testável e independente de framework | Mais classes (mappers, gateways) |
| Postgres + JSONB | Dados relacionais e transacionais; flexibilidade por vertical sem segundo banco | Consultas em JSONB exigem cuidado com índices |
| API não oficial do WhatsApp no início | Custo zero para testes | Risco de banimento do número; não usar em produção comercial |
| Kafka desde o início | Ordem por conversa, desacoplamento, base para escala | Custo de operação na AWS (MSK) alto para o volume do MVP |

## 10. Pontos em aberto

1. Infraestrutura de produção na AWS (MSK vs. Kafka autogerenciado vs. alternativa como SQS no MVP).
2. ~~Spring AI vs. abstração própria para o `LlmGateway`.~~ Decidido: abstração própria com o SDK oficial da Anthropic (ADR 0005).
3. Estratégia de impressão automática (agente local, ex.: QZ Tray).
4. Momento da migração para a WhatsApp Cloud API oficial.
5. Próximas verticais após restaurante.
6. Confirmar disponibilidade da marca "Kenvia" no INPI (classes 35 e 42) e dos domínios.
7. Tempo real com mais de uma instância: o broker STOMP em memória só entrega aos painéis da mesma instância. Antes de escalar, fan-out por tópico Kafka ou broker relay (ADR 0009).

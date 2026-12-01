-- Phase 1: WhatsApp messaging, conversations and webhook idempotency. Every table is tenant-scoped (RLS).

-- WhatsApp number connected through a provider. MVP: one channel per tenant.
create table messaging_channels
(
    id            uuid primary key,
    tenant_id     uuid         not null references tenants (id),
    provider      varchar(32)  not null check (provider in ('EVOLUTION', 'WHATSAPP_CLOUD')),
    instance_name varchar(100) not null unique,
    status        varchar(32)  not null check (status in ('PENDING', 'CONNECTED', 'DISCONNECTED')),
    created_at    timestamptz  not null default now(),
    constraint messaging_channels_one_per_tenant unique (tenant_id)
);

-- Idempotency of the messaging webhook: a provider message id is accepted only once.
create table webhook_receipts
(
    tenant_id   uuid         not null references tenants (id),
    provider    varchar(32)  not null,
    external_id varchar(128) not null,
    received_at timestamptz  not null default now(),
    primary key (tenant_id, provider, external_id)
);

create table conversations
(
    id              uuid primary key,
    tenant_id       uuid         not null references tenants (id),
    channel_id      uuid         not null references messaging_channels (id),
    customer_phone  varchar(32)  not null,
    customer_name   varchar(200),
    bot_status      varchar(16)  not null check (bot_status in ('ACTIVE', 'PAUSED')),
    -- debounce: first not-yet-processed inbound message and when the block becomes due
    pending_since   timestamptz,
    debounce_until  timestamptz,
    last_message_at timestamptz  not null,
    created_at      timestamptz  not null default now(),
    constraint conversations_customer_unique unique (tenant_id, customer_phone)
);

create index conversations_debounce_due_idx on conversations (debounce_until) where debounce_until is not null;

create table messages
(
    id              uuid primary key,
    tenant_id       uuid        not null references tenants (id),
    conversation_id uuid        not null references conversations (id),
    direction       varchar(16) not null check (direction in ('INBOUND', 'OUTBOUND')),
    sender_type     varchar(16) not null check (sender_type in ('CUSTOMER', 'BOT', 'HUMAN')),
    content         text        not null,
    external_id     varchar(128),
    status          varchar(16) not null check (status in ('RECEIVED', 'PENDING', 'SENT', 'FAILED')),
    error           text,
    created_at      timestamptz not null,
    processed_at    timestamptz,
    sent_at         timestamptz,
    -- second idempotency barrier (Kafka redelivery); NULLs (outbound not yet sent) are not compared
    constraint messages_external_id_unique unique (tenant_id, external_id)
);

create index messages_conversation_idx on messages (conversation_id, created_at);
create index messages_unprocessed_inbound_idx on messages (conversation_id)
    where direction = 'INBOUND' and processed_at is null;

alter table messaging_channels enable row level security;
alter table messaging_channels force row level security;
create policy tenant_isolation on messaging_channels
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

alter table webhook_receipts enable row level security;
alter table webhook_receipts force row level security;
create policy tenant_isolation on webhook_receipts
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

alter table conversations enable row level security;
alter table conversations force row level security;
create policy tenant_isolation on conversations
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

alter table messages enable row level security;
alter table messages force row level security;
create policy tenant_isolation on messages
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

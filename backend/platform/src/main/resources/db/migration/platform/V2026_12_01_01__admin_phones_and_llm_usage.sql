-- Phase 2: tenant administrator numbers (routed to the admin agent) and LLM token usage per tenant.

create table tenant_admin_phones
(
    tenant_id  uuid        not null references tenants (id),
    phone_key  varchar(20) not null, -- canonical digits (see PhoneNumbers.canonical)
    phone      varchar(20) not null, -- as registered
    name       varchar(200),
    created_at timestamptz not null default now(),
    primary key (tenant_id, phone_key)
);

-- Basis for usage-based billing; one row per LLM call.
create table llm_usage
(
    id                 uuid primary key,
    tenant_id          uuid         not null references tenants (id),
    conversation_id    uuid,
    agent              varchar(32)  not null,
    model              varchar(100) not null,
    input_tokens       bigint       not null,
    output_tokens      bigint       not null,
    cache_read_tokens  bigint       not null default 0,
    cache_write_tokens bigint       not null default 0,
    created_at         timestamptz  not null
);

create index llm_usage_tenant_created_idx on llm_usage (tenant_id, created_at);

alter table tenant_admin_phones enable row level security;
alter table tenant_admin_phones force row level security;
create policy tenant_isolation on tenant_admin_phones
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

alter table llm_usage enable row level security;
alter table llm_usage force row level security;
create policy tenant_isolation on llm_usage
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

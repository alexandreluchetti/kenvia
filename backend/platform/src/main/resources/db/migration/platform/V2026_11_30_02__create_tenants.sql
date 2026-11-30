create table tenants
(
    id              uuid primary key,
    slug            varchar(63)  not null unique,
    name            varchar(200) not null,
    vertical_id     varchar(64)  not null,
    status          varchar(32)  not null check (status in ('ACTIVE', 'SUSPENDED')),
    vertical_config jsonb        not null default '{}'::jsonb,
    created_at      timestamptz  not null default now()
);

alter table tenants enable row level security;
alter table tenants force row level security;

-- A tenant sees only its own row; system scope sees all.
create policy tenant_isolation on tenants
    using (id = app_current_tenant_id() or app_rls_bypass())
    with check (id = app_current_tenant_id() or app_rls_bypass());

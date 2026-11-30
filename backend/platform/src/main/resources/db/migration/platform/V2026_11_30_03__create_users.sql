create table users
(
    id            uuid primary key,
    tenant_id     uuid references tenants (id),
    email         varchar(254) not null unique,
    password_hash varchar(100) not null,
    name          varchar(200) not null,
    role          varchar(32)  not null check (role in ('PLATFORM_ADMIN', 'TENANT_OWNER', 'TENANT_ATTENDANT')),
    active        boolean      not null default true,
    created_at    timestamptz  not null default now(),
    -- platform admins have no tenant; every other user belongs to exactly one
    constraint users_tenant_matches_role check ((role = 'PLATFORM_ADMIN') = (tenant_id is null))
);

create index users_tenant_id_idx on users (tenant_id);

alter table users enable row level security;
alter table users force row level security;

-- Platform admins (tenant_id null) are only visible in system scope.
create policy tenant_isolation on users
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

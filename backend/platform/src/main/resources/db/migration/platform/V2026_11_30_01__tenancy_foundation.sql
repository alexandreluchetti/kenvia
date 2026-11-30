-- Tenancy foundation shared by every module.
--
-- Runtime role (${approle}) is created outside Flyway (infra/postgres/init or the DBA), as a LOGIN role
-- without SUPERUSER and without BYPASSRLS. Flyway runs as the schema owner.
--
-- RLS session variables (set by TenantAwareDataSource on each connection checkout):
--   app.tenant_id  -> uuid of the current tenant, or '' when there is none
--   app.bypass_rls -> 'on' only for platform/system operations

grant usage on schema public to ${approle};

-- Every table created from now on by the migration owner is usable by the runtime role.
-- Row visibility is restricted by the RLS policies of each table.
alter default privileges in schema public grant select, insert, update, delete on tables to ${approle};
alter default privileges in schema public grant usage, select on sequences to ${approle};

create function app_current_tenant_id() returns uuid
    language sql stable
as $$ select nullif(current_setting('app.tenant_id', true), '')::uuid $$;

create function app_rls_bypass() returns boolean
    language sql stable
as $$ select coalesce(current_setting('app.bypass_rls', true), '') = 'on' $$;

comment on function app_current_tenant_id() is 'Tenant of the current session (RLS). NULL means no tenant rows visible.';
comment on function app_rls_bypass() is 'True only for explicit system-scope operations (login, platform admin).';

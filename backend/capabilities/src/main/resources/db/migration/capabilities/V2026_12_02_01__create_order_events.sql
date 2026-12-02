-- Phase 4: order lifecycle history (status and payment status changes, who and when).
create table order_events
(
    id         uuid primary key,
    tenant_id  uuid        not null,
    order_id   uuid        not null references orders (id) on delete cascade,
    kind       varchar(16) not null check (kind in ('STATUS', 'PAYMENT')),
    from_value varchar(20),
    to_value   varchar(20) not null,
    actor      varchar(64) not null,
    created_at timestamptz not null
);

create index order_events_order_idx on order_events (order_id, created_at);

alter table order_events enable row level security;
alter table order_events force row level security;
create policy tenant_isolation on order_events
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

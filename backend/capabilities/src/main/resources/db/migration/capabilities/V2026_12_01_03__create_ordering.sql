-- Phase 3: ordering capability (cart per customer conversation, placed orders).
-- Owned by the capabilities module: no foreign keys to other modules' tables, only tenant_id + RLS.

create table carts
(
    conversation_id    uuid primary key,
    tenant_id          uuid         not null,
    customer_phone     varchar(32)  not null,
    customer_name      varchar(200),
    items              jsonb        not null default '[]'::jsonb, -- [{id, menuItemId, name, option, unitPriceCents, quantity, notes}]
    address_street     varchar(500),
    address_district   varchar(200),
    address_reference  varchar(500),
    fee_status         varchar(16)  not null check (fee_status in ('NOT_SET', 'KNOWN', 'TO_CONFIRM')),
    delivery_fee_cents bigint check (delivery_fee_cents >= 0),
    payment_method     varchar(16) check (payment_method in ('PIX', 'CARD_LINK', 'PAY_ON_DELIVERY')),
    payment_cash       boolean      not null default false,
    change_for_cents   bigint check (change_for_cents > 0),
    version            integer      not null,
    reviewed_version   integer,
    reviewed_at        timestamptz,
    updated_at         timestamptz  not null
);

create table orders
(
    id                 uuid primary key,
    tenant_id          uuid         not null,
    number             integer      not null,
    conversation_id    uuid,
    customer_phone     varchar(32)  not null,
    customer_name      varchar(200),
    items              jsonb        not null,
    address_street     varchar(500) not null,
    address_district   varchar(200) not null,
    address_reference  varchar(500),
    fee_status         varchar(16)  not null check (fee_status in ('KNOWN', 'TO_CONFIRM')),
    subtotal_cents     bigint       not null check (subtotal_cents > 0),
    delivery_fee_cents bigint check (delivery_fee_cents >= 0),
    total_cents        bigint       not null check (total_cents > 0),
    payment_method     varchar(16)  not null check (payment_method in ('PIX', 'CARD_LINK', 'PAY_ON_DELIVERY')),
    payment_cash       boolean      not null default false,
    change_for_cents   bigint check (change_for_cents > 0),
    status             varchar(20)  not null check (status in ('CREATED', 'CONFIRMED', 'PREPARING',
                                                               'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    payment_status     varchar(20)  not null check (payment_status in ('PENDING', 'PAID', 'PAY_ON_DELIVERY',
                                                                       'REFUNDED', 'FAILED')),
    created_at         timestamptz  not null,
    updated_at         timestamptz  not null,
    constraint orders_number_unique unique (tenant_id, number)
);

create index orders_tenant_created_idx on orders (tenant_id, created_at);
create index orders_conversation_idx on orders (conversation_id, created_at);

do $$
declare
    t text;
begin
    foreach t in array array ['carts', 'orders']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy tenant_isolation on %I
                            using (tenant_id = app_current_tenant_id() or app_rls_bypass())
                            with check (tenant_id = app_current_tenant_id() or app_rls_bypass())', t);
    end loop;
end
$$;

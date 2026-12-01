-- Phase 2: catalog capability (establishment profile, opening hours, delivery fees, menu of the day).
-- Owned by the capabilities module: no foreign keys to other modules' tables, only tenant_id + RLS.

create table business_profiles
(
    tenant_id       uuid primary key,
    display_name    varchar(200),
    phone           varchar(32),
    address         varchar(500),
    timezone        varchar(64) not null default 'America/Sao_Paulo',
    payment_methods jsonb       not null default '[]'::jsonb,
    updated_at      timestamptz not null default now()
);

create table business_hours
(
    tenant_id   uuid     not null,
    day_of_week smallint not null check (day_of_week between 1 and 7), -- ISO: 1 = Monday
    opens_at    time     not null,
    closes_at   time     not null,
    primary key (tenant_id, day_of_week, opens_at),
    check (opens_at < closes_at)
);

create table delivery_fees
(
    tenant_id        uuid         not null,
    neighborhood_key varchar(200) not null, -- lowercase, no accents: lookup key
    neighborhood     varchar(200) not null, -- as typed by the business
    fee_cents        bigint       not null check (fee_cents >= 0),
    primary key (tenant_id, neighborhood_key)
);

create table daily_menus
(
    id         uuid primary key,
    tenant_id  uuid        not null,
    menu_date  date        not null,
    items      jsonb       not null, -- [{id, name, description, options: [{label, priceCents}]}]
    notes      text,
    source     varchar(16) not null check (source in ('PANEL', 'WHATSAPP')),
    updated_at timestamptz not null,
    constraint daily_menus_one_per_date unique (tenant_id, menu_date)
);

-- Menu interpreted from WhatsApp, waiting for the administrator's confirmation (one per tenant).
create table menu_drafts
(
    tenant_id    uuid primary key,
    menu_date    date        not null,
    items        jsonb       not null,
    notes        text,
    requested_by varchar(32),
    created_at   timestamptz not null,
    expires_at   timestamptz not null
);

do $$
declare
    t text;
begin
    foreach t in array array ['business_profiles', 'business_hours', 'delivery_fees', 'daily_menus', 'menu_drafts']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy tenant_isolation on %I
                            using (tenant_id = app_current_tenant_id() or app_rls_bypass())
                            with check (tenant_id = app_current_tenant_id() or app_rls_bypass())', t);
    end loop;
end
$$;

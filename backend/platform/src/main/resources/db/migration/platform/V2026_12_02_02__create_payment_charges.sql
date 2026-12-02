-- Phase 4: charges at the payment provider (Pix / card link). The charge id is the provider's external reference.
create table payment_charges
(
    id                  uuid primary key,
    tenant_id           uuid         not null references tenants (id),
    reference_id        uuid         not null,
    method              varchar(16)  not null check (method in ('PIX', 'CARD_LINK')),
    status              varchar(16)  not null check (status in ('PENDING', 'PAID', 'FAILED', 'REFUNDED')),
    amount_cents        bigint       not null check (amount_cents > 0),
    description         varchar(300) not null,
    provider_payment_id varchar(64),
    pix_copy_paste      text,
    pix_qr_code_base64  text,
    checkout_url        varchar(1000),
    expires_at          timestamptz,
    created_at          timestamptz  not null,
    updated_at          timestamptz  not null
);

create index payment_charges_reference_idx on payment_charges (tenant_id, reference_id, method, created_at);

alter table payment_charges enable row level security;
alter table payment_charges force row level security;
create policy tenant_isolation on payment_charges
    using (tenant_id = app_current_tenant_id() or app_rls_bypass())
    with check (tenant_id = app_current_tenant_id() or app_rls_bypass());

create table shift_offer (
    id uuid primary key,
    shift_id uuid not null unique,
    tenant_id uuid not null,
    offered_by_user_id uuid not null,
    offered_at timestamp not null,
    constraint fk_shift_offer_shift foreign key (shift_id) references shift (id) on delete cascade,
    constraint fk_shift_offer_tenant foreign key (tenant_id) references "Tenant" (id),
    constraint fk_shift_offer_user foreign key (offered_by_user_id) references "user" (id)
);

create index ix_shift_offer_tenant on shift_offer (tenant_id, offered_at);

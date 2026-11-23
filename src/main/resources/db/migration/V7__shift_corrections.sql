create table shift_correction (
    id uuid primary key,
    shift_id uuid not null,
    tenant_id uuid not null,
    original_user_id uuid not null,
    original_actual_start timestamp,
    original_actual_end timestamp,
    corrected_user_id uuid not null,
    corrected_actual_start timestamp not null,
    corrected_actual_end timestamp not null,
    reason text not null,
    corrected_by_user_id uuid not null,
    created_at timestamp not null,
    constraint fk_shift_correction_shift foreign key (shift_id) references shift (id),
    constraint fk_shift_correction_tenant foreign key (tenant_id) references "Tenant" (id),
    constraint fk_shift_correction_original_user foreign key (original_user_id) references "user" (id),
    constraint fk_shift_correction_corrected_user foreign key (corrected_user_id) references "user" (id),
    constraint fk_shift_correction_manager foreign key (corrected_by_user_id) references "user" (id)
);

create index ix_shift_correction_shift_created on shift_correction (shift_id, created_at desc);

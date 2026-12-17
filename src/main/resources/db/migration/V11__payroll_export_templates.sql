create table payroll_export_template (
    id uuid primary key,
    tenant_id uuid not null references "Tenant" (id),
    name varchar(100) not null,
    configuration text not null,
    configuration_version integer not null,
    created_by uuid not null references "user" (id),
    created_at timestamp not null,
    updated_at timestamp not null,
    version bigint not null,
    constraint uq_payroll_template_name unique (tenant_id, name)
);

create index ix_shift_tenant_date on shift (tenant_id, shift_date);

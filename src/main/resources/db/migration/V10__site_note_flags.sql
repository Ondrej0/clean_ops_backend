-- Site notes use the flag's author, creation time and single resolution record.
alter table employee_flag add column site_id uuid;
alter table employee_flag add column site_name varchar(255);
alter table employee_flag add column resolved_by_name varchar(201);
alter table employee_flag add constraint ck_site_note_location check (
    type <> 'SITE_NOTE' or (site_id is not null and site_name is not null)
);
create index ix_employee_flag_site on employee_flag (tenant_id, site_id, type, status, created_at desc);

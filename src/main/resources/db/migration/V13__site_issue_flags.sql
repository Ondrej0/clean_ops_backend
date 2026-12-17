alter table employee_flag add constraint ck_site_issue_location check (
    type <> 'SITE_ISSUE' or (site_id is not null and site_name is not null)
);

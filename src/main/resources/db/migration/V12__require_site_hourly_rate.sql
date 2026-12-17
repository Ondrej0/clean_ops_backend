-- Set missing or invalid rates to their agreed amounts before applying this migration.
alter table site alter column hourly_rate set not null;
alter table site add constraint ck_site_hourly_rate
    check (hourly_rate between 0.01 and 99999999.99);

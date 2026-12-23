-- 기존 행과 이전 앱 서버가 만든 행은 소급하지 않는다.
alter table item add column registration_source varchar(20)
    check (registration_source in ('DIRECT','SUGGESTED','DEFAULT_DIRECT','DEFAULT_AUTO','PHOTO','FAVORITE'));

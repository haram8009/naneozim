-- 종료 제안은 방이 아닌 참여자별로 한 번 처리한다. 이전 서버와 복구 SQL로 나갈 때도 지운다.
alter table member add column favorite_reviewed boolean not null default false;

create function reset_favorite_review() returns trigger language plpgsql as $$
begin
    new.favorite_reviewed := false;
    return new;
end $$;

create trigger member_reset_favorite_review before update of left_at, user_id on member
    for each row when (new.left_at is not null or new.user_id is null)
    execute function reset_favorite_review();

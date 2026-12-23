create table distribution_preview (
    trip_id bigint not null,
    member_id bigint not null references member on delete cascade,
    user_id bigint not null references app_user on delete cascade,
    session_hash bytea not null,
    request_id uuid not null unique,
    preview_id uuid unique,
    input_hash bytea,
    assignments jsonb,
    expires_at timestamptz not null,
    primary key (member_id, session_hash),
    check ((preview_id is null and input_hash is null and assignments is null)
        or (preview_id is not null and input_hash is not null and assignments is not null))
);
create index distribution_preview_expiry on distribution_preview(expires_at);
create index distribution_preview_user on distribution_preview(user_id);

create table distribution_requests (
    member_id bigint primary key references member on delete cascade,
    user_id bigint not null references app_user on delete cascade,
    recent timestamptz[] not null
);
create index distribution_requests_user on distribution_requests(user_id);

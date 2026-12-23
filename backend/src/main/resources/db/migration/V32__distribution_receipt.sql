create table distribution_receipt (
    member_id bigint not null references member on delete cascade,
    user_id bigint not null references app_user on delete cascade,
    idempotency_key uuid not null,
    preview_id uuid not null unique,
    item_ids jsonb not null,
    expires_at timestamptz not null default (clock_timestamp() + interval '24 hours'),
    primary key (member_id, idempotency_key)
);
create index distribution_receipt_user on distribution_receipt(user_id);
create index distribution_receipt_expiry on distribution_receipt(expires_at);

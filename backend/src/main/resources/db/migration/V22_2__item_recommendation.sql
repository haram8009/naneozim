-- 원본 짐을 지워도 저장한 기본값과 방별 노출은 유지한다.
create table item_recommendation (
    member_id bigint not null references member on delete cascade,
    user_id bigint not null references app_user on delete cascade,
    identity_key text not null,
    item_id bigint not null,
    item_version bigint not null,
    batch bigint not null default txid_current(),
    action text not null check (action in ('SHOWN','SAVE','LATER','EXCLUDE','DISMISS')),
    primary key (member_id, identity_key)
);

create table favorite_item (
    id bigint generated always as identity primary key,
    user_id bigint not null references app_user on delete cascade,
    identity_key text not null,
    catalog_item_id bigint references catalog_item,
    name varchar(20) not null,
    quantity integer not null,
    weight_g integer,
    weight_estimated boolean not null,
    location varchar(20),
    unique (user_id, identity_key)
);

create table recommendation_exclusion (
    id bigint generated always as identity primary key,
    user_id bigint not null references app_user on delete cascade,
    identity_key text not null,
    name varchar(20) not null,
    unique (user_id, identity_key)
);

-- CatalogNames.normalize와 같은 순서. Java [\s\p{Z}]에 없는 U+0085는 남긴다.
create function packing_strip_spaces(value text) returns text
language sql immutable strict parallel safe as $$
    select translate(value,
        U&' \0009\000a\000b\000c\000d\00a0\1680\2000\2001\2002\2003\2004\2005\2006\2007\2008\2009\200a\2028\2029\202f\205f\3000', '')
$$;

create function packing_name(value text) returns text
language sql immutable strict parallel safe as $$
    select lower(packing_strip_spaces(normalize(value)))
$$;

-- FavoriteKey.of의 SQL 구현. 반복 추천과 여행 종료 후보가 함께 쓴다.
create function favorite_key(catalog_id bigint, item_name text) returns text
language sql immutable parallel safe as $$
    select coalesce('c:' || catalog_id, 'n:' || packing_name(item_name))
$$;

-- 새 키가 아직 옮기지 않은 행의 옛 키일 수 있어 이름 키만 빼서 한 번에 다시 넣는다.
-- 계정별 가장 최근에 고친 값과 그 ID, 버전을 유지한다.
create temporary table old_favorites on commit drop as
with removed as (delete from favorite_item where identity_key like 'n:%' returning *)
select *, favorite_key(null, name) as k from removed;

insert into favorite_item(id, user_id, identity_key, catalog_item_id, name, quantity,
    weight_g, weight_estimated, location, version, created_at, updated_at)
overriding system value
select distinct on (user_id, k) id, user_id, k, catalog_item_id, name, quantity,
    weight_g, weight_estimated, location, version, created_at, updated_at
from old_favorites
order by user_id, k, updated_at desc, id desc;

create temporary table old_exclusions on commit drop as
with removed as (delete from recommendation_exclusion where identity_key like 'n:%' returning *)
select *, favorite_key(null, name) as k from removed;

insert into recommendation_exclusion(id, user_id, identity_key, name)
overriding system value
select distinct on (user_id, k) id, user_id, k, name
from old_exclusions e
where not exists (select from favorite_item f where f.user_id=e.user_id and f.identity_key=e.k)
order by user_id, k, id desc;

-- 삭제·수정된 원본에서 이미 사라진 U+0085는 복원할 수 없다. 이 경우 기존 키에서 공백만 정리한다.
create temporary table old_recommendations on commit drop as
with removed as (delete from item_recommendation where identity_key like 'n:%' returning *)
select r.*, coalesce(favorite_key(null, i.name), packing_strip_spaces(r.identity_key)) as k
from removed r left join item i on i.id=r.item_id and i.version=r.item_version;

-- 보류를 우선해 종료 제안에 다시 나오지 않게 한다.
insert into item_recommendation(member_id, user_id, identity_key, item_id, item_version, batch, action)
select distinct on (member_id, k) member_id, user_id, k, item_id, item_version, batch, action
from old_recommendations
order by member_id, k, (action='LATER') desc, batch desc, item_id desc, identity_key;

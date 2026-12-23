-- 백업을 되살린 뒤, 그 백업보다 나중에 탈퇴한 계정을 다시 지운다(#470). 쓰는 법은 infra/README.md '되살린 뒤 탈퇴한 계정 다시 지우기'
-- user_ids: 백엔드 로그의 '회원 탈퇴 userId=' 번호를 탈퇴한 순서로 적은 배열. 예: -v user_ids='{12,34}'
-- 반드시 backend를 멈춘 채, 서비스를 다시 열기 전에 한 번에 돌린다. 연 뒤에는 같은 번호를 새 사용자가 받았을 수 있다
-- 다시 지울 번호가 없어도 '{}'로 돌린다. 되살린 DB가 계정 번호를 다시 쓰지 않게 한다(#483)
-- 결과는 회원 탈퇴 API(AccountErasure, TripLeave)와 같아야 한다. ReapplyWithdrawalsTest가 둘을 비교한다
begin;

create temp table gone on commit drop as
select m.id as member_id, m.trip_id, m.left_at is null as active, u.id as user_id, min(w.ord) as ord
from unnest(:'user_ids'::bigint[]) with ordinality as w (id, ord)
join app_user u on u.id = w.id
left join member m on m.user_id = u.id
group by m.id, u.id;

-- 맡은 공용 짐은 미정으로. 위험 품목이면 위치를 비우고, 아니면 위탁이다(PackingDefaults)
update item i
set assignee_member_id = null, checked = false, version = version + 1, updated_at = now(),
    location = case when exists (select 1 from carriage_rule r where r.catalog_item_id = i.catalog_item_id)
                    then null else 'CHECKED' end
where assignee_member_id in (select member_id from gone);

-- 번호('탈퇴한 멤버 1')가 원래와 같은 순서가 되게 적은 순서로 시각을 벌린다
update member m
set user_id = null, name = '탈퇴한 멤버', withdrawn_at = now() + g.ord * interval '1 microsecond',
    left_at = coalesce(m.left_at, now()),
    confirmed_at = null, confirmation_warning = null, last_opened_at = null, initial_items_chosen_at = null
from gone g
where m.id = g.member_id;

-- 방장이 탈퇴했으면 남은 멤버 중 무작위. 탈퇴할 때 정해진 사람과 다를 수 있다
update trip t
set host_member_id = (select m.id from member m
                      where m.trip_id = t.id and m.left_at is null
                      order by random() limit 1)
where host_member_id in (select member_id from gone);

-- 마지막 멤버였으면 방을 닫는다
update trip t
set closed_at = now()
where closed_at is null
  and id in (select trip_id from gone where active)
  and not exists (select 1 from member m where m.trip_id = t.id and m.left_at is null);

-- 추천 이력, 저장 목록과 추천 제외는 app_user 삭제로 함께 지운다.
-- 짐 추가의 재전송 기록. V26 전의 백업에는 표가 없다
do $$
begin
  if to_regclass('item_create_request') is not null then
    delete from item_create_request where member_id in (select member_id from gone);
  end if;
end
$$;
delete from item where owner_member_id in (select member_id from gone);
delete from required_item_state where member_id in (select member_id from gone);
delete from member_baggage where member_id in (select member_id from gone);
delete from spring_session
where principal_name in (select 'LoginUser[userId=' || user_id || ']' from gone);

-- 의견과 자주 챙기는 짐은 FK로 함께 지워진다. 출력의 'DELETE n'이 다시 지운 계정 수다(백업 뒤에 가입한 계정은 세지 않는다)
delete from app_user where id in (select user_id from gone);

-- 되살린 DB는 백업 때의 번호부터 다시 매긴다. 같은 번호를 받은 새 사용자가 나중 복원에서 옛 탈퇴 기록으로
-- 지워지지 않게, 되살릴 때마다 커지는 지금 시각(초)으로 건너뛴다
select setval('app_user_seq', greatest(nextval('app_user_seq'), extract(epoch from now())::bigint));

commit;

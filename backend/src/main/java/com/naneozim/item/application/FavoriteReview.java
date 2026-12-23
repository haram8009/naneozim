package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.item.api.FavoriteCandidate;
import com.naneozim.item.api.FavoriteCandidatesResponse;
import com.naneozim.item.api.FavoriteReviewRequest;
import com.naneozim.item.api.FavoriteReviewRequest.Action;
import com.naneozim.member.application.Membership;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FavoriteReview {
  private final Membership membership;
  private final LoginAccounts accounts;
  private final JdbcClient jdbc;
  private final LocalDate launch;
  private final InstantSource clock;

  FavoriteReview(
      Membership membership,
      LoginAccounts accounts,
      JdbcClient jdbc,
      Optional<InstantSource> clock,
      @Value("${packing.favorites.launch:2026-12-23}") LocalDate launch) {
    this.membership = membership;
    this.accounts = accounts;
    this.jdbc = jdbc;
    this.launch = launch;
    this.clock = clock.orElseGet(InstantSource::system);
  }

  private record State(boolean manual, boolean eligible, boolean done) {}

  private record Candidate(String key, FavoriteCandidate item) {}

  private State state(long member, boolean lock) {
    return jdbc.sql(
            """
   select end_date < :today and beta_cohort is distinct from 'DEMO' as manual,
     beta_cohort='REAL' and end_date>=:launch
     and (joined_at at time zone 'Asia/Seoul')::date<=end_date as eligible,
     favorite_reviewed
   from member m join trip t on t.id=m.trip_id
   where m.id=:member and m.left_at is null and t.closed_at is null
   """
                + (lock ? " for update of m" : ""))
        .param("today", LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Seoul")))
        .param("launch", launch)
        .param("member", member)
        .query((r, n) -> new State(r.getBoolean(1), r.getBoolean(2), r.getBoolean(3)))
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public FavoriteCandidatesResponse list(long trip, long user, boolean manual) {
    long member = membership.requireMemberId(trip, user);
    State s = state(member, false);
    boolean pending = s.manual && s.eligible && !s.done;
    return new FavoriteCandidatesResponse(
        pending,
        s.manual,
        (manual ? s.manual : pending)
            ? candidates(user, member, manual).stream().map(Candidate::item).toList()
            : List.of());
  }

  @Transactional
  public void save(long trip, long user, FavoriteReviewRequest request) {
    boolean manual = request.action() == Action.MANUAL;
    if ((request.action() == Action.SKIP) != request.rows().isEmpty())
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    accounts.lockForUpdate(user);
    long member = membership.requireMemberId(trip, user);
    jdbc.sql("select id from trip where id=? for share")
        .param(trip)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    State s = state(member, true);
    if (!s.manual || (!manual && !s.eligible)) throw ApiException.of(ErrorCode.INVALID_INPUT);
    if (!manual && s.done) return;
    if (request.action() != Action.SKIP) {
      var valid = new HashMap<Long, Candidate>();
      candidates(user, member, manual).forEach(c -> valid.put(c.item.itemId(), c));
      for (var row : request.rows()) {
        var c = valid.remove(row.itemId());
        if (c == null || c.item.version() != row.version())
          throw ApiException.of(ErrorCode.INVALID_INPUT);
        int saved =
            jdbc.sql(
                    """
     insert into favorite_item(user_id,identity_key,catalog_item_id,name,quantity,weight_g,weight_estimated,location)
     select ?,?,catalog_item_id,name,quantity,weight_g,weight_estimated,location
     from item where owner_member_id=? and id=? and version=? on conflict do nothing
     """)
                .params(user, c.key, member, row.itemId(), row.version())
                .update();
        if (saved == 0) throw ApiException.of(ErrorCode.INVALID_INPUT);
        if (manual)
          jdbc.sql("delete from recommendation_exclusion where user_id=? and identity_key=?")
              .params(user, c.key)
              .update();
      }
    }
    if (!manual)
      jdbc.sql("update member set favorite_reviewed=true where id=?").param(member).update();
  }

  // 여행 수만 여러 방에서 집계한다. 복사할 수량과 위치는 이 방의 최근 등록 한 행에서 읽는다.
  private List<Candidate> candidates(long user, long member, boolean manual) {
    return jdbc.sql(
            """
   with mine as (
     select i.*, t.beta_cohort, coalesce('c:'||i.catalog_item_id,
       'n:'||lower(regexp_replace(normalize(i.name),'[[:space:]]+','','g'))) as k
     from member m join trip t on t.id=m.trip_id join item i on i.owner_member_id=m.id
     where m.user_id=:user and m.left_at is null and t.closed_at is null
   ), totals as (
     select k,count(distinct trip_id) trips from mine
     where beta_cohort='REAL' and registration_source in ('DIRECT','SUGGESTED','DEFAULT_DIRECT','PHOTO')
     group by k
   ), latest as (
     select distinct on (k) * from mine where owner_member_id=:member
     order by k,created_at desc,id desc
   )
   select l.*,coalesce(trips,0) as uses from latest l left join totals using(k)
   where not exists(select from favorite_item where user_id=:user and identity_key=l.k)
     and (:manual or (
       not exists(select from recommendation_exclusion where user_id=:user and identity_key=l.k)
       and not exists(select from item_recommendation where member_id=:member and identity_key=l.k and action='LATER')))
   order by coalesce(trips,0)>=3 desc,checked desc,uses desc,name,id
   """)
        .param("member", member)
        .param("user", user)
        .param("manual", manual)
        .query(
            (r, n) ->
                new Candidate(
                    r.getString("k"),
                    new FavoriteCandidate(
                        r.getLong("id"),
                        r.getLong("version"),
                        r.getString("name"),
                        r.getInt("quantity"),
                        r.getObject("weight_g", Integer.class),
                        r.getString("location"),
                        r.getInt("uses"),
                        r.getBoolean("checked"))))
        .list();
  }
}

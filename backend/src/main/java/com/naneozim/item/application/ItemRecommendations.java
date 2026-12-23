package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.item.api.ItemRecommendation;
import com.naneozim.item.api.ItemRecommendationRequest.Row;
import com.naneozim.member.application.Membership;
import java.util.HashMap;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ItemRecommendations {
  private final LoginAccounts accounts;
  private final Membership membership;
  private final JdbcClient jdbc;
  private final int threshold;

  ItemRecommendations(
      LoginAccounts accounts,
      Membership membership,
      JdbcClient jdbc,
      @Value("${packing.frequent.min-trips:3}") int threshold) {
    this.accounts = accounts;
    this.membership = membership;
    this.jdbc = jdbc;
    this.threshold = threshold;
  }

  private record Candidate(String key, long version, ItemRecommendation item) {}

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<ItemRecommendation> preview(long trip, long user) {
    return candidates(user, membership.requireMemberId(trip, user), false).stream()
        .map(Candidate::item)
        .toList();
  }

  @Transactional
  public List<ItemRecommendation> process(long trip, long user, List<Row> rows) {
    accounts.lockForUpdate(user);
    long member = membership.requireMemberId(trip, user);
    if (!membership.lockActiveMember(member, trip)) throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    var available = candidates(user, member, !rows.isEmpty());
    if (rows.isEmpty()) {
      for (var c : available) {
        jdbc.sql(
                "insert into item_recommendation(user_id,member_id,identity_key,item_id,item_version,action) values(?,?,?,?,?,'SHOWN')")
            .params(user, member, c.key, c.item.itemId(), c.version)
            .update();
      }
      return available.stream().map(Candidate::item).toList();
    }
    var shown = new HashMap<Long, Candidate>();
    available.forEach(c -> shown.put(c.item.itemId(), c));
    for (Row row : rows) {
      var c = shown.remove(row.itemId());
      if (c == null) throw ApiException.of(ErrorCode.INVALID_INPUT);
      jdbc.sql("update item_recommendation set action=? where member_id=? and identity_key=?")
          .params(row.action().name(), member, c.key)
          .update();
      switch (row.action()) {
        case SAVE -> {
          int saved =
              jdbc.sql(
                      """
              insert into favorite_item(user_id,identity_key,catalog_item_id,name,quantity,weight_g,weight_estimated,location)
              select ?,?,catalog_item_id,name,quantity,weight_g,weight_estimated,location
              from item where id=? and version=? on conflict do nothing
              """)
                  .params(user, c.key, row.itemId(), c.version)
                  .update();
          if (saved == 0) throw ApiException.of(ErrorCode.INVALID_INPUT);
        }
        case EXCLUDE ->
            jdbc.sql(
                    "insert into recommendation_exclusion(user_id,identity_key,name) values(?,?,?) on conflict do nothing")
                .params(user, c.key, c.item.name())
                .update();
        case LATER, DISMISS -> {}
      }
    }
    // 다른 화면이 받은 묶음은 건드리지 않는다.
    jdbc.sql(
            """
        update item_recommendation set action='LATER'
        where member_id=:member and action='SHOWN' and batch in (
          select batch from item_recommendation where member_id=:member and item_id in (:ids)
            and action in ('SAVE','EXCLUDE'))
        """)
        .param("member", member)
        .param("ids", rows.stream().map(Row::itemId).toList())
        .update();
    return List.of();
  }

  // 원본 행에서 매번 집계해 마지막 삭제·이름 변경·재참여를 반영한다. 수정 시각은 정렬에 쓰지 않는다.
  private List<Candidate> candidates(long user, long member, boolean deciding) {
    return jdbc.sql(
            """
    with eligible as (
      select i.*, coalesce('c:'||i.catalog_item_id,
          'n:'||lower(regexp_replace(normalize(i.name), '[[:space:]]+', '', 'g'))) as k
      from member m join trip t on t.id=m.trip_id join item i on i.owner_member_id=m.id
      where m.user_id=:user and m.left_at is null and t.closed_at is null and t.beta_cohort='REAL'
        and i.registration_source in ('DIRECT','SUGGESTED','DEFAULT_DIRECT','PHOTO')
    ), totals as (
      select k,count(distinct trip_id) as trips from eligible
      group by k having count(distinct trip_id)>=:threshold and bool_or(owner_member_id=:member)
    ), latest as (
      select distinct on (k) e.*, trips from eligible e join totals using(k)
      order by k, created_at desc,id desc
    )
    select l.* from latest l
    left join item_recommendation r on r.member_id=:member and r.identity_key=l.k
    where not exists(select from favorite_item where user_id=:user and identity_key=l.k)
      and not exists(select from recommendation_exclusion where user_id=:user and identity_key=l.k)
      and case when :deciding then r.action='SHOWN' and r.item_id=l.id and r.item_version=l.version
               else r.member_id is null end
    order by trips desc,created_at desc,id desc
    """)
        .param("user", user)
        .param("member", member)
        .param("threshold", threshold)
        .param("deciding", deciding)
        .query(
            (rs, n) ->
                new Candidate(
                    rs.getString("k"),
                    rs.getLong("version"),
                    new ItemRecommendation(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getInt("quantity"),
                        rs.getObject("weight_g", Integer.class),
                        rs.getString("location"),
                        rs.getInt("trips"))))
        .list();
  }
}

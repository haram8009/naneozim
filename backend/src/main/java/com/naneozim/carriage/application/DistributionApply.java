package com.naneozim.carriage.application;

import static com.naneozim.common.error.ErrorCode.*;

import com.naneozim.carriage.application.DistributionSolver.Assignment;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class DistributionApply {
  private final JdbcClient jdbc;
  private final LoginAccounts accounts;
  private final Membership membership;
  private final DistributionInputs inputs;
  private final PreviewStore store;
  private final ItemRepository items;
  private final ObjectMapper json;
  private final Confirmation confirmation;

  DistributionApply(
      JdbcClient jdbc,
      LoginAccounts accounts,
      Membership membership,
      DistributionInputs inputs,
      PreviewStore store,
      ItemRepository items,
      ObjectMapper json,
      Confirmation confirmation) {
    this.confirmation = confirmation;
    this.jdbc = jdbc;
    this.accounts = accounts;
    this.membership = membership;
    this.inputs = inputs;
    this.store = store;
    this.items = items;
    this.json = json;
  }

  private record Plan(boolean expired, byte[] hash, String assignments) {}

  private record Receipt(UUID key, UUID preview, String ids) {}

  @Transactional
  public List<Long> apply(long trip, long user, UUID key, UUID preview) {
    accounts.lock(user);
    // 같은 방의 적용과 참여·나가기를 직렬화한다. 멤버 자격은 기다린 뒤 다시 본다.
    jdbc.sql("select id from trip where id=? for no key update")
        .param(trip)
        .query(Long.class)
        .optional();
    long member = membership.requireMemberId(trip, user);
    var replay = receipt(member, key, preview);
    if (replay != null) return replay;

    lockInputs(trip);
    Plan plan =
        jdbc.sql(
                """
      select expires_at<=clock_timestamp(),input_hash,assignments::text
      from distribution_preview where trip_id=? and member_id=? and preview_id=? for update
      """)
            .params(trip, member, preview)
            .query((rs, i) -> new Plan(rs.getBoolean(1), rs.getBytes(2), rs.getString(3)))
            .optional()
            .orElseThrow(() -> ApiException.of(NOT_FOUND));
    if (plan.expired()) throw ApiException.of(DISTRIBUTION_EXPIRED);

    var current = inputs.read(trip, user);
    if (!Arrays.equals(plan.hash(), store.hash(current)))
      throw ApiException.of(DISTRIBUTION_CONFLICT);
    var assignments = json.readValue(plan.assignments(), Assignment[].class);
    Map<Long, SharedItem> pending = new HashMap<>();
    for (var item : items.findSharedByTripId(trip)) {
      if (item.getAssigneeMemberId() == null) pending.put(item.getId(), item);
    }
    List<Long> ids = new ArrayList<>();
    for (var a : assignments) {
      var item = pending.remove(a.itemId());
      if (item == null) throw ApiException.of(DISTRIBUTION_CONFLICT);
      item.assign(a.memberId(), a.location());
      ids.add(a.itemId());
    }
    items.flush();
    Arrays.stream(assignments)
        .mapToLong(Assignment::memberId)
        .distinct()
        .forEach(id -> confirmation.recheckMember(trip, id));
    jdbc.sql(
            """
      insert into distribution_receipt(member_id,user_id,idempotency_key,preview_id,item_ids)
      values(?,?,?,?,cast(? as jsonb))
      """)
        .params(member, user, key, preview, json.writeValueAsString(ids))
        .update();
    return ids;
  }

  private List<Long> receipt(long member, UUID key, UUID preview) {
    jdbc.sql("delete from distribution_receipt where member_id=? and expires_at<=clock_timestamp()")
        .param(member)
        .update();
    var receipts =
        jdbc.sql(
                """
      select idempotency_key,preview_id,item_ids::text from distribution_receipt
      where member_id=? and (idempotency_key=? or preview_id=?)
      """)
            .params(member, key, preview)
            .query(
                (rs, i) ->
                    new Receipt(
                        rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)))
            .list();
    for (var r : receipts) {
      if (r.key().equals(key)) {
        if (!r.preview().equals(preview))
          throw ApiException.withMessage(
              DISTRIBUTION_CONFLICT, "이미 다른 분배안에 사용한 요청 키예요. 다시 계산해 주세요.");
        return List.of(json.readValue(r.ids(), Long[].class));
      }
    }
    if (!receipts.isEmpty()) throw ApiException.of(DISTRIBUTION_CONFLICT);
    return null;
  }

  private void lockInputs(long trip) {
    // ItemLocks와 같은 순서. 개인·필수 짐은 멤버보다 먼저, 공용 짐은 뒤에 잠근다.
    jdbc.sql(
            "select id from item where trip_id=? and category<>'SHARED' order by id for no key update")
        .param(trip)
        .query(Long.class)
        .list();
    jdbc.sql(
            "select id from member where trip_id=? and left_at is null order by id for no key update")
        .param(trip)
        .query(Long.class)
        .list();
    jdbc.sql(
            "select id from item where trip_id=? and category='SHARED' order by id for no key update")
        .param(trip)
        .query(Long.class)
        .list();
    // 판정 중 규칙 추가도 막는다. 다른 여행방의 읽기와 적용은 서로 막지 않는다.
    jdbc.sql("lock table carriage_review, carriage_rule, carriage_rule_condition in share mode")
        .update();
  }
}

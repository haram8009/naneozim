package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 저장 목록에서 여러 짐을 한 줄씩 내 개인 짐으로 만든다(S28 #451). 사진 확정(ScanConfirmation)처럼 저장점으로 줄마다 실패를 나누고, 재전송 기록은 짐
 * 추가({@link ItemCreateRequests})와 같은 표에 줄마다 남긴다.
 */
@Component
public class PersonalItemCopies {

  private final JdbcTemplate db;
  private final JdbcClient jdbc;
  private final ItemCreateRequests requests;
  private final SaveCarriage carriage;
  private final Catalog catalog;
  private final PackingDefaults defaults;
  private final JsonMapper json;

  PersonalItemCopies(
      JdbcTemplate db,
      JdbcClient jdbc,
      ItemCreateRequests requests,
      SaveCarriage carriage,
      Catalog catalog,
      PackingDefaults defaults,
      JsonMapper json) {
    this.db = db;
    this.jdbc = jdbc;
    this.requests = requests;
    this.carriage = carriage;
    this.catalog = catalog;
    this.defaults = defaults;
    this.json = json;
  }

  /** 복사할 값. catalogItemId는 품목과 맞지 않으면 null, weightEstimated면 weightG가 예상 무게다. */
  public record Copy(
      String name,
      Long catalogItemId,
      int quantity,
      Integer weightG,
      boolean weightEstimated,
      ItemLocation location,
      ConditionValues conditions) {}

  /**
   * 한 줄의 결과.
   *
   * @param itemId 만들지 못했으면 null
   * @param rejected 이 값으로 만들 수 없는 이유. 만들었거나 저장하다 실패했으면 null
   * @param replayed 같은 키로 이미 만든 짐이라 이번에는 만들지 않았다
   */
  public record Copied(Long itemId, ErrorCode rejected, boolean replayed) {}

  /** 짐 추가처럼 여행방 → 멤버 순서로 잠근다. 기다리는 사이 나갔으면 404. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void lock(long tripId, long memberId) {
    jdbc.sql("select id from trip where id = :tripId for key share")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
    defaults.lockActive(memberId);
  }

  /** 짐을 만들었으면 부른다(S19). */
  @Transactional(propagation = Propagation.MANDATORY)
  public void releaseConfirmation(long memberId) {
    defaults.release(memberId);
  }

  /**
   * 계정과 멤버 행을 잠근 뒤 부른다. key로 이미 만들었으면 source를 부르지 않고 그 결과를 준다. request가 그때와 다르면 409
   * IDEMPOTENCY_KEY_REUSED로 요청 전체를 멈춘다. source나 반입 검사가 던진 오류는 그 줄의 거절이고, 키도 남기지 않는다.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Copied add(
      long tripId, long userId, long memberId, UUID key, Record request, Supplier<Copy> source) {
    return db.execute(
        (ConnectionCallback<Copied>)
            connection -> add(connection, tripId, userId, memberId, key, request, source));
  }

  /** 새로 만들지 않고 그 키로 만들었던 결과만. 없으면 저장하지 못한 것과 같다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Copied previous(long memberId, UUID key, Record request) {
    Optional<Long> done = requests.find(memberId, key, request);
    return new Copied(done.orElse(null), null, done.isPresent());
  }

  private Copied add(
      Connection connection,
      long tripId,
      long userId,
      long memberId,
      UUID key,
      Record request,
      Supplier<Copy> source)
      throws SQLException {
    var point = connection.setSavepoint();
    try {
      Optional<Long> done = requests.claim(memberId, userId, key, request);
      if (done.isPresent()) {
        return new Copied(done.get(), null, true);
      }
      long itemId = insert(tripId, memberId, source.get());
      requests.complete(memberId, key, itemId);
      return new Copied(itemId, null, false);
    } catch (ApiException e) {
      if (e.code() == ErrorCode.IDEMPOTENCY_KEY_REUSED) {
        throw e;
      }
      connection.rollback(point);
      return new Copied(null, e.code(), false);
    } catch (DataIntegrityViolationException e) {
      connection.rollback(point);
      return new Copied(null, null, false);
    } finally {
      connection.releaseSavepoint(point);
    }
  }

  private long insert(long tripId, long memberId, Copy in) {
    Optional<CatalogMatch> match =
        in.catalogItemId() == null ? Optional.empty() : catalog.byId(in.catalogItemId());
    var weight = ItemService.Weight.of(in.weightG(), in.weightEstimated(), match);
    ConditionValues conditions = in.conditions() == null ? null : in.conditions().orNull();
    PackingValues values =
        PackingValues.of(in.quantity(), weight.grams(), weight.origin(), in.location(), conditions);
    carriage.requireNotProhibited(
        tripId, memberId, null, new SaveCarriage.Subject(in.catalogItemId(), conditions));
    return jdbc.sql(
            """
            insert into item (trip_id, category, name, catalog_item_id, owner_member_id, quantity,
                              weight_g, weight_estimated, weight_source, location, conditions,
                              visible, checked, version, registration_source, created_at, updated_at)
            values (:trip, 'PERSONAL', :name, :catalog, :member, :quantity, :weight, :estimated,
                    :source, :location, cast(:conditions as jsonb), false, false, 0, 'FAVORITE',
                    now(), now())
            returning id
            """)
        .param("trip", tripId)
        .param("name", in.name())
        .param("catalog", in.catalogItemId(), Types.BIGINT)
        .param("member", memberId)
        .param("quantity", values.quantity())
        .param("weight", values.weightG(), Types.INTEGER)
        .param("estimated", values.weightEstimated())
        .param("source", text(values.weightSource()), Types.VARCHAR)
        .param("location", text(values.location()), Types.VARCHAR)
        .param(
            "conditions",
            conditions == null ? null : json.writeValueAsString(conditions),
            Types.VARCHAR)
        .query(Long.class)
        .single();
  }

  private static String text(Enum<?> value) {
    return value == null ? null : value.name();
  }
}

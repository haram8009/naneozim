package com.naneozim.recommendation.application;

import static com.naneozim.recommendation.api.ScanConfirmResponse.Result.*;

import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.common.error.*;
import com.naneozim.item.application.ItemService;
import com.naneozim.item.application.SaveCarriage;
import com.naneozim.item.domain.WeightOrigin;
import com.naneozim.member.application.Membership;
import com.naneozim.recommendation.api.ScanConfirmRequest;
import com.naneozim.recommendation.api.ScanConfirmRequest.Row;
import com.naneozim.recommendation.api.ScanConfirmResponse;
import com.naneozim.reference.application.*;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public record ScanConfirmation(
    Membership membership,
    ScanSessions sessions,
    JdbcTemplate db,
    TransactionTemplate transaction,
    CarriageCheck rules,
    Catalog catalog) {
  public ScanConfirmResponse confirm(long trip, long user, ScanConfirmRequest request) {
    long me = membership.requireMemberId(trip, user);
    return sessions.once(
        user,
        trip,
        me,
        request,
        () -> transaction.execute(status -> apply(trip, user, me, request)));
  }

  private ScanConfirmResponse apply(long trip, long user, long me, ScanConfirmRequest request) {
    if (db.queryForList(
            "select id from trip where id=? and closed_at is null for no key update", trip)
        .isEmpty()) throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    // 개인 짐 수정·탈퇴와 같은 순서로 원본을 먼저 잠그고 참여 여부를 다시 본다.
    db.queryForList(
        "select id from item where owner_member_id=? order by id for no key update", me);
    var active =
        db.queryForList(
            "select confirmed_at is not null from member where id=? and user_id=? and left_at is null for no key update",
            Boolean.class,
            me,
            user);
    if (active.isEmpty()) throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    boolean confirmed = active.getFirst();
    var rows = new ArrayList<ScanConfirmResponse.Row>();
    for (var row : request.rows()) {
      rows.add(
          db.execute(
              (ConnectionCallback<ScanConfirmResponse.Row>)
                  connection -> save(connection, trip, user, me, row)));
    }
    boolean clear = confirmed && rows.stream().anyMatch(r -> r.result() == CREATED);
    if (clear) db.update("update member set confirmed_at=null where id=?", me);
    return new ScanConfirmResponse(rows, clear, confirmed && !clear);
  }

  private ScanConfirmResponse.Row save(
      Connection connection, long trip, long user, long me, Row row) throws SQLException {
    var point = connection.setSavepoint();
    try {
      return row.action() == ScanConfirmRequest.Action.CHECK
          ? check(me, row)
          : create(trip, user, me, row);
    } catch (DataIntegrityViolationException ex) {
      connection.rollback(point);
      return new ScanConfirmResponse.Row(row.clientRowId(), FAILED, null, List.of());
    } finally {
      connection.releaseSavepoint(point);
    }
  }

  private ScanConfirmResponse.Row check(long me, Row row) {
    var previous =
        db.queryForList(
            "select checked from item where owner_member_id=? and category='PERSONAL' and id=? and version=?",
            Boolean.class,
            me,
            row.itemId(),
            row.version());
    if (previous.isEmpty())
      return new ScanConfirmResponse.Row(row.clientRowId(), HELD, null, List.of());
    boolean done = previous.getFirst();
    if (!done) db.update("update item set checked=true,updated_at=now() where id=?", row.itemId());
    return new ScanConfirmResponse.Row(
        row.clientRowId(), done ? ALREADY_CHECKED : CHECKED, row.itemId(), List.of());
  }

  private ScanConfirmResponse.Row create(long trip, long user, long me, Row row) {
    String name;
    try {
      name = ItemService.validName(row.name());
    } catch (ApiException e) {
      return new ScanConfirmResponse.Row(
          row.clientRowId(), REJECTED, null, List.of("INVALID_INPUT"));
    }
    if (row.quantity() == null || row.quantity() < 1)
      return new ScanConfirmResponse.Row(
          row.clientRowId(), REJECTED, null, List.of("INVALID_INPUT"));
    var match = catalog.match(name);
    Long catalogId = match.map(CatalogMatch::catalogItemId).orElse(null);
    if (!Boolean.TRUE.equals(row.allowDuplicate())
        && Boolean.TRUE.equals(
            db.queryForObject(
                """
 select exists(select from item where owner_member_id=? and (catalog_item_id=? or
 packing_name(name)=packing_name(?)))
 """,
                Boolean.class,
                me,
                catalogId,
                name)))
      return new ScanConfirmResponse.Row(row.clientRowId(), HELD, null, List.of("DUPLICATE"));
    var verdicts = rules.preview(trip, user, name, row.quantity(), null).carriage();
    var findings = new LinkedHashSet<String>();
    if (verdicts != null) {
      verdicts.forEach(
          (location, v) ->
              v.reasons()
                  .forEach(
                      reason -> {
                        String code = reason.code().name();
                        if (row.location() == location
                            || (row.location() == null && !code.equals("INVALID_LOCATION")))
                          findings.add(code);
                      }));
      // 직접 추가와 같은 저장 검사(S25). 비행기를 탄다고 정하지 않았으면 막지 않고 사유만 알린다.
      if (rules
          .newlyProhibited(trip, me, null, new SaveCarriage.Subject(catalogId, null))
          .isPresent())
        return new ScanConfirmResponse.Row(
            row.clientRowId(), REJECTED, null, List.copyOf(findings));
      if (row.location() == null) findings.add("LOCATION_REQUIRED");
    }
    Long id =
        db.queryForObject(
            """
 insert into item(trip_id,owner_member_id,category,name,quantity,catalog_item_id,weight_g,weight_estimated,weight_source,location,visible,checked,version,registration_source,created_at,updated_at)
 values(?,?,'PERSONAL',?,?,?,?,?,?,?,false,true,0,'PHOTO',now(),now()) returning id
 """,
            Long.class,
            trip,
            me,
            name,
            row.quantity(),
            catalogId,
            match.map(CatalogMatch::defaultWeightG).orElse(null),
            match.isPresent(),
            match.isPresent() ? WeightOrigin.CATALOG.name() : null,
            row.location() == null ? null : row.location().name());
    return new ScanConfirmResponse.Row(row.clientRowId(), CREATED, id, List.copyOf(findings));
  }
}

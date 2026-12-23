package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.RequiredItem;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.ConfirmationRelease;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 짐 추가·삭제(api.md 짐, S5). 확정 풀기는 S19 규칙대로. */
@Service
public class ItemService {

  private static final String SHARED_ONLY = "공용 짐에서만 할 수 있어요.";
  private static final String SHARED_ALWAYS_VISIBLE = "공용 짐은 늘 공개돼요.";
  private static final String PURCHASE_OWNER_OR_HOST = "구매 지출을 등록한 사람과 방장만 지울 수 있어요.";

  private final ItemRepository items;
  private final Membership membership;
  private final Catalog catalog;
  private final RequiredStates requiredStates;
  private final JdbcClient jdbc;
  private final PackingDefaults defaults;
  private final ConfirmationRelease confirmations;
  private final PurchaseExpenses purchases;
  private final CatalogChoices choices;

  ItemService(
      ItemRepository items,
      Membership membership,
      Catalog catalog,
      RequiredStates requiredStates,
      JdbcClient jdbc,
      PackingDefaults defaults,
      ConfirmationRelease confirmations,
      PurchaseExpenses purchases,
      CatalogChoices choices) {
    this.items = items;
    this.membership = membership;
    this.catalog = catalog;
    this.requiredStates = requiredStates;
    this.jdbc = jdbc;
    this.defaults = defaults;
    this.confirmations = confirmations;
    this.purchases = purchases;
    this.choices = choices;
  }

  /**
   * 개인 짐은 부른 사람이 주인인 비공개 짐(visible 기본 false). 필수 짐은 모든 멤버에게 값을 만들고 부른 사람의 값을 돌려준다. 위치가 없으면 챙기는 사람의
   * 기본 위치. 개인 짐은 내 확정을, 필수 짐은 모두의 확정을 푼다(공용 짐은 풀지 않는다).
   */
  @Transactional
  public OwnItem create(long tripId, long userId, NewItem in) {
    long me = membership.requireMemberId(tripId, userId);
    String name = validName(in.name());
    if (in.category() == ItemCategory.SHARED) {
      lockForShared(tripId, me, in.assigneeMemberId());
    }
    validate(tripId, in);
    // 이름 확인에서 고른 품목이 있으면 이름으로 찾지 않고 그 품목으로 정한다. 이름은 원문 그대로다(log 12/22)
    Optional<CatalogMatch> match =
        in.catalogItemId() != null
            ? Optional.of(choices.require(in.catalogItemId()))
            : catalog.match(name);
    Long catalogId = match.map(CatalogMatch::catalogItemId).orElse(null);
    PackingValues values =
        new PackingValues(
            in.quantity() == null ? 1 : in.quantity(),
            in.weightG() != null
                ? in.weightG()
                : match.map(CatalogMatch::defaultWeightG).orElse(null),
            in.weightG() != null ? in.weightEstimated() : match.isPresent(),
            in.location() != null
                ? in.location()
                : defaults.location(
                    in.category() == ItemCategory.SHARED ? in.assigneeMemberId() : (Long) me,
                    catalogId),
            false);
    boolean purchase = Boolean.TRUE.equals(in.needsPurchase());
    boolean visible = Boolean.TRUE.equals(in.visible());
    Item item =
        switch (in.category()) {
          case SHARED ->
              items.save(
                  new SharedItem(tripId, name, catalogId, values, in.assigneeMemberId(), purchase));
          case PERSONAL -> {
            // INSERT의 여행방 FK 잠금을 먼저 잡아, 멤버 행을 잡은 채 여행방을 기다리지 않는다(#150).
            jdbc.sql("select id from trip where id = :tripId for key share")
                .param("tripId", tripId)
                .query(Long.class)
                .single();
            defaults.releaseActive(me);
            yield items.save(new PersonalItem(tripId, me, name, catalogId, values, visible));
          }
          case REQUIRED -> createRequired(tripId, me, name, catalogId, values);
        };
    defaults.assigned(tripId, in.assigneeMemberId());
    item.knowCatalogItemName(match.map(CatalogMatch::name).orElse(null));
    if (in.catalogItemId() != null) {
      choices.countAfterCommit("create");
    }
    return new OwnItem(item, values);
  }

  /**
   * 공용·필수 짐은 누구나, 개인 짐은 주인만. 남의 개인 짐은 없는 짐과 같은 404(NT16). 필수 짐의 값 행은 FK로 함께 지워진다. 같은 짐을 동시에 지우면 늦은
   * 쪽은 지운 행이 없어 404다(엔티티 삭제는 @Version 충돌로 500이 된다).
   *
   * <p>필수 짐인지는 지우기 전에 알 수 없어 늘 trip 행을 먼저 잠근다. 참여가 값 행을 만드는 중에 그 필수 짐을 지우면 참여의 FK 검사가 실패해 참여가 500이
   * 된다(log 12/10 필수 짐 값 행과 잠금).
   *
   * <p>구매 지출이 있는 공용 짐은 그 지출의 등록자와 방장만 지우고, 지출부터 지운다(S21, NT51). 짐 행을 FOR UPDATE로 잠가 같은 짐의 '샀어요'(FOR
   * NO KEY UPDATE)가 끝나기를 기다린다. 기다리지 않으면 그 사이 생긴 지출의 FK로 삭제가 500이 된다.
   */
  @Transactional
  public void delete(long tripId, long userId, long itemId) {
    long me = membership.requireMemberId(tripId, userId);
    requiredStates.lockTrip(tripId);
    // 나가기도 trip 행을 잠그니, 기다리는 사이 나갔으면 여기서 보인다. 구매 지출까지 지우므로 다시 본다(#473)
    if (!membership.isActiveMember(me, tripId)) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
    // 없는 짐은 구매 지출 권한(403)보다 먼저 404다. 남의 개인 짐은 아래 DELETE가 404로 거른다
    jdbc.sql("select id from item where id = :id and trip_id = :tripId for update")
        .param("id", itemId)
        .param("tripId", tripId)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
    purchases
        .lock(tripId, itemId, me)
        .ifPresent(
            purchase -> {
              if (!purchase.canDelete()) {
                throw ApiException.withMessage(ErrorCode.FORBIDDEN, PURCHASE_OWNER_OR_HOST);
              }
              purchases.delete(purchase.expenseId());
            });
    String category =
        jdbc.sql(
                """
                delete from item
                where id = :id and trip_id = :tripId
                  and (category <> 'PERSONAL' or owner_member_id = :me)
                returning category
                """)
            .param("id", itemId)
            .param("tripId", tripId)
            .param("me", me)
            .query(String.class)
            .optional()
            .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
    // 개인 짐 삭제는 내 확정을 푼다. 필수·공용 짐 삭제는 풀지 않고 다시 계산한다(S19)
    if (category.equals("PERSONAL")) {
      defaults.release(me);
    }
  }

  /** 필수 짐과 나가지 않은 모든 멤버의 값 행. 확정을 풀기 전에 trip 행을 잠근다(#150). */
  private Item createRequired(
      long tripId, long me, String name, Long catalogId, PackingValues mine) {
    requiredStates.lockTrip(tripId);
    confirmations.releaseAll(tripId);
    Item item = items.saveAndFlush(new RequiredItem(tripId, name, catalogId));
    requiredStates.create(item.getId(), tripId, me, catalogId, mine);
    return item;
  }

  /**
   * 나가기는 trip → member 순서로 잠근다. 멤버 행을 잡은 채 INSERT의 여행방 FK 잠금을 기다리지 않게 먼저 잡는다(#150, #173). 부른 사람과
   * 담당자를 ID 순서로 잠그고, 기다린 사이 부른 사람이 나갔으면 짐을 만들지 않는다(#470, #484).
   */
  private void lockForShared(long tripId, long me, Long assignee) {
    jdbc.sql("select id from trip where id = :tripId for key share")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
    List<Long> others = assignee == null ? List.of() : List.of(assignee);
    if (!membership.lockForPacking(tripId, me, others)) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
  }

  private void validate(long tripId, NewItem in) {
    boolean shared = in.category() == ItemCategory.SHARED;
    if (!shared && (in.needsPurchase() != null || in.assigneeMemberId() != null)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, SHARED_ONLY);
    }
    if (shared && Boolean.FALSE.equals(in.visible())) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, SHARED_ALWAYS_VISIBLE);
    }
    boolean badVisible = in.category() == ItemCategory.REQUIRED && in.visible() != null;
    boolean badLocation = shared && in.location() == ItemLocation.ON_BODY;
    boolean badAssignee =
        in.assigneeMemberId() != null
            && !membership.lockActiveMember(in.assigneeMemberId(), tripId);
    boolean badWeight = in.weightEstimated() && in.weightG() == null;
    if (badVisible || badLocation || badAssignee || badWeight) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
  }

  /** 앞뒤 공백을 지운 1~20자(코드 포인트). */
  public static String validName(String name) {
    String stripped = name == null ? "" : name.strip();
    int length = stripped.codePointCount(0, stripped.length());
    if (length < 1 || length > 20) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return stripped;
  }
}

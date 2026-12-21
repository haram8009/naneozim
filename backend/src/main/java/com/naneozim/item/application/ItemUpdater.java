package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.RequiredItemState;
import com.naneozim.item.domain.RequiredItemStateRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import jakarta.persistence.EntityManager;
import java.sql.Types;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 짐 수정(api.md 짐 PATCH, S5). 남의 개인 짐은 version을 보기 전에 404로 거르고(ADR 0004), 짐 행을 잠근 뒤 version을 비교한다.
 * 409의 latest는 api 계층이 넘긴 view로 응답을 만든다. 확정 풀기는 S19 규칙대로(api.md 확정이 풀리는 경우). 공용 짐 수정의 담당자는 같은 잠금과
 * version 검사 안에서 담당자 정하기(SharedItemAssigner)와 같은 규칙으로 바꾼다(#162).
 */
@Service
public class ItemUpdater {

  private final ItemRepository items;
  private final RequiredItemStateRepository states;
  private final RequiredStates requiredStates;
  private final Membership membership;
  private final Catalog catalog;
  private final JdbcClient jdbc;
  private final EntityManager em;
  private final PackingDefaults defaults;
  private final PurchaseExpenses purchases;
  private final CatalogChoices choices;

  ItemUpdater(
      ItemRepository items,
      RequiredItemStateRepository states,
      RequiredStates requiredStates,
      Membership membership,
      Catalog catalog,
      JdbcClient jdbc,
      EntityManager em,
      PackingDefaults defaults,
      PurchaseExpenses purchases,
      CatalogChoices choices) {
    this.items = items;
    this.states = states;
    this.requiredStates = requiredStates;
    this.membership = membership;
    this.catalog = catalog;
    this.jdbc = jdbc;
    this.em = em;
    this.defaults = defaults;
    this.purchases = purchases;
    this.choices = choices;
  }

  @Transactional
  public OwnItem update(
      long tripId, long userId, long itemId, ItemChange in, Function<OwnItem, Record> view) {
    long me = membership.requireMemberId(tripId, userId);
    boolean recategorize = in.category() != null;
    // 고른 품목은 잠그기 전에 찾고, 사전에 없으면 짐을 찾은 뒤(남의 개인 짐은 404 먼저) 400으로 던진다
    boolean choosing = in.catalogItemId() != null;
    Optional<CatalogMatch> chosen = choosing ? choices.find(in.catalogItemId()) : Optional.empty();
    if (recategorize || in.name() != null || choosing) {
      // 분류 바꾸기는 값 행을 만들거나 지우고, 필수 짐 이름 바꾸기는 모든 값 행의 예상 무게를 바꾼다. 참여·필수 짐 추가와 같은
      // 순서가 되도록 trip 행부터 잠근다. 잠그지 않으면 같은 때 참여한 멤버의 값 행에 옛 품목의 무게가 남는다
      requiredStates.lockTrip(tripId);
    }
    // FOR NO KEY UPDATE는 값 행 INSERT의 FK 검사(KEY SHARE)를 막지 않는다
    jdbc.sql("select id from item where id = :id and trip_id = :tripId for no key update")
        .param("id", itemId)
        .param("tripId", tripId)
        .query(Long.class)
        .optional();
    Item item =
        items
            .findVisible(itemId, tripId, me)
            .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
    validate(item.getCategory(), in);
    if (choosing && chosen.isEmpty()) {
      throw CatalogChoices.unknown();
    }
    // 지금 담당자를 그대로 보내면 바꾸지 않으니 나간 멤버여도 다른 필드는 고칠 수 있다
    boolean reassign =
        item instanceof SharedItem shared
            && in.changesAssignee()
            && !Objects.equals(in.assigneeMemberId(), shared.getAssigneeMemberId());
    if (reassign
        && in.assigneeMemberId() != null
        && !membership.lockActiveMember(in.assigneeMemberId(), tripId)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    if (item.getVersion() != in.version()) {
      throw ApiException.conflict(ErrorCode.ITEM_VERSION_CONFLICT, view.apply(own(item, me)));
    }
    String oldName = item.getName();
    Long oldCatalogId = item.getCatalogItemId();
    if (recategorize && in.category() != item.getCategory()) {
      if (in.category() == ItemCategory.REQUIRED) {
        defaults.releaseAll(tripId);
      }
      item = recategorize(item, me, in.category());
    }
    if (in.name() != null || chosen.isPresent()) {
      String name = in.name() == null ? item.getName() : ItemService.validName(in.name());
      rename(item, name, chosen);
    }
    if (item instanceof SharedItem shared) {
      shared.changeValues(change(shared.getValues(), in));
      if (in.needsPurchase() != null) {
        requireNoPurchase(shared, in.needsPurchase(), me);
        shared.changeNeedsPurchase(in.needsPurchase());
      }
      if (reassign) {
        // 담당자가 바뀌면 보낸 위치보다 새 담당자의 기본값이 앞선다. 이름을 바꿨으면 새 품목으로 계산한다
        Long assignee = in.assigneeMemberId();
        shared.assign(assignee, defaults.location(assignee, shared.getCatalogItemId()));
      }
    } else if (item instanceof PersonalItem personal) {
      if (changesBag(personal.getValues(), in)
          || !oldName.equals(item.getName())
          || !Objects.equals(oldCatalogId, item.getCatalogItemId())) {
        defaults.release(me);
      }
      personal.changeValues(change(personal.getValues(), in));
      if (in.visible() != null) {
        personal.changeVisible(in.visible());
      }
    } else {
      RequiredItemState mine = myState(item, me);
      if (changesBag(mine.getValues(), in)) {
        defaults.release(me);
      }
      mine.changeValues(change(mine.getValues(), in));
    }
    items.flush();
    // 지금과 같은 품목을 다시 보낸 것은 선택으로 세지 않는다
    if (chosen.isPresent() && !Objects.equals(oldCatalogId, item.getCatalogItemId())) {
      choices.countAfterCommit("update");
    }
    return own(item, me);
  }

  /** 구매 지출이 있으면 '새로 사야 해요'를 바꿀 수 없다(S21, NT63). 지출을 지우면 다시 바꿀 수 있다. */
  private void requireNoPurchase(SharedItem item, boolean needsPurchase, long me) {
    if (needsPurchase != item.isNeedsPurchase()
        && purchases.lock(item.getTripId(), item.getId(), me).isPresent()) {
      throw ApiException.of(ErrorCode.PURCHASE_EXPENSE_EXISTS);
    }
  }

  /** 내 수량·무게·위치가 실제로 바뀌는지. 바뀌면 내 확정을 푼다. 공용 짐, 필수 짐 이름, 체크, 공개는 풀지 않는다(S19). */
  private static boolean changesBag(PackingValues v, ItemChange in) {
    return (in.quantity() != null && in.quantity() != v.quantity())
        || (in.weightG() != null && !in.weightG().equals(v.weightG()))
        || (in.location() != null && in.location() != v.location());
  }

  private static PackingValues change(PackingValues values, ItemChange in) {
    return values.with(in.quantity(), in.weightG(), in.location());
  }

  /**
   * 이름이 바뀌면 품목을 다시 찾고, 직접 넣지 않은 무게를 새 품목의 예상 무게로 바꾼다. 이름 확인에서 고른 품목이 있으면 이름으로 찾지 않고 그 품목으로 정한다(log
   * 12/22). 필수 짐은 모든 멤버의 값에 같은 규칙.
   */
  private void rename(Item item, String name, Optional<CatalogMatch> chosen) {
    boolean sameItem =
        chosen.map(c -> Objects.equals(c.catalogItemId(), item.getCatalogItemId())).orElse(true);
    if (name.equals(item.getName()) && sameItem) {
      return;
    }
    Optional<CatalogMatch> match = chosen.isPresent() ? chosen : catalog.match(name);
    Integer estimate = match.map(CatalogMatch::defaultWeightG).orElse(null);
    item.rename(name, match.map(CatalogMatch::catalogItemId).orElse(null));
    if (item instanceof SharedItem shared) {
      shared.changeValues(shared.getValues().withEstimate(estimate));
    } else if (item instanceof PersonalItem personal) {
      personal.changeValues(personal.getValues().withEstimate(estimate));
    } else {
      jdbc.sql(
              """
              update required_item_state
              set weight_g = :weightG, weight_estimated = :estimated, updated_at = now()
              where item_id = :id and (weight_g is null or weight_estimated)
              """)
          .param("weightG", estimate, Types.INTEGER)
          .param("estimated", estimate != null)
          .param("id", item.getId())
          .update();
    }
  }

  /**
   * 필수↔개인. 단일 테이블 상속이라 JPA로는 분류를 바꿀 수 없어 SQL로 바꾸고 다시 읽는다(ADR 0006). 개인→필수는 내 값을 내 값 행으로 옮기고 다른 멤버에게
   * 기본값을 만든다. 필수→개인은 값 행을 먼저 지우고(FK) 내 값으로 내 비공개 짐을 만든다.
   */
  private Item recategorize(Item item, long me, ItemCategory to) {
    long id = item.getId();
    if (to == ItemCategory.REQUIRED) {
      PackingValues mine = ((PersonalItem) item).getValues();
      updateItem(id, "REQUIRED", null, null, null);
      requiredStates.create(id, item.getTripId(), me, item.getCatalogItemId(), mine);
    } else {
      PackingValues mine = myState(item, me).getValues();
      jdbc.sql("delete from required_item_state where item_id = :id").param("id", id).update();
      updateItem(id, "PERSONAL", me, mine, false);
    }
    // 앞서 바꾼 엔티티가 있으면 버려지지 않게 내보낸 뒤 비운다
    em.flush();
    em.clear();
    return items.findById(id).orElseThrow();
  }

  private void updateItem(long id, String category, Long owner, PackingValues v, Boolean visible) {
    jdbc.sql(
            """
            update item
            set category = :category, owner_member_id = :owner, visible = :visible,
                quantity = :quantity, weight_g = :weightG, weight_estimated = :estimated,
                location = :location, checked = :checked,
                version = version + 1, updated_at = now()
            where id = :id
            """)
        .param("category", category)
        .param("owner", owner, Types.BIGINT)
        .param("visible", visible, Types.BOOLEAN)
        .param("quantity", v == null ? null : v.quantity(), Types.INTEGER)
        .param("weightG", v == null ? null : v.weightG(), Types.INTEGER)
        .param("estimated", v == null ? null : v.weightEstimated(), Types.BOOLEAN)
        .param(
            "location",
            v == null || v.location() == null ? null : v.location().name(),
            Types.VARCHAR)
        .param("checked", v == null ? null : v.checked(), Types.BOOLEAN)
        .param("id", id)
        .update();
  }

  private RequiredItemState myState(Item item, long me) {
    return states
        .findById(new RequiredItemState.Key(item.getId(), me))
        .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
  }

  private OwnItem own(Item item, long me) {
    if (item instanceof SharedItem shared) {
      return purchases.attach(new OwnItem(item, shared.getValues()), me);
    }
    if (item instanceof PersonalItem personal) {
      return new OwnItem(item, personal.getValues());
    }
    return new OwnItem(item, myState(item, me).getValues());
  }

  /** 공용이 들어가는 분류 바꾸기, 공용 짐 비공개, 공용 짐이 아닌 짐의 구매 표시·담당자는 정해진 문구의 400. */
  private static void validate(ItemCategory now, ItemChange in) {
    ItemCategory to = in.category() == null ? now : in.category();
    if (now != to && (now == ItemCategory.SHARED || to == ItemCategory.SHARED)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐은 분류를 바꿀 수 없어요.");
    }
    if (to == ItemCategory.SHARED && Boolean.FALSE.equals(in.visible())) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐은 늘 공개돼요.");
    }
    if (to != ItemCategory.SHARED && (in.needsPurchase() != null || in.changesAssignee())) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐에서만 할 수 있어요.");
    }
    boolean badVisible = to == ItemCategory.REQUIRED && in.visible() != null;
    boolean badLocation = to == ItemCategory.SHARED && in.location() == ItemLocation.ON_BODY;
    if (badVisible || badLocation) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
  }
}

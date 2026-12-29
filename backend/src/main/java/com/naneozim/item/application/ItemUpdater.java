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
import com.naneozim.item.domain.WeightOrigin;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import java.sql.Types;
import java.util.List;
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
  private final PackingDefaults defaults;
  private final PurchaseExpenses purchases;
  private final CatalogChoices choices;
  private final ItemLocks locks;
  private final SaveCarriage carriage;

  ItemUpdater(
      ItemRepository items,
      RequiredItemStateRepository states,
      RequiredStates requiredStates,
      Membership membership,
      Catalog catalog,
      JdbcClient jdbc,
      PackingDefaults defaults,
      PurchaseExpenses purchases,
      CatalogChoices choices,
      ItemLocks locks,
      SaveCarriage carriage) {
    this.items = items;
    this.states = states;
    this.requiredStates = requiredStates;
    this.membership = membership;
    this.catalog = catalog;
    this.jdbc = jdbc;
    this.defaults = defaults;
    this.purchases = purchases;
    this.choices = choices;
    this.locks = locks;
    this.carriage = carriage;
  }

  @Transactional
  public OwnItem update(
      long tripId, long userId, long itemId, ItemChange in, Function<OwnItem, Record> view) {
    long me = membership.requireMemberId(tripId, userId);
    // 고른 품목은 잠그기 전에 찾고, 사전에 없으면 짐을 찾은 뒤(남의 개인 짐은 404 먼저) 400으로 던진다
    boolean choosing = in.changesCatalogItem();
    Optional<CatalogMatch> chosen =
        in.catalogItemId() != null ? choices.find(in.catalogItemId()) : Optional.empty();
    if (in.name() != null || choosing) {
      // 필수 짐 이름이나 고른 품목이 바뀌면 모든 값 행의 예상 무게가 바뀐다. 참여 중인 멤버도 새 무게를 받도록 trip 행부터 잠근다.
      requiredStates.lockTrip(tripId);
    }
    locks.lockToChange(tripId, itemId, me, in.assigneeMemberId());
    Item item =
        items
            .findVisible(itemId, tripId, me)
            .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
    // 필수 짐의 이름과 품목은 모두의 목록을 바꾸므로 확정을 다시 검사할 멤버를 ID 순서로 함께 잠근다(#659)
    List<Long> everyone =
        item.getCategory() == ItemCategory.REQUIRED && (in.name() != null || choosing)
            ? membership.lockAllForPacking(tripId)
            : List.of();
    if (!(item instanceof SharedItem)) {
      defaults.lockActive(me);
    }
    validate(item.getCategory(), in);
    if (in.catalogItemId() != null && chosen.isEmpty()) {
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
    SaveCarriage.Subject before =
        new SaveCarriage.Subject(oldCatalogId, valuesOf(item, me).conditions());
    Long assigneeBefore = item instanceof SharedItem shared ? shared.getAssigneeMemberId() : null;
    PackingValues sharedBefore = item instanceof SharedItem shared ? shared.getValues() : null;
    if (in.name() != null || choosing) {
      String name = in.name() == null ? item.getName() : ItemService.validName(in.name());
      rename(item, name, choosing, chosen, me);
    }
    boolean renamed =
        !oldName.equals(item.getName()) || !Objects.equals(oldCatalogId, item.getCatalogItemId());
    if (item instanceof SharedItem shared) {
      shared.changeValues(change(shared.getValues(), in, item));
      if (in.needsPurchase() != null) {
        requireNoPurchase(shared, in.needsPurchase(), me);
        shared.changeNeedsPurchase(in.needsPurchase());
      }
      if (reassign) {
        // 담당자가 바뀌면 보낸 위치보다 새 담당자의 기본값이 앞선다. 이름을 바꿨으면 새 품목으로 계산한다
        Long assignee = in.assigneeMemberId();
        shared.assign(assignee, defaults.sharedLocation(assignee, shared.getCatalogItemId()));
      }
    } else if (item instanceof PersonalItem personal) {
      PackingValues changed = change(personal.getValues(), in, item);
      if (changesBag(personal.getValues(), changed) || renamed) {
        defaults.release(me);
      }
      personal.changeValues(changed);
      if (in.visible() != null) {
        personal.changeVisible(in.visible());
      }
    } else {
      RequiredItemState mine = myState(item, me);
      PackingValues changed = change(mine.getValues(), in, item);
      if (changesBag(mine.getValues(), changed)) {
        defaults.release(me);
      }
      mine.changeValues(changed);
    }
    // 새로 전면 금지가 되는 수정만 막는다. 이미 금지인 짐의 다른 값은 고칠 수 있다(S25)
    SaveCarriage.Subject after =
        new SaveCarriage.Subject(item.getCatalogItemId(), valuesOf(item, me).conditions());
    if (!before.equals(after)) {
      Long carrier = item instanceof SharedItem shared ? shared.getAssigneeMemberId() : (Long) me;
      carriage.requireNotProhibited(tripId, carrier, before, after);
    }
    items.flush();
    // 남의 확정도 영향이 있을 때만 푼다: 공용 짐은 담당자(바뀌면 옛 담당자도), 필수 짐 이름은 모든 멤버
    if (item instanceof SharedItem shared
        && (reassign || renamed || changesBag(sharedBefore, shared.getValues()))) {
      defaults.recheck(tripId, shared.getAssigneeMemberId());
    }
    if (reassign) {
      defaults.recheck(tripId, assigneeBefore);
    }
    if (renamed) {
      everyone.forEach(member -> defaults.recheck(tripId, member));
    }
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

  /** 내 수량·무게·위치·추가 조건이 실제로 바뀌는지. 바뀌면 내 확정을 푼다. 체크와 공개는 풀지 않고, 공용 짐과 필수 짐 이름은 다시 검사한다(S19). */
  private static boolean changesBag(PackingValues before, PackingValues after) {
    return before.quantity() != after.quantity()
        || !Objects.equals(before.weightG(), after.weightG())
        || before.location() != after.location()
        || !Objects.equals(before.conditions(), after.conditions());
  }

  /** 보낸 값만 바꾼다. item은 이름과 품목을 이미 바꾼 뒤여야 예상 무게의 출처가 맞다. */
  private PackingValues change(PackingValues values, ItemChange in, Item item) {
    PackingValues changed = values;
    if (in.quantity() != null) {
      changed = changed.withQuantity(in.quantity());
    }
    if (in.weightG() != null) {
      Optional<CatalogMatch> match =
          Optional.ofNullable(item.getCatalogItemId()).flatMap(catalog::byId);
      ItemService.Weight weight = ItemService.Weight.of(in.weightG(), in.weightEstimated(), match);
      changed = changed.withWeight(weight.grams(), weight.origin());
    }
    if (in.location() != null) {
      changed = changed.withLocation(in.location());
    }
    if (in.conditions() != null) {
      changed = changed.withConditions(in.conditions().orNull());
    }
    return changed;
  }

  /**
   * 이름이 바뀌면 품목을 다시 찾고, 직접 넣지 않은 무게를 새 품목의 예상 무게로 바꾼다. 이름 확인에서 고른 품목이 있으면 이름으로 찾지 않고 그 품목으로 정한다(log
   * 12/22). choosing인데 고른 품목이 없으면 이름이 그대로여도 다시 찾는다(#712). 다른 물건이 되면 추가 조건을 비운다(S25). 필수 짐은 모든 멤버의
   * 값에 같은 규칙.
   */
  private void rename(
      Item item, String name, boolean choosing, Optional<CatalogMatch> chosen, long me) {
    boolean sameName = name.equals(item.getName());
    if (sameName && !choosing) {
      return;
    }
    Optional<CatalogMatch> match = chosen.isPresent() ? chosen : catalog.match(name);
    if (sameName
        && Objects.equals(
            match.map(CatalogMatch::catalogItemId).orElse(null), item.getCatalogItemId())) {
      return;
    }
    boolean sameCatalog =
        item.getCatalogItemId() != null
            && match.filter(m -> item.getCatalogItemId() == m.catalogItemId()).isPresent();
    Integer estimate = match.map(CatalogMatch::defaultWeightG).orElse(null);
    item.rename(
        name,
        match.map(CatalogMatch::catalogItemId).orElse(null),
        match.map(CatalogMatch::name).orElse(null));
    if (item instanceof SharedItem shared) {
      shared.changeValues(renamed(shared.getValues(), estimate, sameCatalog));
    } else if (item instanceof PersonalItem personal) {
      personal.changeValues(renamed(personal.getValues(), estimate, sameCatalog));
    } else {
      jdbc.sql(
              """
              update required_item_state
              set weight_g = :weightG, weight_estimated = :estimated, weight_source = :source,
                  updated_at = now()
              where item_id = :id and member_id <> :me and (weight_g is null or weight_estimated)
              """)
          .param("weightG", estimate, Types.INTEGER)
          .param("estimated", estimate != null)
          .param("source", estimate == null ? null : WeightOrigin.CATALOG.name(), Types.VARCHAR)
          .param("id", item.getId())
          .param("me", me)
          .update();
      if (!sameCatalog) {
        jdbc.sql(
                """
                update required_item_state set conditions = null, updated_at = now()
                where item_id = :id and member_id <> :me and conditions is not null
                """)
            .param("id", item.getId())
            .param("me", me)
            .update();
      }
      // 내 값은 엔티티로만 바꾼다. SQL로도 바꾸면 요청이 옛 값과 같은 값을 보낼 때 저장되지 않는다
      RequiredItemState mine = myState(item, me);
      mine.changeValues(renamed(mine.getValues(), estimate, sameCatalog));
    }
  }

  private static PackingValues renamed(
      PackingValues values, Integer estimate, boolean sameCatalog) {
    PackingValues estimated = values.withEstimate(estimate);
    return sameCatalog ? estimated : estimated.withConditions(null);
  }

  private PackingValues valuesOf(Item item, long me) {
    return switch (item) {
      case SharedItem shared -> shared.getValues();
      case PersonalItem personal -> personal.getValues();
      default -> myState(item, me).getValues();
    };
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

  /** 분류 변경, 공용 짐 비공개, 공용 짐이 아닌 짐의 구매 표시·담당자는 정해진 문구의 400. */
  private static void validate(ItemCategory now, ItemChange in) {
    if (in.category() != null && in.category() != now) {
      String message =
          now == ItemCategory.SHARED || in.category() == ItemCategory.SHARED
              ? "공용 짐은 분류를 바꿀 수 없어요."
              : "짐을 추가한 뒤에는 분류를 바꿀 수 없어요.";
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, message);
    }
    if (now == ItemCategory.SHARED && Boolean.FALSE.equals(in.visible())) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐은 늘 공개돼요.");
    }
    if (now != ItemCategory.SHARED && (in.needsPurchase() != null || in.changesAssignee())) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐에서만 할 수 있어요.");
    }
    boolean badVisible = now == ItemCategory.REQUIRED && in.visible() != null;
    boolean badLocation = now == ItemCategory.SHARED && in.location() == ItemLocation.ON_BODY;
    boolean badWeight = in.weightEstimated() && in.weightG() == null;
    if (badVisible || badLocation || badWeight) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
  }
}

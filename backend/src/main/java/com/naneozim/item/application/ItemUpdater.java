package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 짐 수정(api.md 짐 PATCH, S5). 남의 개인 짐은 version을 보기 전에 404로 거르고(ADR 0004), 짐 행을 잠근 뒤 version을 비교한다.
 * 409의 latest는 api 계층이 넘긴 view로 응답을 만든다. 확정 풀기는 #30에서 덧붙인다.
 */
@Service
public class ItemUpdater {

  private final ItemRepository items;
  private final Membership membership;
  private final Catalog catalog;
  private final JdbcClient jdbc;

  ItemUpdater(ItemRepository items, Membership membership, Catalog catalog, JdbcClient jdbc) {
    this.items = items;
    this.membership = membership;
    this.catalog = catalog;
    this.jdbc = jdbc;
  }

  @Transactional
  public OwnItem update(
      long tripId, long userId, long itemId, ItemChange in, Function<OwnItem, Record> view) {
    long me = membership.requireMemberId(tripId, userId);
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
    if (item.getCategory() == ItemCategory.REQUIRED) {
      // 필수 짐 수정은 다음 PR에서 멤버별 값 행과 함께 넣는다
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    validate(item.getCategory(), in);
    if (item.getVersion() != in.version()) {
      throw ApiException.conflict(ErrorCode.ITEM_VERSION_CONFLICT, view.apply(own(item)));
    }
    if (in.name() != null) {
      rename(item, ItemService.validName(in.name()));
    }
    if (item instanceof SharedItem shared) {
      shared.changeValues(change(shared.getValues(), in));
      if (in.needsPurchase() != null) {
        shared.changeNeedsPurchase(in.needsPurchase());
      }
    } else if (item instanceof PersonalItem personal) {
      personal.changeValues(change(personal.getValues(), in));
      if (in.visible() != null) {
        personal.changeVisible(in.visible());
      }
    }
    items.flush();
    return own(item);
  }

  private static PackingValues change(PackingValues values, ItemChange in) {
    return values.with(in.quantity(), in.weightG(), in.location());
  }

  /** 이름이 바뀌면 품목을 다시 찾고, 직접 넣지 않은 무게를 새 품목의 예상 무게로 바꾼다. */
  private void rename(Item item, String name) {
    if (name.equals(item.getName())) {
      return;
    }
    Optional<CatalogMatch> match = catalog.match(name);
    Integer estimate = match.map(CatalogMatch::defaultWeightG).orElse(null);
    item.rename(name, match.map(CatalogMatch::catalogItemId).orElse(null));
    if (item instanceof SharedItem shared) {
      shared.changeValues(shared.getValues().withEstimate(estimate));
    } else if (item instanceof PersonalItem personal) {
      personal.changeValues(personal.getValues().withEstimate(estimate));
    }
  }

  private static OwnItem own(Item item) {
    return new OwnItem(
        item,
        item instanceof SharedItem shared ? shared.getValues() : ((PersonalItem) item).getValues());
  }

  /** 공용이 들어가는 분류 바꾸기, 공용 짐 비공개, 공용 짐이 아닌 짐의 구매 표시는 정해진 문구의 400. */
  private static void validate(ItemCategory now, ItemChange in) {
    ItemCategory to = in.category() == null ? now : in.category();
    if (now != to && (now == ItemCategory.SHARED || to == ItemCategory.SHARED)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐은 분류를 바꿀 수 없어요.");
    }
    if (now != to) {
      // 필수↔개인은 다음 PR에서 값 행과 함께 바꾼다
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    if (to == ItemCategory.SHARED && Boolean.FALSE.equals(in.visible())) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐은 늘 공개돼요.");
    }
    if (to != ItemCategory.SHARED && in.needsPurchase() != null) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐에서만 할 수 있어요.");
    }
    if (to == ItemCategory.SHARED && in.location() == ItemLocation.ON_BODY) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
  }
}

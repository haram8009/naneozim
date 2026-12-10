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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 짐 추가(api.md 짐, S5). */
@Service
public class ItemService {

  private static final String SHARED_ONLY = "공용 짐에서만 할 수 있어요.";
  private static final String SHARED_ALWAYS_VISIBLE = "공용 짐은 늘 공개돼요.";

  private final ItemRepository items;
  private final Membership membership;
  private final Catalog catalog;

  ItemService(ItemRepository items, Membership membership, Catalog catalog) {
    this.items = items;
    this.membership = membership;
    this.catalog = catalog;
  }

  /** 개인 짐은 부른 사람이 주인인 비공개 짐(visible 기본 false). */
  @Transactional
  public OwnItem create(long tripId, long userId, NewItem in) {
    long me = membership.requireMemberId(tripId, userId);
    String name = validName(in.name());
    validate(tripId, in);
    Optional<CatalogMatch> match = catalog.match(name);
    Long catalogId = match.map(CatalogMatch::catalogItemId).orElse(null);
    PackingValues values =
        new PackingValues(
            in.quantity() == null ? 1 : in.quantity(),
            in.weightG() != null
                ? in.weightG()
                : match.map(CatalogMatch::defaultWeightG).orElse(null),
            in.weightG() == null && match.isPresent(),
            in.location() == null ? ItemLocation.CHECKED : in.location(),
            false);
    boolean purchase = Boolean.TRUE.equals(in.needsPurchase());
    boolean visible = Boolean.TRUE.equals(in.visible());
    Item item =
        switch (in.category()) {
          case SHARED ->
              new SharedItem(tripId, name, catalogId, values, in.assigneeMemberId(), purchase);
          case PERSONAL -> new PersonalItem(tripId, me, name, catalogId, values, visible);
          // 필수 짐 추가는 다음 PR에서 모든 멤버의 값 행과 함께 만든다
          case REQUIRED -> throw ApiException.of(ErrorCode.INVALID_INPUT);
        };
    return new OwnItem(items.save(item), values);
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
        in.assigneeMemberId() != null && !membership.isActiveMember(in.assigneeMemberId(), tripId);
    if (badVisible || badLocation || badAssignee) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
  }

  /** 앞뒤 공백을 지운 1~20자(코드 포인트). */
  static String validName(String name) {
    String stripped = name == null ? "" : name.strip();
    int length = stripped.codePointCount(0, stripped.length());
    if (length < 1 || length > 20) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return stripped;
  }
}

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
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 짐 추가·삭제(api.md 짐, S5). 확정 풀기는 #30, 구매 지출이 있는 공용 짐 삭제는 #34·#36에서 덧붙인다. */
@Service
public class ItemService {

  private static final String SHARED_ONLY = "공용 짐에서만 할 수 있어요.";
  private static final String SHARED_ALWAYS_VISIBLE = "공용 짐은 늘 공개돼요.";

  private final ItemRepository items;
  private final Membership membership;
  private final Catalog catalog;
  private final JdbcClient jdbc;

  ItemService(ItemRepository items, Membership membership, Catalog catalog, JdbcClient jdbc) {
    this.items = items;
    this.membership = membership;
    this.catalog = catalog;
    this.jdbc = jdbc;
  }

  /** 개인 짐은 부른 사람이 주인인 비공개 짐(visible 기본 false). 필수 짐은 모든 멤버에게 값을 만들고 부른 사람의 값을 돌려준다. */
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
              items.save(
                  new SharedItem(tripId, name, catalogId, values, in.assigneeMemberId(), purchase));
          case PERSONAL ->
              items.save(new PersonalItem(tripId, me, name, catalogId, values, visible));
          case REQUIRED -> createRequired(tripId, me, name, catalogId, values);
        };
    return new OwnItem(item, values);
  }

  /**
   * 공용·필수 짐은 누구나, 개인 짐은 주인만. 남의 개인 짐은 없는 짐과 같은 404(NT16). 필수 짐의 값 행은 FK로 함께 지워진다. 같은 짐을 동시에 지우면 늦은
   * 쪽은 지운 행이 없어 404다(엔티티 삭제는 @Version 충돌로 500이 된다).
   */
  @Transactional
  public void delete(long tripId, long userId, long itemId) {
    long me = membership.requireMemberId(tripId, userId);
    int deleted =
        jdbc.sql(
                """
                delete from item
                where id = :id and trip_id = :tripId
                  and (category <> 'PERSONAL' or owner_member_id = :me)
                """)
            .param("id", itemId)
            .param("tripId", tripId)
            .param("me", me)
            .update();
    if (deleted == 0) {
      throw ApiException.of(ErrorCode.ITEM_NOT_FOUND);
    }
  }

  /**
   * 필수 짐과 나가지 않은 모든 멤버의 값 행. 참여와 겹쳐 값 행이 빠지지 않도록 trip 행을 잠근다(log 12/10 필수 짐 값 행과 잠금). 다른 멤버의 값은 수량
   * 1, 품목의 예상 무게, 위탁, 체크 안 함.
   */
  private Item createRequired(
      long tripId, long me, String name, Long catalogId, PackingValues mine) {
    jdbc.sql("select id from trip where id = :tripId for update")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
    Item item = items.saveAndFlush(new RequiredItem(tripId, name, catalogId));
    jdbc.sql(
            """
            insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                             weight_estimated, location, checked, updated_at)
            values (:itemId, :memberId, :tripId, :quantity, :weightG, :estimated, :location, false, now())
            """)
        .param("itemId", item.getId())
        .param("memberId", me)
        .param("tripId", tripId)
        .param("quantity", mine.quantity())
        .param("weightG", mine.weightG(), java.sql.Types.INTEGER)
        .param("estimated", mine.weightEstimated())
        .param("location", mine.location().name())
        .update();
    jdbc.sql(
            """
            insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                             weight_estimated, location, checked, updated_at)
            select :itemId, m.id, m.trip_id, 1, c.default_weight_g, c.id is not null, 'CHECKED',
                   false, now()
            from member m
            left join catalog_item c on c.id = :catalogId
            where m.trip_id = :tripId and m.left_at is null
            on conflict (item_id, member_id) do nothing
            """)
        .param("itemId", item.getId())
        .param("catalogId", catalogId, java.sql.Types.BIGINT)
        .param("tripId", tripId)
        .update();
    return item;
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

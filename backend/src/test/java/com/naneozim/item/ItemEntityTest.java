package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.RequiredItem;
import com.naneozim.item.domain.RequiredItemState;
import com.naneozim.item.domain.RequiredItemStateRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.item.domain.WeightOrigin;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 짐 엔티티: 단일 테이블 상속으로 분류마다 클래스를 나눈다(ADR 0006)
@IntegrationTest
class ItemEntityTest {

  @Autowired ItemRepository items;
  @Autowired RequiredItemStateRepository states;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long member;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    member = fixtures.member(trip, fixtures.user(30_000 + trip), "하람", null);
  }

  @Test
  void 공용_짐과_개인_짐은_분류에_맞는_클래스로_다시_읽는다() {
    PackingValues values =
        new PackingValues(
            2,
            300,
            true,
            ItemLocation.CHECKED,
            false,
            WeightOrigin.AI,
            new ConditionValues(
                null, new BigDecimal("10000"), new BigDecimal("3.7"), 100, true, null, null, null));
    PackingValues noWeight =
        new PackingValues(1, null, false, ItemLocation.ON_BODY, false, null, null);
    long shared = items.save(new SharedItem(trip, "멀티탭", null, values, null, true)).getId();
    long personal = items.save(new PersonalItem(trip, member, "부적", null, noWeight, false)).getId();

    assertThat(items.findById(shared))
        .get()
        .isInstanceOfSatisfying(
            SharedItem.class,
            i ->
                assertThat(List.of(i.getValues(), i.isNeedsPurchase()))
                    .containsExactly(values, true));
    assertThat(items.findById(personal))
        .get()
        .isInstanceOfSatisfying(
            PersonalItem.class,
            i ->
                assertThat(List.of(i.getOwnerMemberId(), i.getValues()))
                    .containsExactly(member, noWeight));
  }

  @Test
  void 필수_짐과_멤버별_값을_다시_읽는다() {
    long id = items.save(new RequiredItem(trip, "여권", null)).getId();
    // 값 행은 INSERT … ON CONFLICT DO NOTHING으로만 만든다(V5). 저장소는 읽기만 한다
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                         weight_estimated, location, checked, updated_at)
        values (?, ?, ?, 1, 50, true, 'ON_BODY', true, now())
        """,
        id,
        member,
        trip);

    assertThat(items.findById(id)).get().isInstanceOf(RequiredItem.class);
    assertThat(states.findById(new RequiredItemState.Key(id, member)))
        .get()
        .extracting(RequiredItemState::getValues)
        .isEqualTo(new PackingValues(1, 50, true, ItemLocation.ON_BODY, true, null, null));
  }
}

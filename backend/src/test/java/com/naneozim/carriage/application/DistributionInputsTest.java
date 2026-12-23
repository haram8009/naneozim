package com.naneozim.carriage.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.naneozim.common.error.ApiException;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.member.application.Membership;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import com.naneozim.trip.domain.Route;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@IntegrationTest
class DistributionInputsTest {
  @Autowired JdbcTemplate jdbc;
  @Autowired DistributionInputs inputs;
  @MockitoSpyBean Membership membership;
  long trip, user, me, other;

  @BeforeEach
  void setup() {
    var f = new TripFixtures(jdbc);
    trip = f.trip();
    user = f.user(97000000 + trip * 3);
    me = f.member(trip, user, "나", null);
    other = f.member(trip, f.user(97000001 + trip * 3), "동행", null);
    f.member(trip, f.user(97000002 + trip * 3), "나감", null, Instant.now());
    jdbc.update("update member set confirmed_at=now() where trip_id=? and left_at is null", trip);
    String bags =
        """
      insert into member_baggage(member_id,no_flight,cabin_allowance_g,checked_allowance_g,bag_weight_g,updated_at)
      values (?,false,7000,0,500,now()), (?,false,7000,15000,300,now())
      """;
    jdbc.update(bags, me, other);
  }

  @Test
  void 미정_행은_따로_두고_개인_필수_기존담당과_가방을_한번씩_센다() {
    personal("CABIN");
    String required =
        """
      with r as (insert into item(trip_id,category,name,version,created_at,updated_at)
        values (?,'REQUIRED','여권',0,now(),now()) returning id)
      insert into required_item_state(item_id,member_id,trip_id,quantity,weight_g,weight_estimated,location,updated_at)
      select id,?,?,2,50,false,'CABIN',now() from r
      """;
    jdbc.update(required, trip, me, trip);
    shared(other, 200, "보조배터리");
    long a = shared(null, 100, "보조배터리");
    long b = shared(null, 300, "보조배터리");
    var s = inputs.read(trip, user);
    assertThat(s.people()).hasSize(2);
    assertThat(s.people().getFirst().cabinG()).isEqualTo(1200);
    assertThat(s.people().getLast().checkedG()).isEqualTo(300);
    assertThat(s.people().getLast().cabinG()).isEqualTo(200);
    assertThat(s.rows()).extracting(r -> r.id()).containsExactly(a, b);
    for (var row : s.rows()) {
      var c = row.choices().getFirst();
      assertThat(row.choices()).hasSize(1);
      assertThat(c.memberId()).isEqualTo(other);
      assertThat(c.location()).isEqualTo(ItemLocation.CABIN);
      assertThat(c.remainingQuantity()).isEqualTo(1);
    }
    jdbc.update("update item set conditions=null where id=?", b);
    assertThat(inputs.read(trip, user).rows().getLast().needsReview()).isTrue();
  }

  @Test
  void 미확정과_누락을_함께_알리고_비멤버는_거절한다() {
    jdbc.update("delete from member_baggage where member_id=?", other);
    jdbc.update("update member set confirmed_at=null where id=?", me);
    long missing = shared(null, null, "상의");
    var s = inputs.read(trip, user);
    assertThat(s.unconfirmed()).containsExactly(me, other);
    assertThat(s.missing()).containsExactly(missing);
    assertThat(s.rows()).isEmpty();
    assertThatThrownBy(() -> inputs.read(trip, -1)).isInstanceOf(ApiException.class);
  }

  @Test
  void 항공편이_없으면_몸에_지닌_짐과_가방까지_포함하고_위치를_두지_않는다() {
    jdbc.update(
        "update member_baggage set no_flight=true,cabin_allowance_g=null,checked_allowance_g=null where member_id in (?,?)",
        me,
        other);
    personal("ON_BODY");
    jdbc.update("update item set quantity=2 where id=?", shared(null, 2000000000, "상의"));
    var s = inputs.read(trip, user);
    assertThat(s.people().getFirst().totalG()).isEqualTo(1100);
    assertThat(s.rows().getFirst().weightG()).isEqualTo(4000000000L);
    assertThat(s.rows().getFirst().choices()).hasSize(2).allMatch(c -> c.location() == null);
  }

  @Test
  void 멤버_검사_뒤_추가한_짐은_다음_조회에만_반영한다() {
    doAnswer(
            call -> {
              Object id = call.callRealMethod();
              CompletableFuture.runAsync(() -> shared(null, 100, "상의")).join();
              return id;
            })
        .when(membership)
        .requireMemberId(trip, user);
    assertThat(inputs.read(trip, user).nothingToAssign()).isTrue();
    var row = inputs.read(trip, user).rows().getFirst();
    assertThat(row.choices()).hasSize(3);
  }

  @ParameterizedTest
  @EnumSource(Route.class)
  void 스프레이는_다른_품목의_기존_용량도_뺀다(Route route) {
    jdbc.update("update trip set route=? where id=?", route.name(), trip);
    String spray =
        "update item set conditions='{\"containerMl\":100,\"aerosol\":true}' where id in (?,?)";
    jdbc.update(spray, shared(me, 100, "선크림"), shared(null, 100, "데오드란트"));
    var row = inputs.read(trip, user).rows().getFirst();
    assertThat(row.choices().getFirst().volumes())
        .containsExactly(new DistributionInputs.Volume("AEROSOL", 100, 1900));
  }

  void personal(String location) {
    String sql =
        """
      insert into item(trip_id,category,name,owner_member_id,quantity,weight_g,weight_estimated,location,
        visible,checked,version,created_at,updated_at,catalog_item_id,conditions)
      select ?,'PERSONAL','비공개',?,2,300,false,?,false,false,0,now(),now(),id,'{"batteryWh":37}'
      from catalog_item where name='보조배터리'
      """;
    jdbc.update(sql, trip, me, location);
  }

  long shared(Long owner, Integer weight, String name) {
    String sql =
        """
      insert into item(trip_id,category,name,assignee_member_id,quantity,weight_g,weight_estimated,location,
        needs_purchase,checked,version,created_at,updated_at,catalog_item_id,conditions)
      select ?,'SHARED',name,?,1,?,false,'CABIN',false,false,0,now(),now(),id,'{"batteryWh":37}'
      from catalog_item where name=? returning id
      """;
    return jdbc.queryForObject(sql, Long.class, trip, owner, weight, name);
  }
}

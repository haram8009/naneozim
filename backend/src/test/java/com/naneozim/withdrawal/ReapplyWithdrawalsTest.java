package com.naneozim.withdrawal;

import static com.naneozim.support.TripFixtures.publicId;
import static com.naneozim.withdrawal.WithdrawalScene.ok;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.support.IntegrationTest;
import com.naneozim.withdrawal.WithdrawalScene.Person;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** 백업을 되살린 뒤 다시 지우는 SQL(infra/reapply-withdrawals.sql)이 회원 탈퇴 API와 같은 결과를 남기는지 본다(#470). */
@IntegrationTest
class ReapplyWithdrawalsTest {

  private static final Path SCRIPT = Path.of("../infra/reapply-withdrawals.sql");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  WithdrawalScene scene;

  @BeforeEach
  void setUp() {
    scene = new WithdrawalScene(mvc, jdbc);
  }

  private record Rooms(Person haram, Person minji, List<Long> trips) {}

  @Test
  void 회원_탈퇴_API와_같은_결과를_남긴다() throws Exception {
    Rooms byApi = rooms();
    Rooms bySql = rooms();
    assertThat(state(bySql)).isEqualTo(state(byApi));

    assertThat(scene.withdraw(byApi.minji()).getStatus()).isEqualTo(204);
    reapply(bySql.minji());

    assertThat(state(bySql)).isEqualTo(state(byApi));
    assertThat(state(bySql).get("account")).containsExactly("0");
    // 한 번 더 돌려도 바뀌지 않는다
    reapply(bySql.minji());
    assertThat(state(bySql)).isEqualTo(state(byApi));
  }

  @Test
  void 적은_순서대로_번호가_붙고_목록에_없는_사람은_그대로다() throws Exception {
    Person haram = scene.person();
    Person minji = scene.person();
    Person junho = scene.person();
    long trip = scene.trip(haram, "하람");
    long h = scene.memberId(haram, trip);
    long m = scene.join(minji, trip, "민지");
    long j = scene.join(junho, trip, "준호");
    ok(scene.spend(junho, trip, 30_000, j, h, m, j));

    reapply(minji, haram);

    assertThat(
            jdbc.queryForList(
                "select id from member where trip_id = ? and withdrawn_at is not null"
                    + " order by withdrawn_at, id",
                Long.class,
                trip))
        .containsExactly(m, h);
    assertThat(scene.host(trip)).isEqualTo(j);
    assertThat(ok(scene.get(junho, "/trips/" + publicId(trip) + "/expenses")))
        .contains("탈퇴한 멤버 1", "탈퇴한 멤버 2", "준호");
  }

  /** 민지가 일반 멤버, 방장, 마지막 멤버인 방과 이미 나간 방. */
  private Rooms rooms() throws Exception {
    Person haram = scene.person();
    Person minji = scene.person();
    long asMember = scene.trip(haram, "하람");
    long m = scene.join(minji, asMember, "민지");
    long asHost = scene.trip(minji, "민지");
    scene.join(haram, asHost, "하람");
    long alone = scene.trip(minji, "민지");
    long left = scene.trip(haram, "하람");
    scene.join(minji, left, "민지");
    for (long trip : new long[] {asMember, asHost, alone, left}) {
      ok(scene.addItem(minji, trip, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}"));
      ok(scene.addPersonal(minji, trip, "책"));
      ok(scene.saveBaggage(minji, trip));
    }
    // 보조배터리는 위험 품목이라 담당을 풀면 위치가 비고, 텐트는 위탁이 된다
    for (String name : List.of("텐트", "보조배터리")) {
      ok(scene.check(minji, asMember, scene.shared(haram, asMember, name, m)));
    }
    ok(scene.spend(minji, asMember, 90_000, m, m, scene.memberId(haram, asMember)));
    ok(scene.feedback(minji));
    ok(scene.feedback(haram));
    ok(scene.saveFavorite(minji));
    ok(scene.saveFavorite(haram));
    ok(scene.leave(minji, left));
    return new Rooms(haram, minji, List.of(asMember, asHost, alone, left));
  }

  private void reapply(Person... people) throws Exception {
    String ids =
        Stream.of(people).map(p -> String.valueOf(p.userId())).collect(Collectors.joining(","));
    jdbc.execute(Files.readString(SCRIPT).replace(":'user_ids'", "'{" + ids + "}'"));
  }

  /** ID와 시각을 뺀 상태. 시각은 있는지만 본다. ID는 시퀀스를 묶음으로 받아 만든 순서와 다를 수 있어 이름으로 줄 세운다. */
  private Map<String, List<String>> state(Rooms rooms) {
    String in = rooms.trips().stream().map(String::valueOf).collect(Collectors.joining(","));
    long minji = rooms.minji().userId();
    return Map.of(
        "trip",
        rows(
            "select t.closed_at is not null, h.name from trip t left join member h"
                + " on h.id = t.host_member_id where t.id in (%s) order by t.id".formatted(in)),
        "member",
        rows(
            """
            select name, user_id is null, left_at is null, withdrawn_at is null,
                   confirmed_at is null, last_opened_at is null, initial_items_chosen_at is null
            from member where trip_id in (%s) order by trip_id, id
            """
                .formatted(in)),
        "item",
        rows(
            """
            select category, name, owner_member_id is null, assignee_member_id is null, checked,
                   location, quantity, needs_purchase, version
            from item where trip_id in (%s) order by trip_id, category, name, owner_member_id
            """
                .formatted(in)),
        "required_item_state",
        rows(
            """
            select m.name, s.quantity, s.checked from required_item_state s
            join member m on m.id = s.member_id join item i on i.id = s.item_id
            where s.trip_id in (%s) order by s.trip_id, m.id, i.name
            """
                .formatted(in)),
        "member_baggage",
        rows(
            """
            select m.name, b.cabin_allowance_g from member_baggage b
            join member m on m.id = b.member_id where m.trip_id in (%s) order by m.id
            """
                .formatted(in)),
        "item_create_request",
        rows(
            """
            select m.name, count(*) from item_create_request q
            join member m on m.id = q.member_id where m.trip_id in (%s)
            group by m.id, m.name order by m.id
            """
                .formatted(in)),
        "expense",
        rows(
            """
            select e.title, e.amount_won, (select count(*) from expense_share s where s.expense_id = e.id)
            from expense e where e.trip_id in (%s) order by e.id
            """
                .formatted(in)),
        "account",
        rows(
            """
            select (select count(*) from app_user where id = %1$d)
                 + (select count(*) from feedback where user_id = %1$d)
                 + (select count(*) from favorite_item where user_id = %1$d)
                 + (select count(*) from spring_session where principal_name = 'LoginUser[userId=%1$d]')
            """
                .formatted(minji)),
        "other",
        rows(
            """
            select (select count(*) from app_user where id = %1$d),
                   (select count(*) from feedback where user_id = %1$d),
                   (select count(*) from favorite_item where user_id = %1$d),
                   (select count(*) from spring_session where principal_name = 'LoginUser[userId=%1$d]')
            """
                .formatted(rooms.haram().userId())));
  }

  private List<String> rows(String sql) {
    return jdbc.query(
        sql,
        (rs, i) -> {
          StringBuilder row = new StringBuilder();
          for (int c = 1; c <= rs.getMetaData().getColumnCount(); c++) {
            row.append(c == 1 ? "" : "|").append(rs.getString(c));
          }
          return row.toString();
        });
  }
}

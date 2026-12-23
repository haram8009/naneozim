package com.naneozim.carriage.application;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.*;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.util.UUID;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
class DistributionApplyRaceTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;
  long trip, member, first, second;
  Cookie me;
  String path, previewId;
  final UUID key = UUID.randomUUID();

  @BeforeEach
  void setup() throws Exception {
    var f = new TripFixtures(jdbc);
    trip = f.trip();
    path = "/trips/" + publicId(trip);
    long kakao = 1320000000L + trip;
    member = join(f, kakao, "나");
    me = Sessions.login(mvc, kakao);
    first = shared();
    second = shared();
  }

  long join(TripFixtures f, long kakao, String name) {
    long id = f.member(trip, f.user(kakao), name, null);
    jdbc.update("update member set confirmed_at=now() where id=?", id);
    jdbc.update(
        """
        insert into member_baggage(member_id,no_flight,cabin_allowance_g,checked_allowance_g,bag_weight_g,updated_at)
        values (?,false,7000,0,500,now())
        """,
        id);
    return id;
  }

  long shared() {
    return jdbc.queryForObject(
        """
        insert into item(trip_id,category,name,quantity,weight_g,weight_estimated,location,
          needs_purchase,checked,version,created_at,updated_at,catalog_item_id)
        select ?,'SHARED',name,1,100,false,null,false,false,0,now(),now(),id
        from catalog_item where name='상의' returning id
        """,
        Long.class,
        trip);
  }

  MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.cookie(me).with(csrf()).contentType("application/json"))
        .andReturn()
        .getResponse();
  }

  void preview() throws Exception {
    var response = send(post(path + "/distribution/preview"));
    expect(response, 200);
    var json = JsonPath.parse(response.getContentAsString());
    assertThat(json.read("$.status", String.class)).isEqualTo("OPTIMAL");
    assertThat(json.read("$.assignments.length()", Integer.class)).isEqualTo(2);
    previewId = json.read("$.previewId");
  }

  MockHttpServletResponse apply() throws Exception {
    return applyWith(key);
  }

  MockHttpServletResponse applyWith(UUID requestKey) throws Exception {
    return send(
        post(path + "/distribution/apply")
            .header("Idempotency-Key", requestKey.toString())
            .content("{\"previewId\":\"" + previewId + "\"}"));
  }

  void expect(MockHttpServletResponse response, int status) throws Exception {
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
  }

  void conflict(MockHttpServletResponse response) throws Exception {
    expect(response, 409);
    assertThat((String) JsonPath.read(response.getContentAsString(), "$.code"))
        .isEqualTo("DISTRIBUTION_CONFLICT");
  }

  record State(Long assignee, String location, boolean checked, long version) {}

  State state(long id) {
    String sql =
        "select assignee_member_id as assignee,location,checked,version from item where id=?";
    return jdbc.queryForObject(
        sql, org.springframework.jdbc.core.DataClassRowMapper.newInstance(State.class), id);
  }

  void untouched(long id) {
    assertThat(state(id)).isEqualTo(new State(null, null, false, 0));
  }

  void assigned(long id, boolean checked) {
    assertThat(state(id)).isEqualTo(new State(member, "CABIN", checked, 1));
  }

  record Race(MockHttpServletResponse distribution, MockHttpServletResponse other) {}

  // 같은 잠금 앞에 두 요청을 순서대로 세운다.
  Race race(boolean applyFirst, String lock, Callable<MockHttpServletResponse> other)
      throws Exception {
    var pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, lock);
        Callable<MockHttpServletResponse> distribution = this::apply;
        var a = pool.submit(applyFirst ? distribution : other);
        LockWaits.await(jdbc, 1);
        var b = pool.submit(applyFirst ? other : distribution);
        LockWaits.await(jdbc, 2);
        blocker.rollback();
        var one = a.get(20, TimeUnit.SECONDS);
        var two = b.get(20, TimeUnit.SECONDS);
        return applyFirst ? new Race(one, two) : new Race(two, one);
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
  }

  String memberLock() {
    return "select id from member where id=" + member + " for update";
  }

  String tripLock() {
    return "select id from trip where id=" + trip + " for update";
  }

  int receipts() {
    return jdbc.queryForObject(
        "select count(*) from distribution_receipt where member_id=? and preview_id=?",
        Integer.class,
        member,
        UUID.fromString(previewId));
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void 같은_분배안을_동시에_적용하면_같은_키만_영수증을_다시_받는다(boolean sameKey) throws Exception {
    preview();
    UUID otherKey = sameKey ? key : UUID.randomUUID();
    var result = race(true, tripLock(), () -> applyWith(otherKey));
    expect(result.distribution(), 200);
    if (sameKey) {
      expect(result.other(), 200);
      assertThat(result.other().getContentAsString())
          .isEqualTo(result.distribution().getContentAsString());
    } else {
      conflict(result.other());
    }
    assertThat(receipts()).isOne();
    assigned(first, false);
    assigned(second, false);
  }

  @Test
  void 사진으로_개인_짐을_추가하면_이전_안을_적용하지_않는다() throws Exception {
    preview();
    jdbc.update(
        """
      insert into item(trip_id,category,name,owner_member_id,quantity,weight_g,weight_estimated,
        location,visible,checked,version,registration_source,created_at,updated_at)
      values (?,'PERSONAL','사진 짐',?,1,100,false,'CABIN',false,false,0,'PHOTO',now(),now())
      """,
        trip,
        member);
    conflict(apply());
    untouched(first);
    untouched(second);
  }

  @Test
  void 무게가_같아도_반입_조건을_바꾸면_다시_계산한다() throws Exception {
    jdbc.update(
        """
      update item set catalog_item_id=(select id from catalog_item where name='보조배터리'),
        conditions='{"batteryWh":37}' where id=?
      """,
        second);
    preview();
    jdbc.update("update item set conditions=null,version=version+1 where id=?", second);
    conflict(apply());
    untouched(first);
    assertThat(receipts()).isZero();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void 수동_담당_변경과_적용은_먼저_저장한_쪽만_반영된다(boolean applyFirst) throws Exception {
    preview();
    String url = path + "/items/" + first + "/assignee";
    String body = "{\"version\":0,\"assigneeMemberId\":" + (applyFirst ? "null" : member) + "}";
    var result = race(applyFirst, memberLock(), () -> send(post(url).content(body)));
    if (applyFirst) {
      expect(result.distribution(), 200);
      expect(result.other(), 409);
      var latest = JsonPath.parse(result.other().getContentAsString());
      assertThat(latest.read("$.latest.assigneeMemberId", Long.class)).isEqualTo(member);
      assertThat(latest.read("$.latest.version", Integer.class)).isOne();
      assigned(second, false);
    } else {
      expect(result.other(), 200);
      conflict(result.distribution());
      untouched(second);
    }
    assigned(first, false);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void 미정_짐을_체크하면서_적용하면_먼저_저장한_쪽만_반영된다(boolean applyFirst) throws Exception {
    preview();
    var result =
        race(
            applyFirst,
            memberLock(),
            () ->
                send(
                    post(path + "/items/" + first + "/check")
                        .content("{\"version\":0,\"checked\":true}")));
    if (applyFirst) {
      expect(result.distribution(), 200);
      expect(result.other(), 409);
      assigned(first, false);
      assigned(second, false);
    } else {
      expect(result.other(), 200);
      conflict(result.distribution());
      assigned(first, true);
      untouched(second);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void 새_공용_짐이_먼저_저장되면_재계산하고_나중이면_새_짐만_미정이다(boolean applyFirst) throws Exception {
    preview();
    String body = "{\"category\":\"SHARED\",\"name\":\"새 공용 짐\",\"weightG\":100}";
    var result = race(applyFirst, memberLock(), () -> send(post(path + "/items").content(body)));
    expect(result.other(), 201);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from item where trip_id=? and name='새 공용 짐' and assignee_member_id is null",
                Integer.class,
                trip))
        .isOne();
    if (applyFirst) {
      expect(result.distribution(), 200);
      assigned(first, false);
      assigned(second, false);
    } else {
      conflict(result.distribution());
      untouched(first);
      untouched(second);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void 동행이_탈퇴하면_탈퇴한_멤버에게_짐이_남지_않는다(boolean applyFirst) throws Exception {
    long kakao = 1330000000L + trip;
    long companion = join(new TripFixtures(jdbc), kakao, "동행");
    var login = Sessions.login(mvc, kakao);
    preview();
    var result =
        race(
            applyFirst,
            tripLock(),
            () -> mvc.perform(delete("/me").cookie(login).with(csrf())).andReturn().getResponse());
    expect(result.other(), 204);
    String left = "select withdrawn_at is not null from member where id=?";
    String remaining = "select count(*) from item where assignee_member_id=?";
    assertThat(jdbc.queryForObject(left, Boolean.class, companion)).isTrue();
    assertThat(jdbc.queryForObject(remaining, Integer.class, companion)).isZero();
    if (applyFirst) {
      expect(result.distribution(), 200);
    } else {
      conflict(result.distribution());
      untouched(first);
      untouched(second);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void 반입_검토_취소_전에_커밋한_배정만_남는다(boolean applyFirst) throws Exception {
    long catalog =
        jdbc.queryForObject(
            """
            insert into catalog_item (name, default_weight_g, purpose_tag)
            values (?, 100, '테스트') returning id
            """,
            Long.class,
            "검토품" + trip);
    try {
      jdbc.update(
          """
        insert into carriage_review(catalog_item_id,route,status,reviewed_at,review_due_at,evidence)
        values (?,'INTERNATIONAL','EXEMPT',current_date,current_date+30,'분배 테스트')
        """,
          catalog);
      jdbc.update("update item set catalog_item_id=? where id=?", catalog, second);
      preview();
      String cancel =
          "update carriage_review set status='UNREVIEWED', rule_version=rule_version+1 where catalog_item_id=?";
      var result =
          race(
              applyFirst,
              "lock table carriage_review in exclusive mode",
              () -> {
                assertThat(jdbc.update(cancel, catalog)).isOne();
                return null;
              });
      if (applyFirst) {
        expect(result.distribution(), 200);
        assigned(first, false);
        assigned(second, false);
      } else {
        conflict(result.distribution());
        untouched(first);
        untouched(second);
      }
    } finally {
      jdbc.update(
          "update item set catalog_item_id=null where id=? and catalog_item_id=?", second, catalog);
      jdbc.update("delete from carriage_review where catalog_item_id=?", catalog);
      jdbc.update("delete from catalog_item where id=?", catalog);
    }
  }

  @Test
  void 두번째_배정이_실패하면_첫_배정과_성공_영수증이_남지_않는다() throws Exception {
    preview();
    // 행 순서에 기대지 않고 이 방에서 앞선 배정이 보일 때만 실패시킨다.
    jdbc.execute(
        """
        create function fail_second_%d() returns trigger language plpgsql as $$
        begin
          if exists(select 1 from item where trip_id=new.trip_id and id<>new.id
                    and assignee_member_id is not null) then
            raise exception 'second assignment failed';
          end if;
          return new;
        end $$
        """
            .formatted(trip));
    try {
      jdbc.execute(
          """
          create trigger fail_second_%d before update of assignee_member_id on item
          for each row when (new.trip_id=%d and new.assignee_member_id is not null)
          execute function fail_second_%d()
          """
              .formatted(trip, trip, trip));
      var failed = apply();
      assertThat(failed.getStatus()).isIn(409, 500);
      assertThat(receipts()).isZero();
      untouched(first);
      untouched(second);
    } finally {
      jdbc.execute("drop function fail_second_" + trip + "() cascade");
    }
    expect(apply(), 200);
    assertThat(receipts()).isOne();
    assigned(first, false);
    assigned(second, false);
  }
}

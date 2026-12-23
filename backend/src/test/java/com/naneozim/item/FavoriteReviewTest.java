package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.naneozim.support.*;
import jakarta.servlet.http.Cookie;
import java.time.*;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
@TestPropertySource(properties = "packing.favorites.launch=2020-01-01")
class FavoriteReviewTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @MockitoBean InstantSource clock;
  Cookie session;
  long trip, member, user;
  String url;
  LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

  @BeforeEach
  void setup() throws Exception {
    when(clock.instant()).thenReturn(today.atStartOfDay(ZoneOffset.ofHours(9)).toInstant());
    TripFixtures f = new TripFixtures(db);
    trip = f.trip();
    user = f.user(980000000L + trip);
    session = Sessions.login(mvc, 980000000L + trip);
    member = f.member(trip, user, "하람", null);
    url = "/trips/" + publicId(trip) + "/me/favorite-";
    db.update("update member set joined_at=now()-interval '5 days' where id=?", member);
    end("REAL", today.minusDays(1));
  }

  void end(String cohort, LocalDate date) {
    String sql = "update trip set beta_cohort=?,start_date=?,end_date=? where id=?";
    db.update(sql, cohort, date, date, trip);
  }

  long add(String name) {
    return db.queryForObject(
        """
 insert into item(trip_id,owner_member_id,category,name,quantity,weight_estimated,visible,checked,version,registration_source,created_at,updated_at)
 values(?,?,'PERSONAL',?,1,false,false,false,0,'DIRECT',now(),now()) returning id
 """,
        Long.class,
        trip,
        member,
        name);
  }

  ResultActions list() throws Exception {
    return mvc.perform(get(url + "candidates").cookie(session)).andExpect(status().isOk());
  }

  ResultActions submit(String action, String rows) throws Exception {
    return mvc.perform(
        post(url + "review")
            .cookie(session)
            .with(csrf())
            .contentType("application/json")
            .content("{\"action\":\"" + action + "\",\"rows\":[" + rows + "]}"));
  }

  @Test
  void 한국_시간으로_종료일이_지나는_순간부터_추천을_조회하고_저장한다() throws Exception {
    end("REAL", today);
    long id = add("샴푸");
    db.update("update item set conditions='{\"containerMl\":80}' where id=?", id);
    String row = "{\"itemId\":" + id + ",\"version\":0}";
    Instant midnight = today.plusDays(1).atStartOfDay(ZoneOffset.ofHours(9)).toInstant();
    when(clock.instant()).thenReturn(midnight.minusSeconds(1));
    list()
        .andExpect(jsonPath("$.pending").value(false))
        .andExpect(jsonPath("$.manualAvailable").value(false))
        .andExpect(jsonPath("$.items").isEmpty());
    submit("SAVE", row).andExpect(status().isBadRequest());

    when(clock.instant()).thenReturn(midnight);
    list()
        .andExpect(jsonPath("$.pending").value(true))
        .andExpect(jsonPath("$.manualAvailable").value(true))
        .andExpect(jsonPath("$.items[0].itemId").value(id));
    submit("SAVE", row).andExpect(status().isNoContent());
    mvc.perform(get("/me/favorite-items").cookie(session))
        .andExpect(jsonPath("$.items[0].conditions.containerMl").value(80));
    list().andExpect(jsonPath("$.pending").value(false));
  }

  @Test
  void 로그인하지_않으면_조회와_완료를_거절한다() throws Exception {
    mvc.perform(get(url + "candidates")).andExpect(status().isUnauthorized());
    mvc.perform(post(url + "review").with(csrf())).andExpect(status().isUnauthorized());
  }

  @Test
  void 다른_계정의_짐과_완료는_보이지_않고_탈퇴와_폐쇄_후에는_접근하지_못한다() throws Exception {
    var fixtures = new TripFixtures(db);
    long kakao = 981000000L + trip;
    long second = fixtures.member(trip, fixtures.user(kakao), "수빈", null);
    Cookie other = Sessions.login(mvc, kakao);
    db.update("update member set joined_at=now()-interval '4 days' where id=?", second);
    long privateItem = add("비공개 짐");
    Cookie first = session;
    session = other;
    list().andExpect(jsonPath("$.items").isEmpty());
    submit("MANUAL", "{\"itemId\":" + privateItem + ",\"version\":0}")
        .andExpect(status().isBadRequest());
    submit("SKIP", "").andExpect(status().isNoContent());
    fixtures.withdraw(second, Instant.now());
    assertThat(
            db.queryForObject(
                "select favorite_reviewed from member where id=?", Boolean.class, second))
        .isFalse();
    mvc.perform(get(url + "candidates").cookie(other)).andExpect(status().isNotFound());
    submit("SKIP", "").andExpect(status().isNotFound());
    session = first;
    list()
        .andExpect(jsonPath("$.pending").value(true))
        .andExpect(jsonPath("$.items[0].itemId").value(privateItem));
    db.update("update trip set closed_at=now() where id=?", trip);
    mvc.perform(get(url + "candidates").cookie(session)).andExpect(status().isNotFound());
    submit("SKIP", "").andExpect(status().isNotFound());
  }

  @Test
  void 저장과_제외_여부는_특수_공백을_빼고_판단한다() throws Exception {
    add("내\u00a0소품");
    add("여행용\u00a0베개");
    db.update(
        "insert into favorite_item(user_id,identity_key,name,quantity,weight_estimated) values(?,'n:내소품','내 소품',1,false)",
        user);
    db.update(
        "insert into recommendation_exclusion(user_id,identity_key,name) values(?,'n:여행용베개','여행용 베개')",
        user);
    list().andExpect(jsonPath("$.items").isEmpty());
    mvc.perform(get(url + "candidates?manual=true").cookie(session))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].name").value("여행용\u00a0베개"));
  }

  @Test
  void 오늘과_모의_방은_제외하고_어제_끝난_실제_여행만_건너뛴다() throws Exception {
    end("REAL", today);
    list().andExpect(jsonPath("$.pending").value(false));
    end("DEMO", today.minusDays(1));
    list().andExpect(jsonPath("$.manualAvailable").value(false));
    submit("SKIP", "").andExpect(status().isBadRequest());
    end("REAL", today.minusDays(1));
    list().andExpect(jsonPath("$.pending").value(true)).andExpect(jsonPath("$.items").isEmpty());
    submit("SKIP", "").andExpect(status().isNoContent());
    add("이어폰");
    list().andExpect(jsonPath("$.pending").value(false));
  }

  @Test
  void 일부가_잘못되면_저장과_완료를_취소하고_동시에_재시도해도_한번만_저장한다() throws Exception {
    long id = add("필통");
    String row = "{\"itemId\":" + id + ",\"version\":0}";
    long other = add("힙색");
    submit("SAVE", row + ",{\"itemId\":" + other + ",\"version\":1}")
        .andExpect(status().isBadRequest());
    list().andExpect(jsonPath("$.items.length()").value(2));
    Callable<Integer> save = () -> submit("SAVE", row).andReturn().getResponse().getStatus();
    assertThat(Concurrent.atOnce(List.of(save, save))).containsExactly(204, 204);
    assertThat(
            db.queryForObject(
                "select count(*) from favorite_item where user_id=?", Integer.class, user))
        .isOne();
    list().andExpect(jsonPath("$.pending").value(false));
  }

  @Test
  void 세_여행에서_등록한_짐과_체크한_짐을_먼저_보이고_제외한_짐은_직접_저장한다() throws Exception {
    long originalTrip = trip, originalMember = member;
    var fixtures = new TripFixtures(db);
    for (int i = 0; i < 2; i++) {
      trip = fixtures.trip();
      member = fixtures.member(trip, user, "하람", null);
      db.update("update trip set beta_cohort='REAL' where id=?", trip);
      add("필통");
    }
    trip = originalTrip;
    member = originalMember;
    add("필통");
    long latest = add("필 통");
    long checked = add("힙색");
    db.update("update item set checked=true where id=?", checked);
    add("가방");
    long excluded = add("우산");
    db.update(
        "insert into recommendation_exclusion(user_id,identity_key,name) values(?,'n:우산','우산')",
        user);
    list()
        .andExpect(jsonPath("$.items.length()").value(3))
        .andExpect(jsonPath("$.items[0].itemId").value(latest))
        .andExpect(jsonPath("$.items[0].tripCount").value(3))
        .andExpect(jsonPath("$.items[1].itemId").value(checked))
        .andExpect(jsonPath("$.items[2].name").value("가방"));
    String row = "{\"itemId\":" + excluded + ",\"version\":0}";
    submit("SAVE", row).andExpect(status().isBadRequest());
    submit("MANUAL", row).andExpect(status().isNoContent());
    assertThat(
            db.queryForObject(
                "select count(*) from recommendation_exclusion where user_id=?",
                Integer.class,
                user))
        .isZero();
    list().andExpect(jsonPath("$.pending").value(true));
  }

  @Test
  void 무시는_보이고_보류는_숨기며_출시_전에도_직접_저장한다() throws Exception {
    long id = add("필통");
    String sql =
        "insert into item_recommendation(member_id,user_id,identity_key,item_id,item_version,action) values(?,?,'n:필통',?,0,'DISMISS')";
    db.update(sql, member, user, id);
    list().andExpect(jsonPath("$.items.length()").value(1));
    db.update("update item_recommendation set action='LATER' where member_id=?", member);
    list().andExpect(jsonPath("$.items").isEmpty());
    end(null, LocalDate.of(2019, 12, 31));
    list().andExpect(jsonPath("$.pending").value(false));
    mvc.perform(get(url + "candidates?manual=true").cookie(session))
        .andExpect(jsonPath("$.items[0].itemId").value(id));
    submit("MANUAL", "{\"itemId\":" + id + ",\"version\":0}").andExpect(status().isNoContent());
  }
}

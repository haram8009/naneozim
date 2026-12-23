package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.naneozim.recommendation.application.ScanSessions;
import com.naneozim.support.*;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;

@IntegrationTest
class ScanConfirmTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired ScanSessions scans;
  long trip, user, member, id;
  Cookie cookie;
  UUID analysis;
  String url;
  String create =
      """
 {"clientRowId":"b","action":"CREATE","name":"카메라 가방","quantity":2,"location":null}
 """;

  @BeforeEach
  void setup() throws Exception {
    var f = new TripFixtures(db);
    trip = f.trip();
    long kakao = 4600000000L + trip;
    user = f.user(kakao);
    member = f.member(trip, user, "나", Instant.now());
    cookie = Sessions.login(mvc, kakao);
    analysis = scans.open(user, trip, member);
    url = "/trips/" + TripFixtures.publicId(trip) + "/items/scan-confirm";
    db.update("update member set confirmed_at=now() where id=?", member);
    id =
        db.queryForObject(
            """
 insert into item(trip_id,category,name,owner_member_id,quantity,weight_estimated,visible,checked,version,created_at,updated_at)
 values(?,'PERSONAL','충전기',?,2,false,false,false,3,now(),now()) returning id
 """,
            Long.class,
            trip,
            member);
  }

  void baggage(boolean noFlight) {
    Integer allowance = noFlight ? null : 10000;
    db.update(
        "insert into member_baggage(member_id,no_flight,cabin_allowance_g,checked_allowance_g,updated_at) values(?,?,?,?,now())",
        member,
        noFlight,
        allowance,
        allowance);
  }

  int count(String name) {
    return db.queryForObject(
        "select count(*) from item where trip_id=? and name=?", Integer.class, trip, name);
  }

  String check(long version) {
    return """
 {"clientRowId":"a","action":"CHECK","itemId":%d,"version":%d}
 """
        .formatted(id, version);
  }

  ResultActions apply(UUID key, String rows) throws Exception {
    return mvc.perform(
        post(url)
            .cookie(cookie)
            .with(csrf())
            .contentType("application/json")
            .content(
                """
 {"requestId":"%s","analysisId":"%s","rows":[%s]}
 """
                    .formatted(key, analysis, rows)));
  }

  @Test
  void 권한을_잃으면_이전_응답도_다시_보여주지_않는다() throws Exception {
    UUID key = UUID.randomUUID();
    mvc.perform(post(url).with(csrf())).andExpect(status().isUnauthorized());
    apply(key, check(3)).andExpect(status().isOk());
    db.update("update member set left_at=now(),confirmed_at=null where id=?", member);
    apply(key, check(3)).andExpect(status().isNotFound());
    apply(UUID.randomUUID(), create).andExpect(status().isNotFound());
  }

  @Test
  void 특수_공백만_다른_이름도_중복으로_보류한다() throws Exception {
    String unknown = create.replace("카메라 가방", "내 소품");
    apply(UUID.randomUUID(), unknown).andExpect(jsonPath("$.rows[0].result").value("CREATED"));
    apply(UUID.randomUUID(), unknown.replace("내 소품", "내\u00a0소품"))
        .andExpect(jsonPath("$.rows[0].result").value("HELD"));
  }

  @Test
  void 남의_짐과_중복은_보류하고_잘못된_수량은_거절한다() throws Exception {
    var f = new TripFixtures(db);
    long other = f.member(trip, f.user(4610000000L + trip), "친구", null);
    db.update("update item set owner_member_id=? where id=?", other, id);
    apply(UUID.randomUUID(), check(3) + "," + create.replace("\"quantity\":2", "\"quantity\":0"))
        .andExpect(jsonPath("$.rows[0].result").value("HELD"))
        .andExpect(jsonPath("$.rows[0].itemId").isEmpty())
        .andExpect(jsonPath("$.rows[1].result").value("REJECTED"))
        .andExpect(jsonPath("$.confirmed").value(true));
    apply(UUID.randomUUID(), create).andExpect(jsonPath("$.rows[0].result").value("CREATED"));
    apply(UUID.randomUUID(), create).andExpect(jsonPath("$.rows[0].result").value("HELD"));
    assertThat(db.queryForObject("select checked from item where id=?", Boolean.class, id))
        .isFalse();
  }

  @Test
  void 모든_위치가_금지된_짐은_막고_같은_품목의_별도_행을_합산한다() throws Exception {
    baggage(false);
    String gas = create.replace("카메라 가방", "부탄가스");
    apply(UUID.randomUUID(), gas)
        .andExpect(jsonPath("$.rows[0].result").value("REJECTED"))
        .andExpect(
            jsonPath("$.rows[0].findings").value(org.hamcrest.Matchers.hasItem("PROHIBITED")))
        .andExpect(jsonPath("$.confirmed").value(true));
    String batteries = create.replace("카메라 가방", "보조배터리").replace("null", "\"CABIN\"");
    String extra =
        batteries
            .replace("\"b\"", "\"c\"")
            .replace("\"quantity\":2", "\"quantity\":1,\"allowDuplicate\":true");
    apply(UUID.randomUUID(), batteries + "," + extra)
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[1].result").value("CREATED"))
        .andExpect(
            jsonPath("$.rows[1].findings")
                .value(org.hamcrest.Matchers.hasItem("QUANTITY_EXCEEDED")));
    // 사전 무게로 채운 짐은 출처도 남긴다(S25)
    assertThat(
            db.queryForList(
                "select distinct weight_source from item where trip_id = ? and weight_estimated",
                String.class,
                trip))
        .containsExactly("CATALOG");
  }

  @ParameterizedTest
  @CsvSource({"허용량 없음,,true,true", "항공편 없음,true,true,false", "비행,false,false,true"})
  @DisplayName("PRD 3-B 전면 금지 짐의 저장 여부는 직접 추가와 사진 추가가 같다")
  void 금지_짐은_비행할_때만_두_경로에서_모두_막는다(String situation, Boolean noFlight, boolean saved, boolean warned)
      throws Exception {
    if (noFlight != null) baggage(noFlight);
    apply(UUID.randomUUID(), create.replace("카메라 가방", "부탄가스"))
        .andExpect(jsonPath("$.rows[0].result").value(saved ? "CREATED" : "REJECTED"))
        .andExpect(jsonPath("$.rows[0].findings[?(@ == 'PROHIBITED')]", hasSize(warned ? 1 : 0)));
    assertThat(count("부탄가스")).isEqualTo(saved ? 1 : 0);
    mvc.perform(
            post("/trips/" + TripFixtures.publicId(trip) + "/items")
                .cookie(cookie)
                .with(csrf())
                .contentType("application/json")
                .content(
                    """
 {"category":"PERSONAL","name":"부탄가스","quantity":2}
 """))
        .andExpect(saved ? status().isCreated() : status().isConflict());
    assertThat(count("부탄가스")).isEqualTo(saved ? 2 : 0);
  }

  @Test
  void 체크만_하면_확정과_수량을_유지한다() throws Exception {
    apply(UUID.randomUUID(), check(3))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("CHECKED"))
        .andExpect(jsonPath("$.confirmed").value(true))
        .andExpect(jsonPath("$.confirmationCleared").value(false));
    assertThat(
            db.queryForObject(
                "select checked and quantity=2 and version=3 from item where id=?",
                Boolean.class,
                id))
        .isTrue();
    apply(UUID.randomUUID(), check(3))
        .andExpect(jsonPath("$.rows[0].result").value("ALREADY_CHECKED"));
  }

  @Test
  void 동시_재시도는_한번만_등록하고_버전이_바뀐_행은_보류한다() throws Exception {
    UUID key = UUID.randomUUID();
    Callable<String> send =
        () ->
            apply(key, check(2) + "," + create)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].result").value("HELD"))
                .andExpect(jsonPath("$.rows[1].result").value("CREATED"))
                .andExpect(jsonPath("$.confirmationCleared").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
    var responses = Concurrent.atOnce(List.of(send, send));
    assertThat(responses.getFirst()).isEqualTo(responses.getLast());
    assertThat(
            db.queryForObject(
                "select count(*) from item where trip_id=? and checked and registration_source='PHOTO' and location is null",
                Integer.class,
                trip))
        .isOne();
    apply(key, create).andExpect(status().isBadRequest());
  }
}

package com.naneozim.carriage.application;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.naneozim.support.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;

@IntegrationTest
class DistributionPreviewApiTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  long trip, member;
  Cookie me;
  static final String PATH = "/trips/{tripId}/distribution/preview";

  @BeforeEach
  void setup() throws Exception {
    var f = new TripFixtures(jdbc);
    trip = f.trip();
    long kakao = 1280000000L + trip;
    member = f.member(trip, f.user(kakao), "나", null);
    me = Sessions.login(mvc, kakao);
  }

  ResultActions preview() throws Exception {
    return mvc.perform(post(PATH, publicId(trip)).cookie(me).with(csrf()))
        .andExpect(status().isOk());
  }

  @Test
  void 로그인과_참여를_확인한다() throws Exception {
    mvc.perform(post(PATH, publicId(trip)).with(csrf())).andExpect(status().isUnauthorized());
    mvc.perform(post(PATH, publicId(new TripFixtures(jdbc).trip())).cookie(me).with(csrf()))
        .andExpect(status().isNotFound());
  }

  void prepare() {
    jdbc.update("update member set confirmed_at=now() where id=?", member);
    jdbc.update(
        """
      insert into member_baggage(member_id,no_flight,cabin_allowance_g,checked_allowance_g,bag_weight_g,updated_at)
      values (?,false,7000,0,500,now())
      """,
        member);
    jdbc.update(
        """
      insert into item(trip_id,category,name,quantity,weight_g,weight_estimated,location,
        needs_purchase,checked,version,created_at,updated_at,catalog_item_id)
      select ?,'SHARED',name,1,7000,false,'CABIN',false,false,0,now(),now(),id
      from catalog_item where name='상의'
      """,
        trip);
  }

  @Test
  void 다른_멤버의_비공개_짐과_초과_경고를_보내지_않는다() throws Exception {
    prepare();
    var f = new TripFixtures(jdbc);
    long other = f.member(trip, f.user(1290000000L + trip), "동행", null);
    jdbc.update("update member set confirmed_at=now() where id=?", other);
    jdbc.update(
        """
      insert into member_baggage(member_id,no_flight,cabin_allowance_g,checked_allowance_g,bag_weight_g,updated_at)
      values (?,false,7000,0,500,now())
      """,
        other);
    jdbc.update(
        """
      insert into item(trip_id,category,name,owner_member_id,quantity,weight_g,weight_estimated,location,
        visible,checked,version,created_at,updated_at)
      values (?,'PERSONAL','private-name',?,1,8000,false,'CABIN',false,false,0,now(),now())
      """,
        trip,
        other);
    jdbc.update("update item set weight_g=100 where trip_id=? and category='SHARED'", trip);
    preview()
        .andExpect(jsonPath("$.status").value("OPTIMAL"))
        .andExpect(jsonPath("$.overG.after").value(1500))
        .andExpect(jsonPath("$.myWarnings").isEmpty())
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("private-name"))));
  }

  @Test
  void 최적안만_15분_저장하고_보류로_다시_계산해도_폐기한다() throws Exception {
    prepare();
    preview()
        .andExpect(jsonPath("$.status").value("OPTIMAL"))
        .andExpect(jsonPath("$.previewId").isString())
        .andExpect(jsonPath("$.assignments[0].memberId").value(member))
        .andExpect(jsonPath("$.totals[0].afterG").value(7500))
        .andExpect(jsonPath("$.overG.after").value(500))
        .andExpect(jsonPath("$.myWarnings").isNotEmpty());
    assertThat(
            jdbc.queryForObject(
                """
      select expires_at between now()+interval '14 minutes' and now()+interval '15 minutes'
      from distribution_preview where member_id=? and preview_id is not null
      """,
                Boolean.class,
                member))
        .isTrue();
    jdbc.update("update member set confirmed_at=null where id=?", member);
    preview()
        .andExpect(jsonPath("$.status").value("BLOCKED"))
        .andExpect(jsonPath("$.blockers[0].memberIds[0]").value(member))
        .andExpect(jsonPath("$.previewId").isEmpty());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from distribution_preview where member_id=? and preview_id is not null",
                Integer.class,
                member))
        .isZero();
  }
}

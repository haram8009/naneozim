package com.naneozim.carriage.application;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.*;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;

@IntegrationTest
class DistributionPreviewApiTest {
  @Autowired MockMvc mvc;
  @org.springframework.test.context.bean.override.mockito.MockitoSpyBean DistributionInputs inputs;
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

  String optimal() throws Exception {
    return JsonPath.read(
        preview()
            .andExpect(jsonPath("$.status").value("OPTIMAL"))
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.previewId");
  }

  ResultActions apply(String id, UUID key) throws Exception {
    return mvc.perform(
        post("/trips/{tripId}/distribution/apply", publicId(trip))
            .cookie(me)
            .with(csrf())
            .header("Idempotency-Key", key)
            .contentType("application/json")
            .content("{\"previewId\":\"" + id + "\"}"));
  }

  @Test
  void 적용은_로그인과_멱등키가_필요하다() throws Exception {
    String path = "/trips/{tripId}/distribution/apply";
    String body = "{\"previewId\":\"" + UUID.randomUUID() + "\"}";
    mvc.perform(
            post(path, publicId(trip)).with(csrf()).contentType("application/json").content(body))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post(path, publicId(trip))
                .cookie(me)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 재검증_실패는_영수증을_남기지_않는다() throws Exception {
    prepare();
    String id = optimal();
    UUID key = UUID.randomUUID();
    org.mockito.Mockito.doThrow(new IllegalStateException())
        .doCallRealMethod()
        .when(inputs)
        .read(org.mockito.Mockito.eq(trip), org.mockito.Mockito.anyLong());
    apply(id, key)
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from distribution_receipt where member_id=?",
                Integer.class,
                member))
        .isZero();
    apply(id, key).andExpect(status().isOk());
  }

  @Test
  void 계산한_위치를_한번만_적용하고_재전송은_영수증을_먼저_본다() throws Exception {
    prepare();
    jdbc.update(
        "update member_baggage set cabin_allowance_g=10000,checked_allowance_g=15000 where member_id=?",
        member);
    jdbc.update("update item set location='CHECKED' where trip_id=?", trip);
    String id = optimal();
    UUID key = UUID.randomUUID();
    apply(id, key)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.previewId").value(id))
        .andExpect(jsonPath("$.appliedItemIds.length()").value(1));
    jdbc.update("delete from distribution_preview where member_id=?", member);
    apply(id, key)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.appliedItemIds.length()").value(1));
    apply(id, UUID.randomUUID()).andExpect(status().isConflict());
    apply(UUID.randomUUID().toString(), key).andExpect(status().isConflict());
    assertThat(
            jdbc.queryForObject(
                """
      select assignee_member_id=? and location='CABIN' and not checked and version=1
      from item where trip_id=? and category='SHARED'
      """,
                Boolean.class,
                member,
                trip))
        .isTrue();
  }

  @Test
  void 같은_방의_다른_멤버에게도_미리보기를_숨긴다() throws Exception {
    prepare();
    var f = new TripFixtures(jdbc);
    long kakao = 1310000000L + trip;
    confirm(f.member(trip, f.user(kakao), "동행", null));
    String id = optimal();
    me = Sessions.login(mvc, kakao);
    apply(id, UUID.randomUUID())
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void 항공편이_없으면_미정_두_건만_위치_없이_배정한다() throws Exception {
    prepare();
    jdbc.update("update item set assignee_member_id=?,checked=true where trip_id=?", member, trip);
    prepareShared();
    prepareShared();
    jdbc.update(
        """
       update member_baggage set no_flight=true,cabin_allowance_g=null,checked_allowance_g=null
       where member_id=?
       """,
        member);
    apply(optimal(), UUID.randomUUID())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.appliedItemIds.length()").value(2));
    assertThat(
            jdbc.queryForObject(
                """
      select count(*) filter (where checked and location='CABIN' and version=0)=1
        and count(*) filter (where not checked and location is null and version=1)=2
      from item where trip_id=? and assignee_member_id=?
      """,
                Boolean.class,
                trip,
                member))
        .isTrue();
  }

  @Test
  void 변경과_만료와_없는_안을_구분한다() throws Exception {
    prepare();
    String id = optimal();
    UUID key = UUID.randomUUID();
    jdbc.update("update item set version=version+1 where trip_id=?", trip);
    apply(id, key)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DISTRIBUTION_CONFLICT"));
    jdbc.update("update distribution_preview set expires_at=now() where member_id=?", member);
    apply(id, key)
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("DISTRIBUTION_EXPIRED"));
    apply(UUID.randomUUID().toString(), key).andExpect(status().isNotFound());
    apply("invalid", key).andExpect(status().isBadRequest());
  }

  @Test
  void 로그인과_참여를_확인한다() throws Exception {
    mvc.perform(post(PATH, publicId(trip)).with(csrf())).andExpect(status().isUnauthorized());
    mvc.perform(post(PATH, publicId(new TripFixtures(jdbc).trip())).cookie(me).with(csrf()))
        .andExpect(status().isNotFound());
  }

  @Test
  void 여섯번째_계산은_세션을_바꿔도_거절한다() throws Exception {
    for (int i = 0; i < 5; i++) preview();
    Cookie other = Sessions.login(mvc, 1280000000L + trip);
    mvc.perform(post(PATH, publicId(trip)).cookie(other).with(csrf()))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
  }

  @Test
  void 서버_오류는_계산_시간초과와_구분한다() throws Exception {
    org.mockito.Mockito.doThrow(new IllegalStateException())
        .when(inputs)
        .read(org.mockito.Mockito.eq(trip), org.mockito.Mockito.anyLong());
    mvc.perform(post(PATH, publicId(trip)).cookie(me).with(csrf()))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
  }

  void confirm(long member) {
    jdbc.update("update member set confirmed_at=now() where id=?", member);
    jdbc.update(
        """
      insert into member_baggage(member_id,no_flight,cabin_allowance_g,checked_allowance_g,bag_weight_g,updated_at)
      values (?,false,7000,0,500,now())
      """,
        member);
  }

  void prepare() {
    confirm(member);
    prepareShared();
  }

  void prepareShared() {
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
    confirm(other);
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
        .andExpect(content().string(not(containsString("private-name"))));
  }

  @Test
  void 최적안만_15분_저장하고_보류로_다시_계산해도_폐기한다() throws Exception {
    prepare();
    preview()
        .andExpect(jsonPath("$.status").value("OPTIMAL"))
        .andExpect(jsonPath("$.previewId").isString())
        .andExpect(jsonPath("$.assignments[0].memberId").value(member))
        .andExpect(jsonPath("$.totals[0].afterG").value(7500))
        .andExpect(jsonPath("$.totals[0].bagBefore.cabinTotalG").value(500))
        .andExpect(jsonPath("$.totals[0].bagBefore.cabinOverG").value(0))
        .andExpect(jsonPath("$.totals[0].bagAfter.cabinTotalG").value(7500))
        .andExpect(jsonPath("$.totals[0].bagAfter.cabinOverG").value(500))
        .andExpect(jsonPath("$.totals[0].bagAfter.checkedTotalG").value(0))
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

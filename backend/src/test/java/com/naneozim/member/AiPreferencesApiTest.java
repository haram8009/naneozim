package com.naneozim.member;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.naneozim.support.*;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;

@IntegrationTest
class AiPreferencesApiTest {
  static final String PATH = "/me/ai-preferences";
  static final AtomicLong IDS = new AtomicLong(2436000000L);
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;
  long id = IDS.incrementAndGet();
  Cookie me;

  @BeforeEach
  void login() throws Exception {
    me = Sessions.login(mvc, id);
    fake.reset();
  }

  @AfterEach
  void turnOn() {
    fake.reset();
  }

  ResultActions save(String channel, String value, int version) throws Exception {
    return mvc.perform(
        patch(PATH)
            .cookie(me)
            .with(csrf())
            .contentType("application/json")
            .content(
                """
 {"channel":"%s","enabled":%s,"noticeVersion":%d}
 """
                    .formatted(channel, value, version)));
  }

  @Test
  void 최초에는_둘_다_미선택이고_계정마다_다르다() throws Exception {
    mvc.perform(get(PATH).cookie(me))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.noticeVersion.text").value(2))
        .andExpect(jsonPath("$.noticeVersion.photo").value(1))
        .andExpect(jsonPath("$.photoAcknowledged").value(nullValue()))
        .andExpect(jsonPath("$.textEnabled").value(nullValue()));
    save("TEXT", "false", 2)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.textEnabled").value(false));
    mvc.perform(get(PATH).cookie(Sessions.login(mvc, IDS.incrementAndGet())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.textEnabled").value(nullValue()));
  }

  @Test
  void 동시에_바꿔도_각각_남고_안내가_바뀐_항목만_다시_묻는다() throws Exception {
    List<ResultActions> updates =
        Concurrent.atOnce(
            List.of(
                () -> save("TEXT", "true", 2).andExpect(status().isOk()),
                () -> save("PHOTO", "false", 1).andExpect(status().isOk())));
    org.assertj.core.api.Assertions.assertThat(updates)
        .anySatisfy(
            result ->
                result
                    .andExpect(jsonPath("$.textEnabled").value(true))
                    .andExpect(jsonPath("$.photoAcknowledged").value(false)));
    mvc.perform(get(PATH).cookie(me))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.textEnabled").value(true))
        .andExpect(jsonPath("$.photoAcknowledged").value(false));
    jdbc.update(
        "update ai_preference set notice_version=1 where channel='TEXT' and user_id=(select id from app_user where kakao_user_id=?)",
        id);
    mvc.perform(get(PATH).cookie(me))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.textEnabled").value(nullValue()))
        .andExpect(jsonPath("$.photoAcknowledged").value(false));
  }

  // 자동 분석 안내로 바뀌기 전(버전 1)의 허용은 누를 때만 보낸다고 알고 고른 것이다(#440)
  @Test
  void 자동_분석_전의_허용은_미선택으로_돌아가고_새_안내로_다시_고른다() throws Exception {
    save("TEXT", "true", 1).andExpect(status().isBadRequest());
    jdbc.update(
        "insert into ai_preference(user_id, channel, enabled, notice_version) select id, 'TEXT', true, 1 from app_user where kakao_user_id=?",
        id);
    mvc.perform(get(PATH).cookie(me)).andExpect(jsonPath("$.textEnabled").value(nullValue()));
    save("TEXT", "true", 2)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.textEnabled").value(true));
  }

  @Test
  void 이전_안내와_잘못된_선택은_저장하지_않는다() throws Exception {
    save("PHOTO", "true", 1).andExpect(status().isOk());
    save("PHOTO", "false", 0).andExpect(status().isBadRequest());
    save("PHOTO", "null", 1).andExpect(status().isBadRequest());
    save("PHOTO", "1", 1).andExpect(status().isBadRequest());
    save("OTHER", "true", 1).andExpect(status().isBadRequest());
    mvc.perform(get(PATH).cookie(me))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.photoAcknowledged").value(true));
  }

  @Test
  void 켜_둔_항목을_알린다() throws Exception {
    mvc.perform(get(PATH).cookie(me))
        .andExpect(jsonPath("$.available.text").value(true))
        .andExpect(jsonPath("$.available.photo").value(true));
  }

  @Test
  void AI가_꺼져_있으면_허용은_저장하지_않고_거절은_저장한다() throws Exception {
    save("TEXT", "true", 2).andExpect(status().isOk());
    fake.setEnabled(false);
    mvc.perform(get(PATH).cookie(me))
        .andExpect(jsonPath("$.available.text").value(false))
        .andExpect(jsonPath("$.available.photo").value(false));
    for (String channel : List.of("TEXT", "PHOTO"))
      save(channel, "true", channel.equals("TEXT") ? 2 : 1)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    save("TEXT", "false", 2)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.textEnabled").value(false))
        .andExpect(jsonPath("$.photoAcknowledged").value(nullValue()));
  }

  @Test
  void 로그인과_쓰기_보호가_필요하다() throws Exception {
    mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    mvc.perform(patch(PATH).cookie(me).contentType("application/json").content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void 탈퇴하면_설정이_지워지고_남은_세션으로_다시_쓸_수_없다() throws Exception {
    save("TEXT", "true", 2).andExpect(status().isOk());
    Long user =
        jdbc.queryForObject("select id from app_user where kakao_user_id=?", Long.class, id);
    jdbc.update("delete from app_user where id=?", user);
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "select count(*) from ai_preference where user_id=?", Long.class, user))
        .isZero();
    mvc.perform(get(PATH).cookie(me)).andExpect(status().isUnauthorized());
    save("TEXT", "true", 2).andExpect(status().isUnauthorized());
  }

  @Test
  void 같은_항목을_철회하고_다른_항목을_유지한다() throws Exception {
    save("TEXT", "true", 2).andExpect(status().isOk());
    save("PHOTO", "true", 1).andExpect(status().isOk());
    save("TEXT", "false", 2)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.textEnabled").value(false))
        .andExpect(jsonPath("$.photoAcknowledged").value(true));
    save("TEXT", "true", 3)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 철회하면_변경_시각도_갱신한다() throws Exception {
    save("TEXT", "true", 2).andExpect(status().isOk());
    String sql =
        "select changed_at from ai_preference where user_id=(select id from app_user where kakao_user_id=?)";
    var before = jdbc.queryForObject(sql, java.sql.Timestamp.class, id);
    save("TEXT", "false", 2).andExpect(status().isOk());
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(sql, java.sql.Timestamp.class, id))
        .isAfter(before);
  }
}

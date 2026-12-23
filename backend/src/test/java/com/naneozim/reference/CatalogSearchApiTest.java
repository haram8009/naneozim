package com.naneozim.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import jakarta.servlet.http.Cookie;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 품목 사전 검색(S24, api.md 품목 사전 검색). 로그인한 사람은 어느 여행에도 참여하지 않았다
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class CatalogSearchApiTest {

  private static final AtomicLong KAKAO = new AtomicLong(2_439_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient model;

  Cookie me;

  @BeforeEach
  void login() throws Exception {
    me = Sessions.login(mvc, KAKAO.incrementAndGet());
  }

  @Test
  void 여행이_없어도_품목_번호와_표준명과_한_개_무게를_준다() throws Exception {
    Long id = jdbc.queryForObject("select id from catalog_item where name = '보조배터리'", Long.class);

    search("보조배터리")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].catalogItemId").value(id))
        .andExpect(jsonPath("$.items[0].name").value("보조배터리"))
        .andExpect(jsonPath("$.items[0].unitWeightG").value(200))
        .andExpect(jsonPath("$.items[0].matchedAlias").value(nullValue()));
  }

  @Test
  void 띄어쓰기와_대소문자가_달라도_찾는다() throws Exception {
    search(" 보조 배터리 ").andExpect(jsonPath("$.items[*].name", contains("보조배터리")));
    search("USIM").andExpect(jsonPath("$.items[*].name", contains("유심")));
  }

  @Test
  void 정확히_같은_품목_앞부분이_같은_품목_들어_있는_품목_순서다() throws Exception {
    // 별칭 '렌즈'가 정확히 같은 콘택트렌즈가 이름이 '렌즈'로 시작하는 렌즈 세척액보다 앞이다
    search("렌즈").andExpect(jsonPath("$.items[*].name", contains("콘택트렌즈", "렌즈 세척액")));
    // 별칭 '충전기'가 앞부분이 같은 휴대폰 충전기가 가나다순으로 앞인 노트북 충전기보다 앞이다
    search("충전").andExpect(jsonPath("$.items[*].name", contains("휴대폰 충전기", "노트북 충전기")));
  }

  @Test
  void 같은_단계는_표준명_가나다순이고_10개까지만_준다() throws Exception {
    // 맞는 품목은 22개다. 앞의 셋은 앞부분이 같고 나머지는 들어 있다
    search("이")
        .andExpect(
            jsonPath(
                "$.items[*].name",
                contains("귀마개", "이어폰", "전자책", "겉옷", "공구", "라이터", "면도기", "모기 기피제", "방수팩", "손톱깎이")));
  }

  @Test
  void 별칭이_표준명보다_앞선_단계로_맞으면_그_별칭을_준다() throws Exception {
    search("손난로")
        .andExpect(jsonPath("$.items[*].name", contains("핫팩")))
        .andExpect(jsonPath("$.items[0].matchedAlias").value("손난로"));
  }

  @Test
  void 표준명이_별칭과_같은_단계로_맞으면_별칭은_없다() throws Exception {
    // '궐련형전자담배'·'액상전자담배'도 들어 있지만 표준명 '전자담배'와 같은 단계다
    search("담배")
        .andExpect(jsonPath("$.items[*].name", contains("전자담배")))
        .andExpect(jsonPath("$.items[0].matchedAlias").value(nullValue()));
  }

  @Test
  void 표준명이_별칭보다_앞선_단계로_맞으면_별칭은_없다() throws Exception {
    // 표준명에 띄어쓰기가 있어도 표준명으로 맞은 것이다
    search("멀티 어댑터")
        .andExpect(jsonPath("$.items[*].name", contains("멀티 어댑터")))
        .andExpect(jsonPath("$.items[0].matchedAlias").value(nullValue()));
    // '궐련형전자담배'는 들어 있는 단계, 표준명은 정확히 같은 단계다
    search("전자담배")
        .andExpect(jsonPath("$.items[*].name", contains("전자담배")))
        .andExpect(jsonPath("$.items[0].matchedAlias").value(nullValue()));
  }

  @Test
  void 같은_단계의_별칭이_여럿이면_가나다순_첫_번째를_준다() throws Exception {
    // '충전기'와 '충전케이블'이 모두 앞부분이 같다
    search("충전")
        .andExpect(jsonPath("$.items[0].name").value("휴대폰 충전기"))
        .andExpect(jsonPath("$.items[0].matchedAlias").value("충전기"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"할머니가 주신 부적", "%", "_", "\\"})
  void 맞는_품목이_없으면_200과_빈_목록이다(String q) throws Exception {
    search(q).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   ", "\u00a0", "보조\u0000배터리", "가나다라마바사아자차카타파하가나다라마바사"})
  void 검색어가_비었거나_20자를_넘거나_NUL이_있으면_400이다(String q) throws Exception {
    search(q)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 앞뒤_공백을_지운_20자까지_받고_검색어를_보내지_않으면_400이다() throws Exception {
    search(" 가나다라마바사아자차카타파하가나다라마바 ").andExpect(status().isOk());
    mvc.perform(get("/catalog/items").cookie(me))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 이모지도_짐_이름처럼_한_글자로_센다() throws Exception {
    search("🧳".repeat(20)).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));
    search("🧳".repeat(21)).andExpect(status().isBadRequest());
  }

  @Test
  void 로그인하지_않으면_401이다() throws Exception {
    mvc.perform(get("/catalog/items").param("q", "선크림"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void 모델을_부르지_않고_검색어를_로그에_남기지_않는다(CapturedOutput output) throws Exception {
    model.reset();

    search("표식검색어").andExpect(status().isOk());
    search("표식검색어가나다라마바사아자차카타파하가나다").andExpect(status().isBadRequest());

    assertThat(model.calls()).isEmpty();
    assertThat(output.getAll()).doesNotContain("표식검색어");
  }

  private ResultActions search(String q) throws Exception {
    return mvc.perform(get("/catalog/items").cookie(me).param("q", q));
  }
}

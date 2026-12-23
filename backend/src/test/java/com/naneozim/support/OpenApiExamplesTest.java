package com.naneozim.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 명세에 적은 응답 예시가 그 스키마와 맞는지, 반입 판정 예시가 사유 규칙(api.md 위치별 사유)대로인지 본다. 프론트 목이 이 예시를 옮겨 쓴다
class OpenApiExamplesTest {

  private static final String PREVIEW = "/trips/{tripId}/me/carriage-preview";

  @Test
  void 응답_예시는_모두_스키마와_맞는다() {
    assertThat(OpenApiContract.exampleProblems()).isEmpty();
  }

  @Test
  @DisplayName("위치 금지와 수량 초과가 겹치면 두 사유를 모두 적고, 사유마다 자기 출처와 기준일이 있다")
  void 겹친_사유를_모두_적는다() {
    String json = OpenApiContract.example("GET", PREVIEW, 200, "quantityExceeded");

    assertThat(JsonPath.<List<String>>read(json, "$.carriage.CHECKED.reasons[*].code"))
        .containsExactly("INVALID_LOCATION", "QUANTITY_EXCEEDED");
    assertThat(JsonPath.<List<String>>read(json, "$.carriage.CHECKED.reasons[*].sourceUrl"))
        .hasSize(2)
        .doesNotContainNull();
    assertThat(JsonPath.<List<String>>read(json, "$.carriage.CHECKED.reasons[*].effectiveDate"))
        .hasSize(2)
        .doesNotContainNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"quantityExceeded", "conditionRequired", "unmatched"})
  void 수량_합계와_한도는_수량_초과_사유에만_있다(String name) {
    List<Map<String, Object>> reasons =
        JsonPath.read(
            OpenApiContract.example("GET", PREVIEW, 200, name), "$.carriage.*.reasons[*]");

    assertThat(reasons)
        .isNotEmpty()
        .allSatisfy(
            reason -> {
              boolean exceeded = "QUANTITY_EXCEEDED".equals(reason.get("code"));
              assertThat(reason.get("totalQuantity") != null).isEqualTo(exceeded);
              assertThat(reason.get("maxQuantity") != null).isEqualTo(exceeded);
            });
  }

  @ParameterizedTest
  @ValueSource(strings = {"quantityExceeded", "conditionRequired", "unmatched"})
  void 판정의_근거는_첫_번째_사유의_근거다(String name) {
    Map<String, Map<String, Object>> carriage =
        JsonPath.read(OpenApiContract.example("GET", PREVIEW, 200, name), "$.carriage");

    assertThat(carriage.values())
        .allSatisfy(
            verdict -> {
              List<Map<String, Object>> reasons =
                  (List<Map<String, Object>>) verdict.get("reasons");
              if (!reasons.isEmpty()) {
                assertThat(reasons.getFirst())
                    .containsEntry("note", verdict.get("note"))
                    .containsEntry("sourceUrl", verdict.get("sourceUrl"))
                    .containsEntry("effectiveDate", verdict.get("effectiveDate"));
              }
            });
  }

  @Test
  @DisplayName("사유는 아직 서버가 주지 않으므로 없는 응답도 맞고, 필수로 두지 않는다")
  void 사유는_필수가_아니다() {
    assertThat(OpenApiContract.spec().getComponents().getSchemas().get("CarriageVerdict"))
        .satisfies(
            verdict -> {
              assertThat(verdict.getProperties()).containsKey("reasons");
              assertThat(verdict.getRequired()).doesNotContain("reasons");
            });
  }
}

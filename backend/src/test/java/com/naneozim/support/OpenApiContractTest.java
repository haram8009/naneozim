package com.naneozim.support;

import static com.naneozim.support.OpenApiContract.matchesSpec;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 계약 검사가 명세와 다른 응답을 실제로 잡는지: 일부러 틀리게 답하는 컨트롤러로 확인한다
class OpenApiContractTest {

  private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new FakeApi()).build();

  @Test
  void 명세대로_응답하면_통과한다() {
    passes(get("/me").param("as", "spec"));
    passes(get("/me").param("as", "null"));
  }

  @Test
  void 필드_이름이_다르면_실패한다() {
    fails(get("/me").param("as", "renamed"), "schema.required");
  }

  @Test
  void 명세에_없는_필드를_더하면_실패한다() {
    fails(get("/me").param("as", "extra"), "schema.additionalProperties");
  }

  @Test
  void 필드_타입이_다르면_실패한다() {
    fails(get("/me").param("as", "string"), "schema.type");
  }

  @Test
  void operation에_없는_성공_상태_코드는_실패한다() {
    fails(get("/me").param("as", "created"), "status.unknown");
  }

  @Test
  void 오류_본문이_ErrorResponse가_아니면_실패한다() {
    fails(get("/me").param("as", "bad-error"), "schema.required");
  }

  @Test
  void 명세에_없는_코드를_쓰면_실패한다() {
    fails(get("/me").param("as", "unknown-code"), "schema.enum");
  }

  @Test
  void 공통_오류는_operation에_적지_않아도_ErrorResponse면_통과한다() {
    passes(get("/me").param("as", "common-404"));
  }

  @Test
  void 명세에_없는_주소가_성공하면_실패한다() {
    fails(get("/not-in-spec"), "명세에 없는 주소");
  }

  @Test
  void 명세에_없는_주소의_404는_ErrorResponse면_통과한다() {
    passes(post("/not-in-spec"));
  }

  @Test
  void 테스트_전용_주소는_보지_않는다() {
    passes(get("/test-anything"));
  }

  @Test
  void 헬스_체크는_GET의_200_503만_명세_밖으로_둔다() {
    passes(get("/actuator/health").param("as", "up"));
    passes(get("/actuator/health").param("as", "down"));
  }

  @Test
  void 헬스_체크_주소라도_그_밖의_응답은_ErrorResponse여야_한다() {
    fails(post("/actuator/health"), "ErrorResponse");
    fails(get("/actuator/health").param("as", "teapot"), "명세에 없는 주소");
  }

  private void passes(RequestBuilder request) {
    assertThatCode(() -> mvc.perform(request).andExpect(matchesSpec())).doesNotThrowAnyException();
  }

  private void fails(RequestBuilder request, String reason) {
    assertThatThrownBy(() -> mvc.perform(request).andExpect(matchesSpec()))
        .isInstanceOf(AssertionError.class)
        .hasMessageStartingWith("openapi.yaml과 다른 응답")
        // 본문은 메시지 끝에 붙으므로 이유는 본문 앞에서 찾는다
        .satisfies(e -> assertThat(e.getMessage().split("본문:")[0]).contains(reason));
  }

  @RestController
  static class FakeApi {

    @GetMapping("/me")
    ResponseEntity<Object> me(@RequestParam String as) {
      return switch (as) {
        case "spec" -> ResponseEntity.ok(Map.of("lastTripId", 1));
        case "null" -> ResponseEntity.ok(java.util.Collections.singletonMap("lastTripId", null));
        case "renamed" -> ResponseEntity.ok(Map.of("lastTrip", 1));
        case "extra" -> ResponseEntity.ok(Map.of("lastTripId", 1, "nickname", "하람"));
        case "string" -> ResponseEntity.ok(Map.of("lastTripId", "one"));
        case "created" -> ResponseEntity.status(HttpStatus.CREATED).body(Map.of("lastTripId", 1));
        case "bad-error" -> ResponseEntity.status(401).body(Map.of("error", "no"));
        case "unknown-code" ->
            ResponseEntity.status(401).body(Map.of("code", "NO_SUCH_CODE", "message", "m"));
        case "common-404" ->
            ResponseEntity.status(404).body(Map.of("code", "NOT_FOUND", "message", "없어요."));
        default -> throw new IllegalArgumentException(as);
      };
    }

    @GetMapping("/not-in-spec")
    Map<String, Object> notInSpec() {
      return Map.of("ok", true);
    }

    @PostMapping("/not-in-spec")
    ResponseEntity<Object> notInSpecError() {
      return ResponseEntity.status(404).body(Map.of("code", "NOT_FOUND", "message", "없어요."));
    }

    @GetMapping("/actuator/health")
    ResponseEntity<Object> health(@RequestParam String as) {
      return switch (as) {
        case "up" -> ResponseEntity.ok(Map.of("status", "UP"));
        case "down" -> ResponseEntity.status(503).body(Map.of("status", "DOWN"));
        default -> ResponseEntity.status(418).body(Map.of("status", "?"));
      };
    }

    @PostMapping("/actuator/health")
    ResponseEntity<Object> healthPost() {
      return ResponseEntity.status(403).body(Map.of("error", "no"));
    }

    @GetMapping("/test-anything")
    Map<String, Object> testOnly() {
      return Map.of("anything", true);
    }
  }
}

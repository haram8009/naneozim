package com.naneozim.support;

import static com.naneozim.support.OpenApiContract.matchesSpec;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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

  @Test
  void 짐_충돌의_latest가_Item이면_통과한다() {
    passes(patch("/trips/1/items/2").param("as", "item"));
    passes(post("/trips/1/items/2/check").param("as", "item"));
    passes(post("/trips/1/expenses").param("as", "item"));
  }

  @Test
  void 짐_충돌의_latest가_Item이_아니면_실패한다() {
    fails(patch("/trips/1/items/2").param("as", "version-only"), "schema.required");
  }

  @Test
  void 짐_충돌이라도_latest_없는_코드는_통과한다() {
    passes(patch("/trips/1/items/2").param("as", "no-latest"));
  }

  @Test
  void 지출_충돌의_latest가_Expense가_아니면_실패한다() {
    fails(patch("/trips/1/expenses/3").param("as", "item"), "schema");
  }

  @Test
  void latest가_없는_409에_latest를_더하면_실패한다() {
    fails(post("/invites/abc/join").param("as", "item"), "schema.additionalProperties");
  }

  @Test
  void 확정_막힘은_latest에_막는_것_목록이_있어야_한다() {
    passes(post("/trips/1/me/confirmation").param("as", "issues"));
    fails(post("/trips/1/me/confirmation").param("as", "no-latest"), "schema.required");
  }

  @Test
  void nullable_allOf_필드가_null이면_통과한다() {
    // location: 위험 품목의 위치 미선택, purchaseExpense: 구매 지출이 없는 공용 짐, catalogItem: 품목이 없는 짐
    passes(patch("/trips/1/items/2").param("as", "null-location-expense"));
    // 409의 latest 안(allOf로 합친 응답 안)에서도 같다
    passes(post("/trips/1/items/2/check").param("as", "item-with-nulls"));
  }

  @Test
  void nullable이_아닌_필드가_null이면_실패한다() {
    fails(patch("/trips/1/items/2").param("as", "null-name"), "schema.type");
  }

  @Test
  void nullable_allOf_필드라도_값이_있으면_그_스키마를_따라야_한다() {
    fails(patch("/trips/1/items/2").param("as", "bad-location"), "schema.enum");
    fails(patch("/trips/1/items/2").param("as", "bad-expense"), "schema.required");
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
        case "spec" -> ResponseEntity.ok(Map.of("lastTripId", "Xk3_pQ9aLm2Z"));
        case "null" -> ResponseEntity.ok(java.util.Collections.singletonMap("lastTripId", null));
        case "renamed" -> ResponseEntity.ok(Map.of("lastTrip", "Xk3_pQ9aLm2Z"));
        case "extra" -> ResponseEntity.ok(Map.of("lastTripId", "Xk3_pQ9aLm2Z", "nickname", "하람"));
        case "string" -> ResponseEntity.ok(Map.of("lastTripId", 1));
        case "created" ->
            ResponseEntity.status(HttpStatus.CREATED).body(Map.of("lastTripId", "Xk3_pQ9aLm2Z"));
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

    // 409 본문: 짐 충돌(Item), 지출 충돌(Expense), 확정 막힘(ConfirmIssue[]), latest 없는 409
    // 200 본문: SavedItemResponse의 null 필드
    @PatchMapping("/trips/1/items/2")
    ResponseEntity<Object> updateItem(@RequestParam String as) {
      Map<String, Object> item = item();
      switch (as) {
        case "null-location-expense" -> {
          item.put("location", null);
          item.put("purchaseExpense", null);
          item.put("catalogItem", null);
        }
        case "null-name" -> item.put("name", null);
        case "bad-location" -> item.put("location", "POCKET");
        case "bad-expense" -> item.put("purchaseExpense", Map.of("expenseId", 5));
        default -> {
          return conflict(as);
        }
      }
      item.put("findings", null);
      return ResponseEntity.ok(item);
    }

    @PostMapping("/trips/1/items/2/check")
    ResponseEntity<Object> checkItem(@RequestParam String as) {
      return conflict(as);
    }

    @PostMapping("/trips/1/expenses")
    ResponseEntity<Object> createExpense(@RequestParam String as) {
      return conflict(as);
    }

    @PatchMapping("/trips/1/expenses/3")
    ResponseEntity<Object> updateExpense(@RequestParam String as) {
      return conflict(as);
    }

    @PostMapping("/invites/abc/join")
    ResponseEntity<Object> join(@RequestParam String as) {
      return conflict(as);
    }

    @PostMapping("/trips/1/me/confirmation")
    ResponseEntity<Object> confirm(@RequestParam String as) {
      return conflict(as);
    }

    private static ResponseEntity<Object> conflict(String as) {
      Map<String, Object> body = new HashMap<>();
      body.put("code", "ITEM_VERSION_CONFLICT");
      body.put("message", "다른 멤버가 먼저 바꿨어요.");
      switch (as) {
        case "item" -> body.put("latest", item());
        case "item-with-nulls" -> {
          Map<String, Object> item = item();
          item.put("location", null);
          item.put("purchaseExpense", null);
          body.put("latest", item);
        }
        case "version-only" -> body.put("latest", Map.of("version", 3));
        case "issues" -> {
          body.put("code", "CONFIRMATION_BLOCKED");
          body.put("latest", List.of(Map.of("type", "OVERWEIGHT", "itemId", 2)));
        }
        case "no-latest" -> body.put("code", "PURCHASE_EXPENSE_EXISTS");
        default -> throw new IllegalArgumentException(as);
      }
      return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    private static Map<String, Object> item() {
      Map<String, Object> item = new HashMap<>();
      item.put("id", 2);
      item.put("category", "SHARED");
      item.put("name", "멀티탭");
      item.put("quantity", 1);
      item.put("weightG", null);
      item.put("weightEstimated", false);
      item.put("location", "CHECKED");
      item.put("checked", false);
      item.put("version", 3);
      item.put("visible", null);
      item.put("needsPurchase", false);
      item.put("assigneeMemberId", 7);
      item.put("catalogItem", Map.of("catalogItemId", 3, "name", "멀티탭"));
      item.put("conditions", Map.of());
      item.put(
          "purchaseExpense",
          Map.of(
              "expenseId",
              5,
              "payerName",
              "민지",
              "payerLeft",
              false,
              "payerWithdrawn",
              false,
              "amountWon",
              12000,
              "canDelete",
              true));
      return item;
    }

    @GetMapping("/test-anything")
    Map<String, Object> testOnly() {
      return Map.of("anything", true);
    }
  }
}

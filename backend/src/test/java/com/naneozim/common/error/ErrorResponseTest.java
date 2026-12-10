package com.naneozim.common.error;

import static com.naneozim.support.OpenApiContract.matchesSpec;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;

// 모든 4xx·5xx는 { code, message } 모양이다(api.md 오류 코드). 로그인과 CSRF는 SecurityTest가 보고, 여기서는 통과시킨다
@IntegrationTest
@Import(ErrorResponseTest.TestApi.class)
class ErrorResponseTest {

  @Autowired WebApplicationContext context;
  MockMvc mvc;

  @BeforeEach
  void signIn() {
    mvc =
        MockMvcBuilders.webAppContextSetup(context)
            .apply(springSecurity())
            .defaultRequest(get("/").with(user("tester")).with(csrf()))
            .alwaysExpect(matchesSpec())
            .build();
  }

  @Test
  void ApiException은_그_code의_상태와_message로_응답한다() throws Exception {
    mvc.perform(get("/test-errors/trip-not-found"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("여행방을 찾을 수 없어요."))
        .andExpect(jsonPath("$.latest").doesNotExist());
  }

  @Test
  void 경우마다_다른_message를_줄_수_있다() throws Exception {
    mvc.perform(get("/test-errors/forbidden"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("가져가는 사람만 체크할 수 있어요."));
  }

  @Test
  void 충돌이면_latest에_최신_값을_담는다() throws Exception {
    mvc.perform(get("/test-errors/conflict"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ITEM_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.latest.version").value(3));
  }

  @Test
  void 충돌의_message를_경우에_맞게_바꿀_수_있다() throws Exception {
    mvc.perform(get("/test-errors/conflict-message"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SHARED_ITEM_ASSIGNEE_CONFLICT"))
        .andExpect(jsonPath("$.message").value("담당자가 민지(으)로 먼저 정해졌어요."))
        .andExpect(jsonPath("$.latest.version").value(3));
  }

  @Test
  void latest에_목록을_담을_수_있다() throws Exception {
    mvc.perform(get("/test-errors/conflict-list"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONFIRMATION_BLOCKED"))
        .andExpect(jsonPath("$.latest[0].version").value(1))
        .andExpect(jsonPath("$.latest[1].version").value(2));
  }

  @Test
  void 검증에_실패하면_400_INVALID_INPUT이다() throws Exception {
    mvc.perform(
            post("/test-errors/validated")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value("입력한 내용을 다시 확인해 주세요."));
  }

  @Test
  void 읽을_수_없는_JSON이면_400_INVALID_INPUT이다() throws Exception {
    mvc.perform(post("/test-errors/validated").contentType(MediaType.APPLICATION_JSON).content("{"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 필수_헤더가_없으면_400_INVALID_INPUT이다() throws Exception {
    mvc.perform(get("/test-errors/header"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 필수_쿼리가_없으면_400_INVALID_INPUT이다() throws Exception {
    mvc.perform(get("/test-errors/query"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void JSON이_아닌_본문이면_400_INVALID_INPUT이다() throws Exception {
    mvc.perform(post("/test-errors/validated").contentType(MediaType.TEXT_PLAIN).content("x"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 스프링의_401_403은_UNAUTHENTICATED_FORBIDDEN이다() throws Exception {
    mvc.perform(get("/test-errors/status-401"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    mvc.perform(get("/test-errors/status-403"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void 없는_주소면_404_NOT_FOUND이다() throws Exception {
    mvc.perform(get("/no-such-path"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("요청 주소를 다시 확인해 주세요."));
  }

  @Test
  void 허용하지_않는_메서드면_405_NOT_FOUND이다() throws Exception {
    mvc.perform(post("/test-errors/trip-not-found"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void 예상하지_못한_예외는_500_INTERNAL_ERROR이고_내용을_드러내지_않는다() throws Exception {
    mvc.perform(get("/test-errors/unexpected"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(jsonPath("$.message").value("잠시 후 다시 시도해 주세요."));
  }

  record NameRequest(@NotBlank String name) {}

  record Latest(int version) {}

  @TestConfiguration
  @RestController
  static class TestApi {
    @GetMapping("/test-errors/trip-not-found")
    void tripNotFound() {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }

    @GetMapping("/test-errors/forbidden")
    void forbidden() {
      throw ApiException.withMessage(ErrorCode.FORBIDDEN, "가져가는 사람만 체크할 수 있어요.");
    }

    @GetMapping("/test-errors/conflict")
    void conflict() {
      throw ApiException.conflict(ErrorCode.ITEM_VERSION_CONFLICT, new Latest(3));
    }

    @GetMapping("/test-errors/conflict-message")
    void conflictMessage() {
      throw ApiException.conflict(
          ErrorCode.SHARED_ITEM_ASSIGNEE_CONFLICT, "담당자가 민지(으)로 먼저 정해졌어요.", new Latest(3));
    }

    @GetMapping("/test-errors/conflict-list")
    void conflictList() {
      throw ApiException.conflict(
          ErrorCode.CONFIRMATION_BLOCKED, java.util.List.of(new Latest(1), new Latest(2)));
    }

    @PostMapping("/test-errors/validated")
    void validated(@Valid @RequestBody NameRequest request) {}

    @GetMapping("/test-errors/header")
    void header(@RequestHeader("Idempotency-Key") String key) {}

    @GetMapping("/test-errors/query")
    void query(@RequestParam("name") String name) {}

    @GetMapping("/test-errors/status-401")
    void status401() {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    @GetMapping("/test-errors/status-403")
    void status403() {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping("/test-errors/unexpected")
    void unexpected() {
      throw new IllegalStateException("secret internals");
    }
  }
}

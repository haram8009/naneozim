package com.naneozim.support;

import static com.naneozim.support.Sessions.lastCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

// 앞선 테스트의 csrf()가 다음 테스트로 새지 않는다(#429). 순서가 곧 검사라 차례를 고정한다
@IntegrationTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CsrfRepositoryResetTest {

  @Autowired MockMvc mvc;

  @Test
  @Order(1)
  void 앞선_테스트가_csrf를_쓴다() throws Exception {
    mvc.perform(post("/auth/logout").with(csrf()));
  }

  @Test
  @Order(2)
  void 다음_테스트는_실제_XSRF_TOKEN_쿠키를_받는다() throws Exception {
    assertThat(lastCookie(mvc.perform(get("/me")).andReturn().getResponse(), "XSRF-TOKEN"))
        .isNotNull();
  }
}

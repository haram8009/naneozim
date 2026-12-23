package com.naneozim.support;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.test.web.support.WebTestUtils;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.support.AbstractTestExecutionListener;
import org.springframework.web.context.WebApplicationContext;

/**
 * 테스트마다 CsrfFilter의 토큰 저장소를 실제 것으로 되돌린다(#429). Spring Security Test의 {@code csrf()}는 저장소를 테스트용으로
 * 바꾸고 되돌리지 않아, 같은 컨텍스트를 쓰는 다음 테스트가 XSRF-TOKEN 쿠키를 받지 못한다.
 */
class CsrfRepositoryReset extends AbstractTestExecutionListener {

  @Override
  public void beforeTestMethod(TestContext testContext) {
    WebApplicationContext context = (WebApplicationContext) testContext.getApplicationContext();
    WebTestUtils.setCsrfTokenRepository(
        new MockHttpServletRequest(context.getServletContext()),
        context.getBean(CsrfTokenRepository.class));
  }
}

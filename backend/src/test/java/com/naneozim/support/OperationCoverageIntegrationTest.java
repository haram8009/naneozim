package com.naneozim.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

// 지금 openapi.yaml과 컨트롤러가 맞는지(#156). 명세만 먼저 바꾼 operation은 x-not-implemented: true로 표시한다
@IntegrationTest
class OperationCoverageIntegrationTest {

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

  @Test
  void 지금_명세와_컨트롤러가_맞는다() {
    assertThat(OperationCoverage.problems(mappings.getHandlerMethods().keySet())).isEmpty();
  }
}

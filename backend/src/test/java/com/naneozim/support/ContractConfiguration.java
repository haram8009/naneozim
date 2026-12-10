package com.naneozim.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;

/** {@link IntegrationTest}의 MockMvc가 모든 응답을 openapi.yaml과 대조한다({@link OpenApiContract}). */
@TestConfiguration(proxyBeanMethods = false)
public class ContractConfiguration {

  @Bean
  MockMvcBuilderCustomizer openApiContract() {
    return builder -> builder.alwaysExpect(OpenApiContract.matchesSpec());
  }
}

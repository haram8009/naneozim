package com.naneozim.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

// 실제 GMS 대신 FakeResponsesClient를 쓴다. 테스트가 네트워크를 부르지 않게 한다
@TestConfiguration(proxyBeanMethods = false)
public class FakeResponsesConfiguration {

  @Bean
  @Primary
  FakeResponsesClient fakeResponsesClient() {
    return new FakeResponsesClient();
  }
}

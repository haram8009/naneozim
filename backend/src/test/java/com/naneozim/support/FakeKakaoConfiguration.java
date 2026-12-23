package com.naneozim.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

// 실제 카카오 대신 FakeKakaoClient를 쓴다
@TestConfiguration(proxyBeanMethods = false)
public class FakeKakaoConfiguration {

  @Bean
  @Primary
  FakeKakaoClient fakeKakaoClient() {
    return new FakeKakaoClient();
  }
}

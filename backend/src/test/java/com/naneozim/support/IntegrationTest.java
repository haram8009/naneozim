package com.naneozim.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestExecutionListeners;

// API 통합 테스트: 전체 컨텍스트 + Testcontainers PostgreSQL + MockMvc(모든 응답을 openapi.yaml과 대조) + 가짜 카카오·GMS
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
// 어드민 키는 늘 비운다: 개발자 환경 변수에 있어도 실제 카카오 연결을 끊지 않는다
@SpringBootTest(
    properties = {
      "kakao.admin-key=",
      "naneozim.feedback.discord-enabled=false",
      "openai.model=fake",
      "openai.api-key=",
      "ai.direct-only=false",
      "ai.priced-model=fake",
      "ai.krw-per-usd=1000",
      "ai.input-usd=1",
      "ai.output-usd=2",
      "ai.max-input-tokens=10000",
      "ai.text-enabled=true",
      "ai.photo-enabled=true",
      "packing.rules.refresh-cron=-",
      "ai.destination-enabled=true"
    })
@AutoConfigureMockMvc
@Import({
  TestcontainersConfiguration.class,
  FakeKakaoConfiguration.class,
  FakeResponsesConfiguration.class,
  ContractConfiguration.class
})
@TestExecutionListeners(
    listeners = CsrfRepositoryReset.class,
    mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS)
public @interface IntegrationTest {}

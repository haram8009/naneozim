package com.naneozim;

import com.naneozim.support.FakeKakaoConfiguration;
import com.naneozim.support.FakeResponsesConfiguration;
import com.naneozim.support.PackingScenarios;
import com.naneozim.support.TestcontainersConfiguration;
import org.springframework.boot.SpringApplication;

/**
 * 로컬 확인용 실행(./gradlew bootTestRun). Testcontainers PostgreSQL과 가짜 카카오로 띄워, 카카오 앱 없이 로그인한 세션을 만든다
 * (backend/README.md 로그인한 세션 만들기).
 */
public class TestNaneozimApplication {

  public static void main(String[] args) {
    if (java.util.Arrays.asList(args).contains("--packing-scenarios")) {
      SpringApplication.from(NaneozimApplication::main)
          .with(
              TestcontainersConfiguration.class,
              FakeKakaoConfiguration.class,
              FakeResponsesConfiguration.class,
              PackingScenarios.class)
          .run(
              "--server.address=127.0.0.1",
              "--server.port=18159",
              "--management.server.port=0",
              "--app.public-origin=http://127.0.0.1:15159",
              "--packing.favorites.launch=2020-01-01",
              "--openai.model=fake",
              "--openai.api-key=",
              "--kakao.admin-key=",
              "--ai.direct-only=false",
              "--ai.priced-model=fake",
              "--ai.krw-per-usd=1000",
              "--ai.input-usd=1",
              "--ai.output-usd=2",
              "--ai.max-input-tokens=10000",
              "--ai.text-enabled=true",
              "--ai.photo-enabled=true");
      return;
    }
    SpringApplication.from(NaneozimApplication::main)
        .with(TestcontainersConfiguration.class, FakeKakaoConfiguration.class)
        .run(args);
  }
}

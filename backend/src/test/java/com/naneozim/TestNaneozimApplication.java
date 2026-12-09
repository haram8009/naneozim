package com.naneozim;

import com.naneozim.support.FakeKakaoConfiguration;
import com.naneozim.support.TestcontainersConfiguration;
import org.springframework.boot.SpringApplication;

/**
 * 로컬 확인용 실행(./gradlew bootTestRun). Testcontainers PostgreSQL과 가짜 카카오로 띄워, 카카오 앱 없이 로그인한 세션을 만든다
 * (backend/README.md 로그인한 세션 만들기).
 */
public class TestNaneozimApplication {

  public static void main(String[] args) {
    SpringApplication.from(NaneozimApplication::main)
        .with(TestcontainersConfiguration.class, FakeKakaoConfiguration.class)
        .run(args);
  }
}

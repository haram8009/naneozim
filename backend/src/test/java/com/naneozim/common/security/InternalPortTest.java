package com.naneozim.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.catalina.connector.Connector;
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;

// 지표용 내부 포트(log 12/21): 8081을 컨테이너 안(루프백)에서만 받는다
class InternalPortTest {

  @Test
  void 내부_포트는_8081이고_루프백에만_열린다() {
    TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();

    new InternalPort().customize(factory);

    assertThat(factory.getAdditionalConnectors()).hasSize(1);
    Connector connector = factory.getAdditionalConnectors().getFirst();
    assertThat(connector.getPort()).isEqualTo(8081);
    assertThat(String.valueOf(connector.getProperty("address"))).isEqualTo("/127.0.0.1");
  }
}

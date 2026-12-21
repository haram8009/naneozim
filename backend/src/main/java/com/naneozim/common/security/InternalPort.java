package com.naneozim.common.security;

import org.apache.catalina.connector.Connector;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.stereotype.Component;

/**
 * 서버 안에서만 쓰는 두 번째 포트(log 12/21 이름 매칭 지표). Docker는 이 포트를 밖에 열지 않고 Nginx도 8080만 넘기므로, 여기로 온 요청은 같은
 * 컨테이너나 Docker 네트워크 안에서 온 것이다. 지표(/actuator/metrics)는 이 포트로만 연다({@link SecurityConfig}).
 *
 * <p>보는 법: {@code docker compose exec backend curl -s localhost:8081/api/actuator/metrics/<이름>}
 */
@Component
public class InternalPort implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

  public static final int PORT = 8081;

  @Override
  public void customize(TomcatServletWebServerFactory factory) {
    Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
    connector.setPort(PORT);
    // 루프백에만 묶는다. Docker 네트워크의 다른 컨테이너(nginx, tunnel 등)도 들어오지 못한다
    connector.setProperty("address", "127.0.0.1");
    factory.addAdditionalConnectors(connector);
  }
}

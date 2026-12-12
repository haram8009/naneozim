package com.naneozim.support;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

/**
 * 명세의 operation과 컨트롤러가 등록한 주소·메서드를 대조한다(#156). 계약 검사({@link OpenApiContract})는 테스트가 부른 응답만 보므로,
 * 명세에는 있는데 구현이 없는 operation은 여기서 잡는다.
 *
 * <p>명세를 먼저 고치고 구현이 뒤따르는 것이 정한 순서라(컨벤션 5장), 아직 구현하지 않은 operation은 {@code x-not-implemented: true}로
 * 표시한다. 이 검사는 그 표시가 사실과 맞는지 본다. 경로 변수 이름은 보지 않는다. 테스트 전용 주소({@code /test-})와 스프링 기본 오류 주소({@code
 * /error})는 빼고, 헬스 체크는 Actuator가 따로 등록해 여기 들어오지 않는다.
 */
final class OperationCoverage {

  static final String NOT_IMPLEMENTED = "x-not-implemented";

  private static final String TEST_ONLY_PREFIX = "/test-";
  private static final String SPRING_ERROR_PATH = "/error";

  private OperationCoverage() {}

  /** 저장소의 {@code openapi.yaml}과 대조한다. */
  static List<String> problems(Collection<RequestMappingInfo> mappings) {
    return problems(OpenApiContract.spec(), mappings);
  }

  static List<String> problems(OpenAPI api, Collection<RequestMappingInfo> mappings) {
    Map<String, String> specified = new TreeMap<>();
    Set<String> marked = new TreeSet<>();
    for (Map.Entry<String, PathItem> path : api.getPaths().entrySet()) {
      for (Map.Entry<PathItem.HttpMethod, Operation> op :
          path.getValue().readOperationsMap().entrySet()) {
        String key = key(op.getKey().name(), path.getKey());
        specified.put(key, op.getKey().name() + " " + path.getKey());
        Map<String, Object> extensions = op.getValue().getExtensions();
        if (extensions != null && Boolean.TRUE.equals(extensions.get(NOT_IMPLEMENTED))) {
          marked.add(key);
        }
      }
    }

    List<String> problems = new ArrayList<>();
    Map<String, String> implemented = new TreeMap<>();
    for (RequestMappingInfo mapping : mappings) {
      Set<RequestMethod> methods = mapping.getMethodsCondition().getMethods();
      for (String path : mapping.getPatternValues()) {
        if (path.startsWith(TEST_ONLY_PREFIX) || path.equals(SPRING_ERROR_PATH)) {
          continue;
        }
        // 메서드가 없으면 모든 메서드를 받아 명세의 operation과 하나로 맞출 수 없다
        if (methods.isEmpty()) {
          problems.add(path + ": 매핑에 HTTP 메서드가 없다. 메서드를 지정한다(@GetMapping 등)");
        }
        for (RequestMethod method : methods) {
          implemented.put(key(method.name(), path), method.name() + " " + path);
        }
      }
    }

    for (Map.Entry<String, String> entry : specified.entrySet()) {
      String op = entry.getValue();
      boolean done = implemented.containsKey(entry.getKey());
      boolean pending = marked.contains(entry.getKey());
      if (!done && !pending) {
        problems.add(op + ": 명세에 있는데 구현이 없다. 구현하거나 " + NOT_IMPLEMENTED + ": true를 붙인다");
      }
      if (done && pending) {
        problems.add(op + ": 구현했는데 " + NOT_IMPLEMENTED + " 표시가 남아 있다. 표시를 뗀다");
      }
    }
    for (Map.Entry<String, String> entry : implemented.entrySet()) {
      if (!specified.containsKey(entry.getKey())) {
        problems.add(entry.getValue() + ": 구현했는데 명세에 없다. 명세부터 고친다");
      }
    }
    return problems;
  }

  /** {@code GET /trips/{}}: 경로 변수 이름을 지워 명세와 코드의 이름이 달라도 같은 operation으로 본다. */
  private static String key(String method, String path) {
    return method + " " + path.replaceAll("\\{[^}]+}", "{}");
  }
}

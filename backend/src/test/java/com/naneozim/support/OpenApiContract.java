package com.naneozim.support;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.report.MessageResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import com.atlassian.oai.validator.schema.SchemaValidator;
import com.naneozim.common.security.InternalPort;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;

/**
 * 계약 테스트: MockMvc 응답이 {@code openapi.yaml}과 맞는지 본다(log 12/10 API 명세 방식). {@link IntegrationTest}의
 * MockMvc가 모든 응답에 건다.
 *
 * <ul>
 *   <li>명세에 있는 주소: 상태 코드가 그 operation에 있어야 하고, 본문이 그 스키마와 맞아야 한다(명세에 없는 필드도 틀림).
 *   <li>모든 operation에 공통인 오류(CSRF 403, 없는 주소·메서드 404·405, 500)는 operation마다 적지 않으므로(log 12/09) 본문이
 *       {@code ErrorResponse}인지만 본다.
 *   <li>명세에 없는 주소: 오류(401·403·404·405)만 되고 본문은 {@code ErrorResponse}다. 성공하면 틀림.
 *   <li>{@code /test-}로 시작하는 주소는 테스트에서만 쓰는 컨트롤러라 보지 않는다. 운영 주소 {@code GET /actuator/health}의
 *       200·503과 내부 포트의 {@code GET /actuator/metrics} 200도 명세 밖이라 보지 않는다.
 * </ul>
 *
 * <p>요청은 보지 않는다. 일부러 잘못된 요청(400, CSRF 없음)을 보내는 테스트가 있고, 지키려는 것은 서버의 응답이기 때문이다.
 */
public final class OpenApiContract implements ResultMatcher {

  private static final String SPEC = "openapi.yaml";

  /** 테스트에서만 쓰는 컨트롤러의 주소. operation 대조({@link OperationCoverage})도 같은 규칙으로 뺀다. */
  static final String TEST_ONLY_PREFIX = "/test-";

  /**
   * 명세에 없는 운영 주소(프론트가 부르지 않는다): 배포 뒤 확인용 헬스 체크. GET의 200(UP)·503(DOWN)만 Actuator 본문 그대로 두고, 그 밖의
   * 응답은 명세에 없는 주소처럼 본다.
   */
  private static final String HEALTH_PATH = "/actuator/health";

  private static final Set<Integer> HEALTH_STATUSES = Set.of(200, 503);

  /** 서버 안의 내부 포트로만 여는 지표(log 12/21). GET 200만 Actuator 본문 그대로 둔다. */
  private static final String METRICS_PATH = "/actuator/metrics";

  private static final Set<Integer> COMMON_ERRORS = Set.of(403, 404, 405, 500);
  private static final Set<Integer> UNKNOWN_PATH_ERRORS = Set.of(401, 403, 404, 405);

  private static final OpenAPI API = parse();
  private static final OpenApiInteractionValidator VALIDATOR =
      OpenApiInteractionValidator.createFor(API).withBasePathOverride("/").build();
  private static final SchemaValidator SCHEMAS = new SchemaValidator(API, new MessageResolver());
  private static final Schema<?> ERROR_RESPONSE =
      API.getComponents().getSchemas().get("ErrorResponse");

  private static final OpenApiContract INSTANCE = new OpenApiContract();

  private OpenApiContract() {}

  public static OpenApiContract matchesSpec() {
    return INSTANCE;
  }

  /** 읽어 둔 명세. operation 목록 대조({@link OperationCoverage})도 같은 것을 쓴다. */
  static OpenAPI spec() {
    return API;
  }

  /** 명세에 적은 응답 예시 하나(JSON). 실제 응답이 예시와 같은지 볼 때 쓴다. */
  public static String example(String method, String path, int status, String name) {
    Example example =
        API
            .getPaths()
            .get(path)
            .readOperationsMap()
            .get(PathItem.HttpMethod.valueOf(method))
            .getResponses()
            .get(String.valueOf(status))
            .getContent()
            .values()
            .stream()
            .map(MediaType::getExamples)
            .filter(Objects::nonNull)
            .map(examples -> examples.get(name))
            .filter(Objects::nonNull)
            .findFirst()
            .orElseThrow(
                () ->
                    new AssertionError(
                        "명세에 예시가 없다: %s %s %d %s".formatted(method, path, status, name)));
    return Json.pretty(example.getValue());
  }

  /** 스키마와 맞지 않는 응답 예시. */
  static List<String> exampleProblems() {
    List<String> problems = new ArrayList<>();
    API.getPaths()
        .forEach(
            (path, item) ->
                item.readOperationsMap()
                    .forEach(
                        (method, op) ->
                            op.getResponses()
                                .forEach(
                                    (status, response) ->
                                        exampleProblems(response)
                                            .forEach(
                                                p ->
                                                    problems.add(
                                                        "%s %s %s %s"
                                                            .formatted(
                                                                method, path, status, p))))));
    return problems;
  }

  private static List<String> exampleProblems(ApiResponse response) {
    List<String> problems = new ArrayList<>();
    if (response.getContent() == null) {
      return problems;
    }
    for (MediaType media : response.getContent().values()) {
      if (media.getExamples() == null) {
        continue;
      }
      media
          .getExamples()
          .forEach(
              (name, example) -> {
                List<ValidationReport.Message> errors =
                    errors(
                        SCHEMAS.validate(
                            Json.pretty(example.getValue()), media.getSchema(), "response.body"));
                if (!errors.isEmpty()) {
                  problems.add(name + ": " + describe(errors));
                }
              });
    }
    return problems;
  }

  @Override
  public void match(MvcResult result) {
    MockHttpServletRequest request = result.getRequest();
    MockHttpServletResponse response = result.getResponse();
    String path = request.getRequestURI().substring(request.getContextPath().length());
    int status = response.getStatus();
    if (path.startsWith(TEST_ONLY_PREFIX)) {
      return;
    }
    if (path.equals(HEALTH_PATH)
        && request.getMethod().equals("GET")
        && HEALTH_STATUSES.contains(status)) {
      return;
    }
    if ((path.equals(METRICS_PATH) || path.startsWith(METRICS_PATH + "/"))
        && request.getLocalPort() == InternalPort.PORT
        && request.getMethod().equals("GET")
        && status == 200) {
      return;
    }
    String body = body(response);
    Request.Method method = Request.Method.valueOf(request.getMethod());

    ValidationReport report =
        VALIDATOR.validateResponse(path, method, simple(status, body, response));
    List<ValidationReport.Message> errors = errors(report);
    if (errors.isEmpty()) {
      return;
    }
    if (only(errors, "validation.request.path.missing")) {
      if (!UNKNOWN_PATH_ERRORS.contains(status)) {
        fail(method, path, status, "명세에 없는 주소가 " + status + "으로 응답했다", body);
      }
      expectErrorResponse(method, path, status, body);
      return;
    }
    if ((only(errors, "validation.response.status.unknown")
            || only(errors, "validation.request.operation.notAllowed"))
        && COMMON_ERRORS.contains(status)) {
      expectErrorResponse(method, path, status, body);
      return;
    }
    fail(method, path, status, describe(errors), body);
  }

  private static void expectErrorResponse(
      Request.Method method, String path, int status, String body) {
    List<ValidationReport.Message> errors =
        errors(SCHEMAS.validate(body, ERROR_RESPONSE, "response.body"));
    if (!errors.isEmpty()) {
      fail(method, path, status, "본문이 ErrorResponse가 아니다: " + describe(errors), body);
    }
  }

  private static SimpleResponse simple(int status, String body, MockHttpServletResponse response) {
    SimpleResponse.Builder builder = new SimpleResponse.Builder(status);
    if (!body.isEmpty()) {
      builder.withBody(body);
    }
    for (String name : response.getHeaderNames()) {
      builder.withHeader(name, response.getHeaders(name));
    }
    if (response.getContentType() != null) {
      builder.withContentType(response.getContentType());
    }
    return builder.build();
  }

  private static String body(MockHttpServletResponse response) {
    return new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
  }

  private static List<ValidationReport.Message> errors(ValidationReport report) {
    return report.getMessages().stream()
        .filter(m -> m.getLevel() == ValidationReport.Level.ERROR)
        .toList();
  }

  private static boolean only(List<ValidationReport.Message> errors, String key) {
    return errors.stream().allMatch(m -> m.getKey().equals(key));
  }

  private static String describe(List<ValidationReport.Message> errors) {
    return errors.stream()
        .map(m -> "[" + m.getKey() + "] " + m.getMessage())
        .collect(Collectors.joining("\n  "));
  }

  private static void fail(
      Request.Method method, String path, int status, String reason, String body) {
    throw new AssertionError(
        "openapi.yaml과 다른 응답: %s %s → %d\n  %s\n  본문: %s"
            .formatted(method, path, status, reason, body));
  }

  /**
   * 명세를 읽어 {@code $ref}와 {@code allOf}를 모두 풀어 합친다(409 본문처럼 {@code allOf}로 이은 스키마를 한 덩어리로 봐야 추가 속성을
   * 막을 수 있다). 합칠 때 {@code nullable: true} + {@code allOf: [$ref]}로 적은 필드의 {@code nullable}이
   * 사라지므로(#65), 합치기 전 명세에서 그런 필드를 찾아 되살린다.
   */
  private static OpenAPI parse() {
    OpenAPI api = read(true);
    OpenAPI raw = read(false);
    for (Map.Entry<String, Schema> component : raw.getComponents().getSchemas().entrySet()) {
      Map<String, Schema> properties = component.getValue().getProperties();
      if (properties == null) {
        continue;
      }
      for (Map.Entry<String, Schema> property : properties.entrySet()) {
        Schema<?> field = property.getValue();
        if (Boolean.TRUE.equals(field.getNullable()) && field.getAllOf() != null) {
          property(api, component.getKey(), property.getKey()).setNullable(true);
        }
      }
    }
    return api;
  }

  private static Schema<?> property(OpenAPI api, String schema, String field) {
    Schema<?> merged = api.getComponents().getSchemas().get(schema);
    if (merged == null
        || merged.getProperties() == null
        || !merged.getProperties().containsKey(field)) {
      throw new IllegalStateException(schema + "." + field + "를 합친 명세에서 찾을 수 없다");
    }
    return merged.getProperties().get(field);
  }

  private static OpenAPI read(boolean mergeAllOf) {
    ParseOptions options = new ParseOptions();
    options.setResolve(true);
    options.setResolveFully(mergeAllOf);
    OpenAPI api = new OpenAPIV3Parser().read(SPEC, null, options);
    if (api == null) {
      throw new IllegalStateException(SPEC + "를 읽을 수 없다");
    }
    return api;
  }
}

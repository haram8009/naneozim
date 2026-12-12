package com.naneozim.support;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

// 명세의 operation과 컨트롤러 주소를 대조하는지: 작은 명세와 가짜 주소 목록으로 확인한다
class OperationCoverageTest {

  private static final String SPEC =
      """
      openapi: 3.0.3
      info: { title: t, version: '1' }
      paths:
        /trips/{tripId}:
          get:
            responses: { '200': { description: ok } }
        /trips/{tripId}/items:
          post:
            x-not-implemented: true
            responses: { '201': { description: ok } }
      """;

  @Test
  void 명세와_구현이_같으면_통과한다() {
    assertThat(problems(get("/trips/{tripId}"))).isEmpty();
  }

  @Test
  void 경로_변수_이름이_달라도_같은_operation이다() {
    assertThat(problems(get("/trips/{id}"))).isEmpty();
  }

  @Test
  void 표시_없이_구현이_없으면_실패한다() {
    assertThat(problems())
        .singleElement()
        .asString()
        .contains("GET /trips/{tripId}", "x-not-implemented");
  }

  @Test
  void 표시가_있는데_구현했으면_실패한다() {
    assertThat(problems(get("/trips/{tripId}"), post("/trips/{tripId}/items")))
        .singleElement()
        .asString()
        .contains("POST /trips/{tripId}/items", "표시를 뗀다");
  }

  @Test
  void 명세에_없는_주소를_구현하면_실패한다() {
    assertThat(problems(get("/trips/{tripId}"), get("/not-in-spec")))
        .singleElement()
        .asString()
        .contains("GET /not-in-spec", "명세부터");
  }

  @Test
  void 메서드를_지정하지_않은_매핑은_메서드를_지정하라고_알린다() {
    assertThat(
            problems(get("/trips/{tripId}"), RequestMappingInfo.paths("/trips/{tripId}").build()))
        .singleElement()
        .asString()
        .contains("/trips/{tripId}", "메서드를 지정한다");
  }

  @Test
  void 테스트_전용_주소와_스프링_오류_주소는_보지_않는다() {
    assertThat(problems(get("/trips/{tripId}"), get("/test-anything"), get("/error"))).isEmpty();
  }

  private static List<String> problems(RequestMappingInfo... mappings) {
    return OperationCoverage.problems(
        new OpenAPIV3Parser().readContents(SPEC).getOpenAPI(), List.of(mappings));
  }

  private static RequestMappingInfo get(String path) {
    return RequestMappingInfo.paths(path)
        .methods(org.springframework.web.bind.annotation.RequestMethod.GET)
        .build();
  }

  private static RequestMappingInfo post(String path) {
    return RequestMappingInfo.paths(path)
        .methods(org.springframework.web.bind.annotation.RequestMethod.POST)
        .build();
  }
}

package com.naneozim.recommendation.infra;

import java.util.Map;

/**
 * Responses API 한 번에 보낼 내용. 모델·store·reasoning은 클라이언트가 정한다.
 *
 * @param schemaName text.format.name
 * @param schema strict json_schema로 보낼 JSON 스키마
 * @param temperature null이면 보내지 않아 모델 기본값을 쓴다. reasoning을 끈 호출만 받는다
 */
public record ResponsesRequest(
    String instructions,
    String input,
    String schemaName,
    Map<String, Object> schema,
    int maxOutputTokens,
    Double temperature) {

  public ResponsesRequest(
      String instructions,
      String input,
      String schemaName,
      Map<String, Object> schema,
      int maxOutputTokens) {
    this(instructions, input, schemaName, schema, maxOutputTokens, null);
  }
}

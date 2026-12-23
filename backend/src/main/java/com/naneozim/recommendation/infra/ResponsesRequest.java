package com.naneozim.recommendation.infra;

import java.util.Map;

/**
 * Responses API 한 번에 보낼 내용. 모델과 store는 클라이언트가 정한다.
 *
 * @param schemaName text.format.name
 * @param schema strict json_schema로 보낼 JSON 스키마
 * @param reasoningEffort reasoning.effort. 정하지 않으면 none으로 끈다. 켜면 생각한 토큰도 maxOutputTokens에 든다
 */
public record ResponsesRequest(
    String instructions,
    String input,
    String schemaName,
    Map<String, Object> schema,
    int maxOutputTokens,
    String reasoningEffort) {

  public ResponsesRequest(
      String instructions,
      String input,
      String schemaName,
      Map<String, Object> schema,
      int maxOutputTokens) {
    this(instructions, input, schemaName, schema, maxOutputTokens, "none");
  }
}

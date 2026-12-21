package com.naneozim.recommendation.infra;

import java.util.Map;

/**
 * Responses API 한 번에 보낼 내용. 모델·store·reasoning은 클라이언트가 정한다.
 *
 * @param schemaName text.format.name
 * @param schema strict json_schema로 보낼 JSON 스키마
 */
public record ResponsesRequest(
    String instructions,
    String input,
    String schemaName,
    Map<String, Object> schema,
    int maxOutputTokens) {}

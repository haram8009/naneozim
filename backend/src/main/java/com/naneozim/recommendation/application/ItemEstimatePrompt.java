package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ResponsesRequest;
import com.naneozim.reference.application.CatalogEntry;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 자동 분석(S24)의 지시문과 strict 스키마. 이름 여러 개를 한 번에 보내 후보와 1개당 무게를 받는다. 후보를 고르는 기준은 평가를 통과한 {@link
 * CatalogPrompt}의 문장을 그대로 쓴다. 반입 여부는 묻지 않는다.
 */
final class ItemEstimatePrompt {

  static final String SCHEMA_NAME = "item_estimates";

  /** 이름이 하나 늘 때 더 두는 출력 토큰(생각한 토큰 포함). 이름 하나의 측정 최대가 583이었다({@link CatalogPrompt}). */
  private static final int EXTRA_OUTPUT_TOKENS = 600;

  static final String INSTRUCTIONS =
      """
      '이름' 아래에 '번호) 이름'이 한 줄에 하나씩 있다. 이름마다 아래 기준을 따로 적용하고, rows에 이름마다 하나씩 그 번호를 no로 넣어 답한다.
      """
          + CatalogPrompt.INSTRUCTIONS
          + """
      cautionItemId는 ids와 별개다. 물건 자체가 보조배터리·전자담배·라이터·부탄가스·샴푸·선크림·손소독제·공구·가위·칼 중 하나에 해당하면 목록에서 그 품목의 번호 하나를 고른다. 후보가 없어도 판단한다. 단독으로 챙기는 배터리는 보조배터리로 본다. 케이스·충전기 같은 부속품, 배터리 내장 기기, 품목을 구분하기 어려운 경우에는 null이다. 반입 규정이나 허용 여부는 답하지 않는다.
      unitWeightG에는 그 이름의 물건 1개를 여행 가방에 넣을 때의 일반적인 무게를 그램 정수로 넣는다. ids가 비어도 물건이면 무게를 넣는다. 물건이 아니거나 무게를 짐작할 수 없으면 null이다.
      """;

  private static final Map<String, Object> SCHEMA =
      object(
          Map.of(
              "rows",
              Map.of(
                  "type",
                  "array",
                  "items",
                  object(
                      Map.of(
                          "no",
                          Map.of("type", "integer"),
                          "ids",
                          Map.of(
                              "type",
                              "array",
                              "maxItems",
                              CatalogPrompt.MAX_CANDIDATES,
                              "items",
                              Map.of("type", "integer")),
                          "cautionItemId",
                          Map.of("type", List.of("integer", "null")),
                          "unitWeightG",
                          Map.of("type", List.of("integer", "null")))))));

  private ItemEstimatePrompt() {}

  /** 보내는 것은 민감정보를 지운 이름과 `번호. 표준명` 목록뿐이다. 이름의 번호는 1부터 넘긴 순서대로다. */
  static ResponsesRequest request(List<String> names, List<CatalogEntry> entries) {
    String numbered =
        IntStream.range(0, names.size())
            .mapToObj(i -> (i + 1) + ") " + names.get(i))
            .collect(Collectors.joining("\n"));
    return new ResponsesRequest(
        INSTRUCTIONS,
        "이름\n" + numbered + "\n\n목록\n" + CatalogPrompt.list(entries),
        SCHEMA_NAME,
        SCHEMA,
        CatalogPrompt.MAX_OUTPUT_TOKENS + EXTRA_OUTPUT_TOKENS * (names.size() - 1),
        CatalogPrompt.REASONING_EFFORT);
  }

  private static Map<String, Object> object(Map<String, Object> properties) {
    return Map.of(
        "type",
        "object",
        "properties",
        properties,
        "required",
        properties.keySet().stream().sorted().toList(),
        "additionalProperties",
        false);
  }
}

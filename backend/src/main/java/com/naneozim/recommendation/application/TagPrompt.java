package com.naneozim.recommendation.application;

import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 여행지 태그를 고르는 지시문과 strict 스키마(ai-packing.md 7장 태그·AI 호출). 미리 만들기 스크립트(T07)도 같은 것을 쓴다. 태그 목록이나 기준을
 * 바꾸면 {@link #TAG_VERSION}을 올린다. 그러면 예전 캐시 행은 더 읽지 않는다.
 */
final class TagPrompt {

  /** destination_profile.tag_version. */
  static final int TAG_VERSION = 1;

  static final String SCHEMA_NAME = "destination_tags";

  /** 답은 known과 tags 두 필드뿐이라 짧다. reasoning은 끄고 부른다(OpenAiResponsesClient). */
  static final int MAX_OUTPUT_TOKENS = 200;

  static final String INSTRUCTIONS =
      """
      한국에서 출발하는 여행자의 짐 추천을 위해, 여행지와 출발 월을 보고 아래 태그 중 그 여행지의 그 달에 '보통' 해당하는 것만 고른다.

      규칙
      - 그 여행지의 그 달에 보통 그렇다고 할 수 있을 때만 고른다. 확실하지 않으면 넣지 않는다.
      - 활동 태그는 그 여행지에서 그 활동이 대표적이거나 흔하다는 뜻이다.
      - 목적지가 장소가 아니거나, 오타이거나, 어느 곳인지 애매하거나, 모르는 곳이면 known=false, tags=[]로 답한다.
      - 국내·국제 값으로 같은 이름의 장소를 가린다. 국내면 대한민국 안의 장소, 국제면 대한민국 밖의 장소다(예: 국내 광주는 대한민국 광주, 국제 광주는 중국 광저우).

      태그 | 기준
      HOT | 보통 낮 최고 28℃ 이상
      COLD | 보통 아침 최저 5℃ 이하
      RAINY | 우기·장마·몬순이라 비 오는 날이 잦다
      TEMP_GAP | 하루 기온 차가 보통 10℃ 이상
      STRONG_SUN | 햇볕이 강한 계절이나 해변
      DRY | 공기가 매우 건조하다(사막, 겨울 고위도)
      MOSQUITO | 모기·벌레가 흔한 계절이나 지역
      DUST | 그 달에 미세먼지·황사가 잦다
      TAP_WATER | 수돗물을 그대로 마시기 어렵다
      LONG_FLIGHT | 한국에서 비행 7시간 이상
      DRESS_CODE | 사원·성당 방문 때 노출 제한이 흔하다
      WATER | 해변·물놀이가 대표적
      HIKING | 등산·트레킹이 대표적
      WALKING | 걸어서 돌아보는 여행이 대표적
      SHOPPING | 쇼핑이 대표적
      THEME_PARK | 테마파크가 대표적
      SNOW_SPORT | 그 달에 스키·눈놀이가 대표적
      CAMPING | 캠핑이 흔하다
      DRIVE | 렌터카 여행이 흔하다
      """;

  static final Map<String, Object> SCHEMA =
      Map.of(
          "type",
          "object",
          "properties",
          Map.of(
              "known",
              Map.of("type", "boolean"),
              "tags",
              Map.of(
                  "type",
                  "array",
                  "items",
                  Map.of(
                      "type",
                      "string",
                      "enum",
                      Arrays.stream(PackingTag.values()).map(Enum::name).toList()))),
          "required",
          List.of("known", "tags"),
          "additionalProperties",
          false);

  private TagPrompt() {}

  /** 보내는 것은 목적지 문자열, 국내·국제, 출발 월뿐이다. */
  static String input(String destination, Route route, int startMonth) {
    String routeName = route == Route.DOMESTIC ? "국내" : "국제";
    return "목적지: " + destination + " / 국내·국제: " + routeName + " / 출발 월: " + startMonth;
  }
}

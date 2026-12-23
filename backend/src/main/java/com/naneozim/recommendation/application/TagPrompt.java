package com.naneozim.recommendation.application;

import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 여행지 태그를 고르는 지시문과 strict 스키마(ai-packing.md 7장 태그·AI 호출). 미리 만들기 스크립트(T07)도 같은 것을 쓴다. 태그는 여행지로 정해지는
 * 것({@link #DESTINATION_TAGS})과 달마다 정해지는 것({@link #MONTH_TAGS})을 다른 칸으로 받는다(검토 규칙 T08). 태그 목록이나 기준을
 * 바꾸면 {@link #TAG_VERSION}을 올린다. 그러면 예전 캐시 행은 더 읽지 않는다.
 */
final class TagPrompt {

  /** destination_profile.tag_version. 2: 늘 붙는 태그와 달마다 태그를 나눠 묻는다(BE #318). */
  static final int TAG_VERSION = 2;

  static final String SCHEMA_NAME = "destination_tags";

  /** 답은 known과 태그 두 칸뿐이라 짧다. reasoning은 끄고 부른다(OpenAiResponsesClient). */
  static final int MAX_OUTPUT_TOKENS = 200;

  /** 여행지에 따라 정해져 12개월 모두 붙거나 모두 빠지는 태그. */
  static final Set<PackingTag> DESTINATION_TAGS =
      Collections.unmodifiableSet(
          EnumSet.of(
              PackingTag.TAP_WATER,
              PackingTag.LONG_FLIGHT,
              PackingTag.DRESS_CODE,
              PackingTag.WALKING,
              PackingTag.SHOPPING,
              PackingTag.THEME_PARK,
              PackingTag.DRIVE,
              PackingTag.HIKING,
              PackingTag.CAMPING));

  /** 출발 월의 평년 기후와 계절로 정하는 태그. */
  static final Set<PackingTag> MONTH_TAGS =
      Collections.unmodifiableSet(
          EnumSet.of(
              PackingTag.HOT,
              PackingTag.COLD,
              PackingTag.RAINY,
              PackingTag.TEMP_GAP,
              PackingTag.STRONG_SUN,
              PackingTag.DRY,
              PackingTag.MOSQUITO,
              PackingTag.DUST,
              PackingTag.WATER,
              PackingTag.SNOW_SPORT));

  /** 여행지마다 예시를 늘어놓지 않고 어디에나 통하는 기준만 둔다(BE #318). */
  static final String INSTRUCTIONS =
      """
      한국에서 출발하는 여행자의 짐 추천을 위해, 여행지와 출발 월을 보고 아래 태그 중 해당하는 것만 고른다. 태그는 두 칸으로 나눠 답한다.

      - destinationTags: 여행지로 정해지는 태그. 출발 월과 관계없이 정한다. 같은 여행지면 1월이든 7월이든 같은 태그를 고른다.
      - monthTags: 달마다 달라지는 태그. 그 여행지의 그 달 평년 기후와 계절로 정한다.

      규칙
      - 그 여행지(그 달)에 보통 그렇다고 할 수 있을 때만 고른다. 확실하지 않으면 넣지 않는다.
      - 날씨 태그는 아래 숫자 기준을 그 달의 평년값에 맞춘다. 기준 근처라 확실하지 않으면 넣지 않는다.
      - 활동 태그는 그 활동이 그 여행지의 대표 목적일 때만 고른다. 할 수 있다는 것만으로는 넣지 않는다.
      - 목적지가 장소가 아니거나, 오타이거나, 어느 곳인지 애매하거나, 모르는 곳이면 known=false, 두 칸 모두 []로 답한다.
      - 국내·국제 값으로 같은 이름의 장소를 가린다. 국내면 대한민국 안의 장소, 국제면 대한민국 밖의 장소다(예: 국내 광주는 대한민국 광주, 국제 광주는 중국 광저우).

      destinationTags | 기준
      TAP_WATER | 수돗물을 그대로 마시지 않는 것이 보통이다
      LONG_FLIGHT | 인천 출발 직항의 예정 소요 시간이 7시간 이상. 국내는 넣지 않는다
      DRESS_CODE | 복장 제한이 있는 왕궁·사원 방문이 대표 일정이다
      WALKING | 걸어서 돌아보는 여행이 대표적이다
      SHOPPING | 쇼핑이 여행 목적으로 손꼽힌다
      THEME_PARK | 대형 테마파크가 그 여행지의 대표 관광지다
      DRIVE | 대중교통보다 렌터카로 돌아보는 여행이 흔하다
      HIKING | 등산·트레킹이 대표 목적이다
      CAMPING | 캠핑이 대표 목적이다

      monthTags | 기준
      HOT | 그 달 평년 낮 최고 기온이 28℃ 이상
      COLD | 그 달 평년 아침 최저 기온이 5℃ 이하
      RAINY | 그 달이 우기·장마·몬순이다. 그 밖의 달에는 넣지 않는다
      TEMP_GAP | 그 달 평년 하루 기온 차가 10℃ 이상
      STRONG_SUN | 햇볕이 강한 철이거나 해변 휴양지의 물놀이 철
      DRY | 그 달 공기가 매우 건조하다(사막, 맑고 건조한 겨울)
      MOSQUITO | 그 달에 모기·벌레가 흔하다
      DUST | 그 달에 미세먼지·황사가 잦다
      WATER | 그 달에 해변·물놀이가 대표 활동이다
      SNOW_SPORT | 그 달에 스키·눈놀이가 대표적
      """;

  static final Map<String, Object> SCHEMA =
      Map.of(
          "type",
          "object",
          "properties",
          Map.of(
              "known",
              Map.of("type", "boolean"),
              "destinationTags",
              tagArray(DESTINATION_TAGS),
              "monthTags",
              tagArray(MONTH_TAGS)),
          "required",
          List.of("known", "destinationTags", "monthTags"),
          "additionalProperties",
          false);

  private TagPrompt() {}

  /** 보내는 것은 목적지 문자열, 국내·국제, 출발 월뿐이다. */
  static String input(String destination, Route route, int startMonth) {
    String routeName = route == Route.DOMESTIC ? "국내" : "국제";
    return "목적지: " + destination + " / 국내·국제: " + routeName + " / 출발 월: " + startMonth;
  }

  private static Map<String, Object> tagArray(Set<PackingTag> tags) {
    return Map.of(
        "type",
        "array",
        "items",
        Map.of("type", "string", "enum", tags.stream().map(Enum::name).toList()));
  }
}

package com.naneozim.reference.domain;

/**
 * 여행지 태그(AI 짐 추천 설계 7장 태그). AI는 목적지와 출발 월로 이 값만 고르고, 품목은 tag_item에서 서버가 정한다. 값을 바꾸면 태그 버전을 올리고 V10의
 * packing_tags()도 새 마이그레이션으로 고친다.
 */
public enum PackingTag {
  HOT,
  COLD,
  RAINY,
  TEMP_GAP,
  STRONG_SUN,
  DRY,
  MOSQUITO,
  DUST,
  TAP_WATER,
  LONG_FLIGHT,
  DRESS_CODE,
  // 다음 버전에서 만들어진 방도 앱 롤백 후 읽을 수 있도록 먼저 등록한다.
  URBAN_TRANSIT,
  COASTAL,
  ISLAND_HOPPING,
  HIGHLAND,
  DESERT,
  WATER,
  HIKING,
  WALKING,
  SHOPPING,
  THEME_PARK,
  SNOW_SPORT,
  CAMPING,
  DRIVE
}

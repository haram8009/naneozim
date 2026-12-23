package com.naneozim.onboarding.api;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/** 구버전 요청은 여행명을 생략할 수 있다. 명시한 값은 문자열만 받는다. */
final class TripNameDeserializer extends ValueDeserializer<String> {
  @Override
  public String deserialize(JsonParser parser, DeserializationContext context) {
    if (!parser.hasToken(JsonToken.VALUE_STRING)) {
      return context.reportInputMismatch(String.class, "tripName must be a string");
    }
    return parser.getString();
  }

  @Override
  public String getNullValue(DeserializationContext context) {
    return context.reportInputMismatch(String.class, "tripName cannot be null");
  }

  @Override
  public Object getAbsentValue(DeserializationContext context) {
    return null;
  }
}

package com.naneozim.onboarding.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 필드 생략은 기존 그림 유지, 명시한 null은 기본 그림으로 변경한다. */
@JsonDeserialize(using = CoverChange.Deserializer.class)
record CoverChange(@Min(1) @Max(20) Integer value) {

  static class Deserializer extends ValueDeserializer<CoverChange> {

    @Override
    public CoverChange deserialize(JsonParser p, DeserializationContext ctxt) {
      if (!p.hasToken(JsonToken.VALUE_NUMBER_INT)) {
        return ctxt.reportInputMismatch(CoverChange.class, "coverId must be an integer or null");
      }
      return new CoverChange(p.getIntValue());
    }

    @Override
    public CoverChange getNullValue(DeserializationContext ctxt) {
      return new CoverChange(null);
    }

    @Override
    public Object getAbsentValue(DeserializationContext ctxt) {
      return null;
    }
  }
}

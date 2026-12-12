package com.naneozim.item.api;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 짐 수정에서 보낸 담당자. 보내지 않은 필드는 이 값 자체가 null이고, null을 보내면 memberId가 null(미정)이다. Optional은 보내지 않아도 빈 값이
 * 되어 둘을 가를 수 없다.
 */
@JsonDeserialize(using = AssigneeChange.Deserializer.class)
record AssigneeChange(Long memberId) {

  static class Deserializer extends ValueDeserializer<AssigneeChange> {

    @Override
    public AssigneeChange deserialize(JsonParser p, DeserializationContext ctxt) {
      return new AssigneeChange(ctxt.readValue(p, Long.class));
    }

    @Override
    public AssigneeChange getNullValue(DeserializationContext ctxt) {
      return new AssigneeChange(null);
    }

    @Override
    public Object getAbsentValue(DeserializationContext ctxt) {
      return null;
    }
  }
}

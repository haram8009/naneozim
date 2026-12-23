package com.naneozim.item.api;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 짐 수정에서 보낸 품목. 보내지 않은 필드는 이 값 자체가 null이고, null을 보내면 catalogItemId가 null(이름으로 다시 찾기)이다(#712).
 * AssigneeChange와 같은 방식이다.
 */
@JsonDeserialize(using = CatalogItemChange.Deserializer.class)
record CatalogItemChange(Long catalogItemId) {

  static class Deserializer extends ValueDeserializer<CatalogItemChange> {

    @Override
    public CatalogItemChange deserialize(JsonParser p, DeserializationContext ctxt) {
      return new CatalogItemChange(ctxt.readValue(p, Long.class));
    }

    @Override
    public CatalogItemChange getNullValue(DeserializationContext ctxt) {
      return new CatalogItemChange(null);
    }

    @Override
    public Object getAbsentValue(DeserializationContext ctxt) {
      return null;
    }
  }
}

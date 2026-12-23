package com.naneozim.favorite.api;

import com.naneozim.item.domain.ItemLocation;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 수정에서 보낸 기본 위치. 보내지 않으면 이 값 자체가 null이고, null을 보내면 location이 null(정하지 않음)이다. */
@JsonDeserialize(using = LocationChange.Deserializer.class)
record LocationChange(ItemLocation location) {

  static class Deserializer extends ValueDeserializer<LocationChange> {

    @Override
    public LocationChange deserialize(JsonParser p, DeserializationContext ctxt) {
      return new LocationChange(ctxt.readValue(p, ItemLocation.class));
    }

    @Override
    public LocationChange getNullValue(DeserializationContext ctxt) {
      return new LocationChange(null);
    }

    @Override
    public Object getAbsentValue(DeserializationContext ctxt) {
      return null;
    }
  }
}

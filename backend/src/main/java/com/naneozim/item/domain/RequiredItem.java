package com.naneozim.item.domain;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/** 필수 짐(GLOSSARY RequiredItem). 이름만 모두가 함께 쓰고, 값은 멤버마다 {@link RequiredItemState}에 둔다(ADR 0001). */
@Entity
@DiscriminatorValue("REQUIRED")
public class RequiredItem extends Item {

  protected RequiredItem() {}

  public RequiredItem(long tripId, String name, Long catalogItemId) {
    super(tripId, name, catalogItemId);
  }

  @Override
  public ItemCategory getCategory() {
    return ItemCategory.REQUIRED;
  }
}

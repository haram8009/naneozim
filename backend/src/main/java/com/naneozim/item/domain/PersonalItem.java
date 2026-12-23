package com.naneozim.item.domain;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;

/** 개인 짐(GLOSSARY PersonalItem). 주인만 보고 바꾼다. 공개로 고르면 다른 멤버에게 이름과 무게가 보인다(S17). */
@Entity
@DiscriminatorValue("PERSONAL")
public class PersonalItem extends Item {

  @Column(name = "owner_member_id")
  private Long ownerMemberId;

  @Embedded private PackingValues values;

  @Column(name = "visible")
  private boolean visible;

  @Column(name = "registration_source", updatable = false)
  private String registrationSource;

  protected PersonalItem() {}

  public PersonalItem(
      long tripId,
      long ownerMemberId,
      String name,
      Long catalogItemId,
      PackingValues values,
      boolean visible) {
    super(tripId, name, catalogItemId);
    this.ownerMemberId = ownerMemberId;
    this.values = values;
    this.visible = visible;
    this.registrationSource = "DIRECT";
  }

  @Override
  public ItemCategory getCategory() {
    return ItemCategory.PERSONAL;
  }

  public Long getOwnerMemberId() {
    return ownerMemberId;
  }

  public void changeValues(PackingValues values) {
    this.values = values;
  }

  public PackingValues getValues() {
    return values;
  }

  public void changeVisible(boolean visible) {
    this.visible = visible;
  }

  public boolean isVisible() {
    return visible;
  }
}

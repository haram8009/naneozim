package com.naneozim.item.domain;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;

/** 공용 짐(GLOSSARY SharedItem). 방에 하나이고 담당자가 챙긴다. 늘 공개. */
@Entity
@DiscriminatorValue("SHARED")
public class SharedItem extends Item {

  @Embedded private PackingValues values;

  /** null이면 미정. */
  @Column(name = "assignee_member_id")
  private Long assigneeMemberId;

  @Column(name = "needs_purchase")
  private boolean needsPurchase;

  protected SharedItem() {}

  public SharedItem(
      long tripId,
      String name,
      Long catalogItemId,
      PackingValues values,
      Long assigneeMemberId,
      boolean needsPurchase) {
    super(tripId, name, catalogItemId);
    this.values = values;
    this.assigneeMemberId = assigneeMemberId;
    this.needsPurchase = needsPurchase;
  }

  @Override
  public ItemCategory getCategory() {
    return ItemCategory.SHARED;
  }

  public void changeValues(PackingValues values) {
    this.values = values;
  }

  public PackingValues getValues() {
    return values;
  }

  public Long getAssigneeMemberId() {
    return assigneeMemberId;
  }

  public void changeNeedsPurchase(boolean needsPurchase) {
    this.needsPurchase = needsPurchase;
  }

  public boolean isNeedsPurchase() {
    return needsPurchase;
  }
}

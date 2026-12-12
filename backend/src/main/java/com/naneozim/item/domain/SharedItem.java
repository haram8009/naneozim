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

  /** 담당자를 바꾸고 체크를 풀고 위치를 새 담당자의 기본값(위탁)으로. 0kg이면 기내(#28)·위험 품목이면 비우기(#30)는 뒤 이슈. */
  public void assign(Long memberId) {
    assigneeMemberId = memberId;
    values =
        new PackingValues(
            values.quantity(),
            values.weightG(),
            values.weightEstimated(),
            ItemLocation.CHECKED,
            false);
  }

  public void check(boolean checked) {
    values =
        new PackingValues(
            values.quantity(),
            values.weightG(),
            values.weightEstimated(),
            values.location(),
            checked);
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

package com.naneozim.item.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 챙기는 사람마다 다른 값: 수량, 1개당 무게(g), 예상 무게인지, 위치, 체크, 무게의 출처, 추가 조건. 공용·개인 짐은 짐 행에, 필수 짐은 멤버별 값 행에
 * 둔다(ADR 0001). location이 null이면 위험 품목의 위치 미선택, weightG가 null이면 무게 미입력, weightSource가 null이면 출처를
 * 모르거나 무게가 없는 것, conditions가 null이면 아는 조건이 없는 것이다.
 */
@Embeddable
public record PackingValues(
    @Column(name = "quantity") int quantity,
    @Column(name = "weight_g") Integer weightG,
    @Column(name = "weight_estimated") boolean weightEstimated,
    @Enumerated(EnumType.STRING) @Column(name = "location", length = 20) ItemLocation location,
    @Column(name = "checked") boolean checked,
    @Enumerated(EnumType.STRING) @Column(name = "weight_source", length = 20)
        WeightOrigin weightSource,
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "conditions") ConditionValues conditions) {

  /** 무게가 없으면 origin과 관계없이 출처도 없다. */
  public static PackingValues of(
      int quantity,
      Integer weightG,
      WeightOrigin origin,
      ItemLocation location,
      ConditionValues conditions) {
    return new PackingValues(1, null, false, location, false, null, conditions)
        .withQuantity(quantity)
        .withWeight(weightG, origin);
  }

  /** 새 품목의 예상 무게로 바꾼다. 맞는 품목이 없으면(null) 비운다. 직접 넣은 무게는 그대로(log 12/10 짐 이름 바꾸기). */
  public PackingValues withEstimate(Integer estimateG) {
    return weightG != null && !weightEstimated ? this : withWeight(estimateG, WeightOrigin.CATALOG);
  }

  public PackingValues withWeight(Integer weightG, WeightOrigin origin) {
    boolean known = weightG != null;
    return new PackingValues(
        quantity,
        weightG,
        known && origin != WeightOrigin.USER,
        location,
        checked,
        known ? origin : null,
        conditions);
  }

  public PackingValues withQuantity(int quantity) {
    return new PackingValues(
        quantity, weightG, weightEstimated, location, checked, weightSource, conditions);
  }

  public PackingValues withLocation(ItemLocation location) {
    return new PackingValues(
        quantity, weightG, weightEstimated, location, checked, weightSource, conditions);
  }

  public PackingValues withChecked(boolean checked) {
    return new PackingValues(
        quantity, weightG, weightEstimated, location, checked, weightSource, conditions);
  }

  public PackingValues withConditions(ConditionValues conditions) {
    return new PackingValues(
        quantity, weightG, weightEstimated, location, checked, weightSource, conditions);
  }
}

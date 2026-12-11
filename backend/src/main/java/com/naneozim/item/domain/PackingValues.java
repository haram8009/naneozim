package com.naneozim.item.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * 챙기는 사람마다 다른 값: 수량, 1개당 무게(g), 예상 무게인지, 위치, 체크. 공용·개인 짐은 짐 행에, 필수 짐은 멤버별 값 행에 둔다(ADR 0001).
 * location이 null이면 위험 품목의 위치 미선택, weightG가 null이면 무게 미입력.
 */
@Embeddable
public record PackingValues(
    @Column(name = "quantity") int quantity,
    @Column(name = "weight_g") Integer weightG,
    @Column(name = "weight_estimated") boolean weightEstimated,
    @Enumerated(EnumType.STRING) @Column(name = "location", length = 20) ItemLocation location,
    @Column(name = "checked") boolean checked) {}

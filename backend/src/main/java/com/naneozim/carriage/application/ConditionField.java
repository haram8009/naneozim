package com.naneozim.carriage.application;

/** 반입 규칙이 묻는 추가 조건(openapi ConditionField). 화면은 이 순서로 묻는다. */
public enum ConditionField {
  BATTERY_WH,
  /** 스프레이인지. 답하지 않아도 판정한다. */
  AEROSOL,
  CONTAINER_ML,
  TOOL_TYPE,
  BLADE_LENGTH_CM,
  TOOL_LENGTH_CM
}

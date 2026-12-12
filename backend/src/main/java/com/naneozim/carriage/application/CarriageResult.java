package com.naneozim.carriage.application;

/** 반입 검사 판정(api.md 판정). 규칙에서 온 것은 ALLOWED·LIMITED·FORBIDDEN이고 출처와 기준일이 있다(NT79). */
public enum CarriageResult {
  ALLOWED,
  LIMITED,
  FORBIDDEN,
  /** 확인 필요: 품목과 맞지 않거나 용량에 따라 판정이 달라진다(NT26, NT28). */
  NEEDS_REVIEW,
  /** 검사 불필요: 품목에 반입 규칙이 없다. */
  NOT_REQUIRED
}

package com.naneozim.recommendation.application;

import java.util.regex.Pattern;

/**
 * 이름 매칭에서 모델로 보내기 전에 민감정보를 지운다(ai-packing.md 5장 2단계). 이메일과 4자리 이상 숫자열(사이의 공백·하이픈 포함, 연락처·번호)을 지운다.
 * 100Wh·50ml처럼 짧은 수치는 품목을 가리는 데 필요해 남긴다.
 */
final class NameScrubber {

  private static final Pattern EMAIL = Pattern.compile("\\S+@\\S+");
  private static final Pattern DIGIT_RUN = Pattern.compile("\\d[\\d\\s-]{2,}\\d");
  private static final Pattern DIGIT = Pattern.compile("\\d");

  private NameScrubber() {}

  static String scrub(String name) {
    String withoutEmail = EMAIL.matcher(name).replaceAll(" ");
    return DIGIT_RUN.matcher(withoutEmail).replaceAll(" ").replaceAll("\\s+", " ").strip();
  }

  /** 용량·수치가 있어 표준명으로 바꾸면 사라지는지(log 12/21 keepsDetail). */
  static boolean hasDetail(String name) {
    return DIGIT.matcher(name).find();
  }
}

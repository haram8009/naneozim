package com.naneozim.recommendation.application;

import java.util.regex.Pattern;

/**
 * 이름 매칭에서 모델로 보내기 전에 민감정보를 지운다(ai-packing.md 5장 2단계). 이메일과 4자리 이상 숫자열(사이의 공백·하이픈 포함, 연락처·번호)을 지운다.
 * 100Wh·50ml처럼 짧은 수치는 품목을 가리는 데 필요해 남긴다.
 */
final class NameScrubber {

  private static final Pattern EMAIL = Pattern.compile("\\S+@\\S+");
  private static final Pattern DIGIT_RUN = Pattern.compile("\\d[\\d\\s-]{2,}\\d");
  private static final Pattern MEASURE_NUMBER = Pattern.compile("[1-9]\\d{3,4}");
  // 용량, 전력, 부피, 무게, 길이
  private static final Pattern UNIT =
      Pattern.compile(
          "\\s*(?:mAh|Ah|Wh|W|ml|L|cc|mg|g|kg|mm|cm)(?![A-Za-z0-9])", Pattern.CASE_INSENSITIVE);
  private static final Pattern NUMBER_BEFORE = Pattern.compile("\\d[^\\p{L}]*$");
  private static final Pattern DIGIT = Pattern.compile("\\d");

  private NameScrubber() {}

  static String scrub(String name) {
    String withoutEmail = EMAIL.matcher(name).replaceAll(" ");
    return DIGIT_RUN.matcher(withoutEmail).replaceAll(" ").replaceAll("\\s+", " ").strip();
  }

  /**
   * {@link #scrub}과 같되 단위가 붙은 수치(10000mAh, 1000ml)는 남긴다. 자동 분석만 쓴다(log 12/23 자동 분석이 보내는 수치). 0으로
   * 시작하지 않는 붙여 쓴 4~5자리 뒤에 정해 둔 단위가 올 때만이다. 앞의 숫자와 글자 없이 이어지면 번호를 나눠 적은 것일 수 있어 지운다.
   */
  static String scrubKeepingMeasures(String name) {
    String withoutEmail = EMAIL.matcher(name).replaceAll(" ");
    return DIGIT_RUN
        .matcher(withoutEmail)
        .replaceAll(
            run -> {
              boolean measure =
                  MEASURE_NUMBER.matcher(run.group()).matches()
                      && UNIT.matcher(withoutEmail.substring(run.end())).lookingAt()
                      && !NUMBER_BEFORE.matcher(withoutEmail.substring(0, run.start())).find();
              return measure ? run.group() : " ";
            })
        .replaceAll("\\s+", " ")
        .strip();
  }

  /** 용량·수치가 있어 표준명으로 바꾸면 사라지는지(log 12/21 keepsDetail). */
  static boolean hasDetail(String name) {
    return DIGIT.matcher(name).find();
  }
}

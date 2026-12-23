package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 모델로 보내기 전에 지우는 것(ai-packing.md 5장, 자동 분석은 log 12/23 단위가 붙은 수치)
class NameScrubberTest {

  @ParameterizedTest
  @ValueSource(
      strings = {
        "배터리 10000mAh",
        "배터리 20000 mAh",
        "배터리 26800MAH",
        "10000mAh짜리",
        "배터리 1000Wh",
        "드라이기 1800W",
        "물 1000ml",
        "물 1500cc",
        "물통 1000L",
        "쌀 1000g",
        "비타민 1000mg",
        "끈 1500mm",
        "30cm 끈 1000cm",
        "로션 50ml"
      })
  void 단위가_붙은_수치는_자동_분석에_남긴다(String name) {
    assertThat(NameScrubber.scrubKeepingMeasures(name)).isEqualTo(name);
  }

  @ParameterizedTest
  @CsvSource({
    "팩 01012345678, 팩",
    "팩 010-1234-5678, 팩",
    "팩 01012345678ml, 팩 ml",
    "팩 010-1234-5678ml, 팩 ml",
    "팩 010 1234 5678 ml, 팩 ml",
    "팩 010.1234.5678ml, 팩 010. . ml",
    "팩 010–1234–5678ml, 팩 010– – ml",
    "010.1234. 5678ml, 010. . ml",
    "9001011234567g, g",
    "900101-1234567g, g",
    "1234567812345678W, W",
    "1234 5678 1234 5678g, g",
    "팩 0101ml, 팩 ml",
    "팩 123456ml, 팩 ml",
    "팩 1234, 팩",
    "모델 1234model, 모델 model",
    "팩 1234mlx, 팩 mlx",
    "팩 a1234@b.com, 팩",
    "10000mAh 01012345678, 10000mAh"
  })
  void 번호와_이메일은_단위를_붙여도_지운다(String name, String expected) {
    assertThat(NameScrubber.scrubKeepingMeasures(name)).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({"배터리 10000mAh, 배터리 mAh", "물 1000ml, 물 ml", "로션 50ml, 로션 50ml"})
  void 비슷한_품목_찾기는_지금처럼_네_자리부터_모두_지운다(String name, String expected) {
    assertThat(NameScrubber.scrub(name)).isEqualTo(expected);
  }
}

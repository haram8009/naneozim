package com.naneozim.distribution;

import java.util.List;

/** D01 재현용 합성 입력과 수기로 계산한 답. API 형식과 무관하며 무게는 모두 g이다. */
final class DistributionCases {
  // 항공편이 있으면 위탁만 허용하고 기내 잔여는 0이다. 항공편이 없으면 limit은 null, before는 전체 무게다.
  record Member(String name, int before, Integer limit) {}

  record Scenario(
      String title,
      Member left,
      Member right,
      int firstWeight,
      int secondWeight,
      Result expected) {}

  record Result(String firstOwner, String secondOwner, int leftAfter, int rightAfter, int excess) {}

  // docs/product/ai-distribution-proposal.md의 삼각대와 공용 수건 한 묶음
  static final Scenario PROPOSAL =
      new Scenario(
          "시온과 하람",
          new Member("시온", 13200, 15000),
          new Member("하람", 14000, 15000),
          1500,
          800,
          new Result("시온", "하람", 14700, 14800, 0));

  static final List<Scenario> ALL =
      List.of(
          PROPOSAL,
          new Scenario(
              "C10 항공편 없이 삼각대와 공용 수건을 나눈다",
              new Member("시온", 8000, null),
              new Member("하람", 9000, null),
              1500,
              800,
              new Result("시온", "하람", 9500, 9800, 0)),
          new Scenario(
              "S20 위탁 여유 2kg과 1kg",
              new Member("하람", 13000, 15000),
              new Member("민지", 14000, 15000),
              1500,
              800,
              new Result("하람", "민지", 14500, 14800, 0)),
          new Scenario(
              "어떻게 나눠도 초과하면 초과 합 최소화",
              new Member("가", 14200, 15000),
              new Member("나", 14700, 15000),
              1200,
              300,
              new Result("가", "나", 15400, 15000, 400)),
          new Scenario(
              "모두 한도 안이면 가장 적게 남는 사람의 여유 최대화",
              new Member("가", 1000, 3500),
              new Member("나", 1300, 2500),
              600,
              300,
              new Result("가", "가", 1900, 1300, 0)),
          new Scenario(
              "항공편이 없는 사람은 한도와 최소 여유 계산에서 제외",
              new Member("가", 15000, 15000),
              new Member("나", 16000, null),
              400,
              1000,
              new Result("나", "나", 15000, 17400, 0)),
          new Scenario(
              "둘 다 항공편이 없으면 전체 무게 차이 최소화",
              new Member("가", 2400, null),
              new Member("나", 1800, null),
              400,
              1000,
              new Result("가", "나", 2800, 2800, 0)));
}

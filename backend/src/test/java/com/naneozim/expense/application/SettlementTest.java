package com.naneozim.expense.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.expense.application.Settlement.MemberBalance;
import com.naneozim.expense.application.Settlement.Spend;
import com.naneozim.expense.application.Settlement.Transfer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

// 정산 계산(S13, api.md 경비·정산 계산). PRD 반드시 지킬 기준 '정산 차액 합계 0'의 필수 테스트
@ExtendWith(OutputCaptureExtension.class)
class SettlementTest {

  static final long HARAM = 1, MINJI = 2, JUNHO = 3, SEOYEON = 4;

  @Test
  @DisplayName("NT44 100,000원을 3명이 나누면 결제자 33,334원, 나머지 33,333원")
  void 남는_원은_결제자가_낸다() {
    Settlement s =
        Settlement.calculate(
            List.of(HARAM, MINJI, JUNHO),
            List.of(new Spend(100_000, HARAM, List.of(HARAM, MINJI, JUNHO))));

    assertThat(s.members())
        .containsExactly(
            new MemberBalance(HARAM, 100_000, 33_334, 66_666),
            new MemberBalance(MINJI, 0, 33_333, -33_333),
            new MemberBalance(JUNHO, 0, 33_333, -33_333));
    assertThat(s.transfers())
        .containsExactly(new Transfer(MINJI, HARAM, 33_333), new Transfer(JUNHO, HARAM, 33_333));
  }

  @Test
  void 결제자가_나눌_사람에_없어도_남는_원은_결제자가_낸다() {
    Settlement s =
        Settlement.calculate(
            List.of(HARAM, MINJI, JUNHO, SEOYEON),
            List.of(new Spend(10_000, HARAM, List.of(MINJI, JUNHO, SEOYEON))));

    assertThat(s.members())
        .containsExactly(
            new MemberBalance(HARAM, 10_000, 1, 9_999),
            new MemberBalance(MINJI, 0, 3_333, -3_333),
            new MemberBalance(JUNHO, 0, 3_333, -3_333),
            new MemberBalance(SEOYEON, 0, 3_333, -3_333));
  }

  @Test
  @DisplayName("S13 제주 예시 4건: 민지 → 하람 65,000 / 준호 → 하람 35,000 / 서연 → 하람 115,000")
  void 제주_예시는_세_번_송금한다() {
    List<Long> all = List.of(HARAM, MINJI, JUNHO, SEOYEON);
    Settlement s =
        Settlement.calculate(
            all,
            List.of(
                new Spend(200_000, HARAM, all), // 숙소
                new Spend(100_000, HARAM, all), // 렌터카
                new Spend(40_000, JUNHO, List.of(SEOYEON)), // 스쿠버
                new Spend(10_000, MINJI, List.of(HARAM)))); // 커피

    assertThat(s.transfers())
        .containsExactlyInAnyOrder(
            new Transfer(MINJI, HARAM, 65_000),
            new Transfer(JUNHO, HARAM, 35_000),
            new Transfer(SEOYEON, HARAM, 115_000));
  }

  @Test
  @DisplayName("NT47 지출이 없거나 모두 똑같이 내면 송금할 것이 없다")
  void 차액이_없으면_송금이_없다() {
    assertThat(Settlement.calculate(List.of(HARAM, MINJI), List.of()).transfers()).isEmpty();
    assertThat(
            Settlement.calculate(
                    List.of(HARAM, MINJI),
                    List.of(
                        new Spend(5_000, HARAM, List.of(HARAM, MINJI)),
                        new Spend(5_000, MINJI, List.of(HARAM, MINJI))))
                .transfers())
        .isEmpty();
  }

  @Test
  @DisplayName("NT45 2~6명, 지출 1~50건 무작위 1,000회: 차액 합계 0, 송금 인원 − 1 이하, 송금 후 잔액 0")
  void 무작위_지출에서도_차액_합계는_0이다() {
    Random random = new Random(38);
    for (int round = 0; round < 1_000; round++) {
      int people = 2 + random.nextInt(5);
      List<Long> members = LongStream.rangeClosed(1, people).boxed().toList();
      List<Spend> spends = new ArrayList<>();
      int count = 1 + random.nextInt(50);
      for (int i = 0; i < count; i++) {
        long payer = members.get(random.nextInt(people));
        // 결제자가 나눌 사람에 없는 경우도 섞인다
        List<Long> shares =
            new ArrayList<>(members.stream().filter(m -> random.nextBoolean()).toList());
        if (shares.isEmpty()) {
          shares.add(members.get(random.nextInt(people)));
        }
        spends.add(new Spend(1 + random.nextInt(100_000_000), payer, shares));
      }

      Settlement s = Settlement.calculate(members, spends);

      assertThat(s).as("round %d", round).isNotNull();
      assertThat(s.members().stream().mapToLong(MemberBalance::balanceWon).sum()).isZero();
      assertThat(s.members().stream().mapToLong(MemberBalance::paidWon).sum())
          .isEqualTo(spends.stream().mapToLong(Spend::amountWon).sum())
          .isEqualTo(s.members().stream().mapToLong(MemberBalance::owedWon).sum());
      assertThat(s.transfers()).hasSizeLessThanOrEqualTo(people - 1);
      Map<Long, Long> left = new HashMap<>();
      s.members().forEach(m -> left.put(m.memberId(), m.balanceWon()));
      for (Transfer t : s.transfers()) {
        assertThat(t.amountWon()).isPositive();
        left.merge(t.fromMemberId(), t.amountWon(), Long::sum);
        left.merge(t.toMemberId(), -t.amountWon(), Long::sum);
      }
      assertThat(left.values()).as("round %d", round).allMatch(v -> v == 0);
    }
  }

  @Test
  @DisplayName("NT46 차액 합계가 어긋나면 결과를 내지 않고 오류를 기록한다")
  void 차액_합계가_0이_아니면_null과_오류_기록(CapturedOutput output) {
    Settlement s =
        Settlement.of(
            List.of(
                new MemberBalance(424_241, 987_654, 329_219, 658_436),
                new MemberBalance(424_242, 0, 329_217, -329_217),
                new MemberBalance(424_243, 0, 329_218, -329_218)));

    assertThat(s).isNull();
    assertThat(output).contains("ERROR").contains("정산 차액 합계가 0이 아니에요").contains("members=3");
    // 오류 기록에 멤버 ID와 금액을 남기지 않는다(#344)
    // 시각·PID와 우연히 겹치지 않게 6자리 값으로 본다
    assertThat(output.getAll())
        .doesNotContain("424241", "424242", "424243", "987654", "329219", "329217", "329218")
        .doesNotContain("658436", "memberId=", "balanceWon=");
  }

  @Test
  void 나눌_사람이_없는_지출은_멤버_ID와_금액_없이_기록한다(CapturedOutput output) {
    Settlement s =
        Settlement.calculate(
            List.of(515_151L, 515_152L),
            List.of(
                new Spend(123_457, 515_151L, List.of(515_152L)),
                new Spend(678_913, 515_152L, List.of())));

    assertThat(s).isNull();
    assertThat(output).contains("ERROR").contains("나눌 사람이 없는 지출").contains("spends=2");
    assertThat(output.getAll())
        .doesNotContain("515151", "515152", "123457", "678913", "amountWon=");
  }
}

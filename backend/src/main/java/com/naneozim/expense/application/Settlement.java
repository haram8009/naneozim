package com.naneozim.expense.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 정산(GLOSSARY Settlement, S13). 저장하지 않고 볼 때마다 지출에서 계산한다(data-model). 몫은 나눌 사람이 내림으로 나눠 갖고, 남는 원은
 * 결제자가 낸다(결제자가 나눌 사람에 없어도). 차액 합계가 0이 아니면 결과를 내지 않고 오류를 기록한다(api.md 경비·정산 계산).
 */
public record Settlement(List<MemberBalance> members, List<Transfer> transfers) {

  private static final Logger log = LoggerFactory.getLogger(Settlement.class);

  /** 낸 돈, 써야 했던 돈(내 몫), 차액. 차액이 양수면 받고 음수면 보낸다. */
  public record MemberBalance(long memberId, long paidWon, long owedWon, long balanceWon) {}

  public record Transfer(long fromMemberId, long toMemberId, long amountWon) {}

  /** 정산에 쓰는 지출 값. */
  public record Spend(long amountWon, long payerMemberId, Collection<Long> shareMemberIds) {}

  /** memberIds의 순서대로 멤버별 차액을 낸다. 지출에 나온 멤버가 memberIds에 없으면 뒤에 붙인다. 차액 합계가 0이 아니면 null. */
  public static Settlement calculate(Collection<Long> memberIds, List<Spend> spends) {
    Map<Long, long[]> paidOwed = new LinkedHashMap<>();
    memberIds.forEach(id -> paidOwed.put(id, new long[2]));
    for (Spend s : spends) {
      List<Long> shares = s.shareMemberIds().stream().distinct().toList();
      long share = s.amountWon() / shares.size();
      long rest = s.amountWon() - share * shares.size();
      paidOwed.computeIfAbsent(s.payerMemberId(), id -> new long[2])[0] += s.amountWon();
      paidOwed.get(s.payerMemberId())[1] += rest;
      for (long id : shares) {
        paidOwed.computeIfAbsent(id, k -> new long[2])[1] += share;
      }
    }
    List<MemberBalance> members = new ArrayList<>();
    paidOwed.forEach((id, v) -> members.add(new MemberBalance(id, v[0], v[1], v[0] - v[1])));
    return of(members);
  }

  /**
   * 차액 합계 0을 확인하고 송금 목록을 만든다. 받을 돈이 가장 큰 사람과 보낼 돈이 가장 큰 사람을 짝짓고, 한 번에 둘 중 한 명은 0이 되므로 송금은 인원 − 1번
   * 이하다. 같은 금액이면 앞 멤버부터.
   */
  static Settlement of(List<MemberBalance> members) {
    long sum = members.stream().mapToLong(MemberBalance::balanceWon).sum();
    if (sum != 0) {
      log.error("정산 차액 합계가 0이 아니에요: sum={}, members={}", sum, members);
      return null;
    }
    List<long[]> left = new ArrayList<>();
    members.forEach(m -> left.add(new long[] {m.memberId(), m.balanceWon()}));
    Comparator<long[]> byBalance = Comparator.comparingLong(b -> b[1]);
    List<Transfer> transfers = new ArrayList<>();
    while (!left.isEmpty()) {
      long[] receiver = left.stream().max(byBalance.thenComparing(firstWins(left))).orElseThrow();
      long[] sender =
          left.stream().min(byBalance.thenComparing(firstWins(left).reversed())).orElseThrow();
      if (receiver[1] <= 0 || sender[1] >= 0) {
        return new Settlement(List.copyOf(members), List.copyOf(transfers));
      }
      long amount = Math.min(receiver[1], -sender[1]);
      transfers.add(new Transfer(sender[0], receiver[0], amount));
      receiver[1] -= amount;
      sender[1] += amount;
    }
    return new Settlement(List.of(), List.of());
  }

  /** max에서는 앞 멤버가 크게, min에서는 reversed로 앞 멤버가 작게 보이게 한다. */
  private static Comparator<long[]> firstWins(List<long[]> order) {
    return Comparator.comparingInt(b -> -order.indexOf(b));
  }
}

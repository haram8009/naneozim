import java.util.ArrayList;
import java.util.List;

/** 분배 계산 입력. 규칙은 docs/plan/ai-integrated-wbs.md 2장. 무게는 g, 남은 자리는 이미 초과했으면 음수다. */
record Problem(List<Member> members, List<Item> items) {
  /** 자리 번호는 멤버 순서 × 2 + 위치(기내 0, 위탁 1). 번호 순서가 곧 동점일 때의 순서다. */
  static final int LOCATIONS = 2;

  /** 항공편이 없으면 total(지금 전체 무게)만 쓴다. */
  record Member(boolean flight, int cabinLeft, int checkedLeft, boolean checkedAllowed, int total) {
    int left() {
      return cabinLeft + checkedLeft;
    }
  }

  /** room은 같은 품목(kind)을 멤버마다 더 가질 수 있는 수. 한도가 없으면 null이다. */
  record Item(int weight, boolean cabin, boolean checked, int kind, int quantity, int[] room) {}

  record Score(int primary, int secondary) {}

  boolean anyFlight() {
    return members.stream().anyMatch(Member::flight);
  }

  int left(int slot) {
    Member m = members.get(slot / LOCATIONS);
    return slot % LOCATIONS == 0 ? m.cabinLeft() : m.checkedLeft();
  }

  int[] options(int item) {
    Item it = items.get(item);
    List<Integer> slots = new ArrayList<>();
    for (int m = 0; m < members.size(); m++) {
      Member member = members.get(m);
      if (it.room() != null && it.quantity() > it.room()[m]) continue;
      if (!member.flight()) {
        slots.add(m * LOCATIONS);
        continue;
      }
      if (it.cabin()) slots.add(m * LOCATIONS);
      if (it.checked() && member.checkedAllowed()) slots.add(m * LOCATIONS + 1);
    }
    return slots.stream().mapToInt(Integer::intValue).toArray();
  }

  /** 작을수록 좋다. 항공편이 있으면 (초과 합, -최소 여유), 모두 없으면 (전체 무게 차이, 0). */
  Score score(int[] slots) {
    int[] load = new int[members.size() * LOCATIONS];
    for (int i = 0; i < slots.length; i++) load[slots[i]] += items.get(i).weight();
    int over = 0;
    int minLeft = Integer.MAX_VALUE;
    int max = Integer.MIN_VALUE;
    int min = Integer.MAX_VALUE;
    for (int m = 0; m < members.size(); m++) {
      Member member = members.get(m);
      int cabin = load[m * LOCATIONS];
      int checked = load[m * LOCATIONS + 1];
      max = Math.max(max, member.total() + cabin + checked);
      min = Math.min(min, member.total() + cabin + checked);
      if (!member.flight()) continue;
      over += Math.max(0, cabin - member.cabinLeft()) + Math.max(0, checked - member.checkedLeft());
      minLeft = Math.min(minLeft, member.left() - cabin - checked);
    }
    return anyFlight() ? new Score(over, -minLeft) : new Score(max - min, 0);
  }

  /** 같은 품목의 합산 수량 한도를 지키는지. */
  boolean withinRoom(int[] slots) {
    for (int i = 0; i < slots.length; i++) {
      Item it = items.get(i);
      if (it.room() == null) continue;
      int member = slots[i] / LOCATIONS;
      int count = 0;
      for (int j = 0; j < slots.length; j++) {
        if (items.get(j).kind() == it.kind() && slots[j] / LOCATIONS == member) {
          count += items.get(j).quantity();
        }
      }
      if (count > it.room()[member]) return false;
    }
    return true;
  }
}

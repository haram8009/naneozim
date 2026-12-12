package com.naneozim.item.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AssigneeConflictMessageTest {

  @Test
  void 받침에_따라_로와_으로를_고른다() {
    assertThat(SharedItemAssigner.conflictMessage("민지")).isEqualTo("담당자가 민지로 먼저 정해졌어요.");
    assertThat(SharedItemAssigner.conflictMessage("하람")).isEqualTo("담당자가 하람으로 먼저 정해졌어요.");
    assertThat(SharedItemAssigner.conflictMessage("다올")).isEqualTo("담당자가 다올로 먼저 정해졌어요.");
    assertThat(SharedItemAssigner.conflictMessage("Sam")).isEqualTo("담당자가 Sam(으)로 먼저 정해졌어요.");
    assertThat(SharedItemAssigner.conflictMessage(null)).isEqualTo("다른 멤버가 먼저 바꿨어요.");
  }
}

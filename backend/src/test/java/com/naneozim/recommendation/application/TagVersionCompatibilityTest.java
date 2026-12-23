package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.reference.domain.PackingTag;
import java.util.List;
import org.junit.jupiter.api.Test;

class TagVersionCompatibilityTest {
  @Test
  void 지역_태그가_있는_여행방을_읽고_3판부터_모델에_요청한다() {
    for (String name :
        List.of("URBAN_TRANSIT", "COASTAL", "ISLAND_HOPPING", "HIGHLAND", "DESERT")) {
      assertThat(PackingTag.valueOf(name).name()).isEqualTo(name);
      assertThat(CurrentTagSet.includes(name)).isEqualTo(CurrentTagSet.VERSION >= 3);
    }
    assertThat(CurrentTagSet.includes("DRIVE")).isTrue();
    assertThat(CurrentTagSet.includes("HOT")).isTrue();
  }
}

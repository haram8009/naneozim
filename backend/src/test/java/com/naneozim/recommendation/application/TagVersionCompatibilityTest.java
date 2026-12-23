package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.reference.domain.PackingTag;
import java.util.List;
import org.junit.jupiter.api.Test;

class TagVersionCompatibilityTest {
  @Test
  void 지역_태그가_있는_여행방도_읽되_2판에서는_모델에_요청하지_않는다() {
    for (String name :
        List.of("URBAN_TRANSIT", "COASTAL", "ISLAND_HOPPING", "HIGHLAND", "DESERT")) {
      assertThat(PackingTag.valueOf(name).name()).isEqualTo(name);
      assertThat(CurrentTagSet.includes(name)).isFalse();
    }
    assertThat(CurrentTagSet.includes("DRIVE")).isTrue();
    assertThat(CurrentTagSet.includes("HOT")).isTrue();
  }
}

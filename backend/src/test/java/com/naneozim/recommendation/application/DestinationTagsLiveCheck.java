package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.TagLookup.Found;
import com.naneozim.support.TestcontainersConfiguration;
import com.naneozim.trip.domain.Route;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 실제 GMS로 여행지 태그 지시문을 확인한다(T06). 네트워크와 키가 필요해 ./gradlew check에서는 건너뛴다. backend/.env를 불러온 셸에서 {@code
 * GMS_LIVE=true ./gradlew test --tests '*DestinationTagsLiveCheck'}로 돌린다. 모델을 두 번만 부르고 키는 출력하지 않는다.
 */
@EnabledIfEnvironmentVariable(named = "GMS_LIVE", matches = "true")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DestinationTagsLiveCheck {

  @Autowired DestinationTags destinationTags;

  @Test
  void 오키나와_6월은_알고_장소가_아닌_글자는_모른다() {
    TagLookup okinawa = destinationTags.lookup(1L, "오키나와", Route.INTERNATIONAL, 6, Attempt.FIRST);
    TagLookup gibberish = destinationTags.lookup(1L, "ㅁㄴㅇㄹ", Route.INTERNATIONAL, 6, Attempt.FIRST);

    System.out.printf("GMS_LIVE okinawa=%s gibberish=%s%n", okinawa, gibberish);
    assertThat(okinawa).isInstanceOfSatisfying(Found.class, f -> assertThat(f.known()).isTrue());
    assertThat(okinawa.hasTags()).isTrue();
    assertThat(gibberish).isEqualTo(new Found(false, java.util.List.of()));
  }
}

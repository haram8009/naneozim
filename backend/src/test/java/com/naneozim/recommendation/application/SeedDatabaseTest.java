package com.naneozim.recommendation.application;

import static com.naneozim.reference.domain.PackingTag.COLD;
import static com.naneozim.reference.domain.PackingTag.HOT;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.DestinationSeeder.Answer;
import com.naneozim.recommendation.domain.DestinationProfile;
import com.naneozim.recommendation.domain.DestinationProfile.Source;
import com.naneozim.recommendation.domain.DestinationProfileRepository;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.trip.domain.Route;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

// 미리 만들기 스크립트(T07)가 실시간 추천과 같은 경로로 부르는지, 만든 SQL이 V10 제약을 지키는지 실제 DB로 본다
@IntegrationTest
class SeedDatabaseTest {

  // 미리 만든 여행지와 겹치지 않게 지어낸 이름만 쓴다
  static final String TEST_KEYS =
      " FROM destination_profile WHERE destination_key LIKE '가상시드%'"
          + " OR destination_key = 'virtualseed'";

  @Autowired DestinationProfileRepository profiles;
  @Autowired DestinationProfileStore store;
  @Autowired FakeResponsesClient fake;
  @Autowired JsonMapper json;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void setUp() {
    fake.reset();
    jdbc.update("DELETE" + TEST_KEYS);
  }

  @Test
  void 실시간_추천과_같은_지시문으로_부르되_계정당_분당_횟수_제한은_거치지_않는다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\",\"HOT\"]}");
    DestinationSeeder.TagSource source = SeedTagSource.of(profiles, store, fake, json);

    for (int month = 1; month <= 7; month++) {
      assertThat(source.lookup("가상시드섬", Route.INTERNATIONAL, month))
          .isEqualTo(new Answer.Tags(true, List.of(HOT)));
    }

    assertThat(fake.calls()).hasSize(7);
    FakeResponsesClient.Call first = fake.calls().getFirst();
    assertThat(first.request().instructions()).isEqualTo(TagPrompt.INSTRUCTIONS);
    assertThat(first.request().input()).isEqualTo(TagPrompt.input("가상시드섬", Route.INTERNATIONAL, 1));
    assertThat(first.request().schema()).isEqualTo(TagPrompt.SCHEMA);
    assertThat(first.timeout()).isEqualTo(Duration.ofSeconds(8));

    fake.failWith(ModelFailure.TOO_MANY_REQUESTS);
    assertThat(source.lookup("가상시드섬2", Route.INTERNATIONAL, 1))
        .isEqualTo(new Answer.Failure(ModelFailure.TOO_MANY_REQUESTS));
  }

  @Test
  void 태그가_없는_답은_모르는_곳인지_태그만_없는지_가려_돌려준다() {
    DestinationSeeder.TagSource source = SeedTagSource.of(profiles, store, fake, json);

    fake.respondWith("{\"known\":false,\"destinationTags\":[],\"monthTags\":[]}");
    assertThat(source.lookup("가상시드없음", Route.DOMESTIC, 1))
        .isEqualTo(new Answer.Tags(false, List.of()));
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[]}");
    assertThat(source.lookup("가상시드조용", Route.DOMESTIC, 1))
        .isEqualTo(new Answer.Tags(true, List.of()));
    fake.setEnabled(false);
    assertThat(source.lookup("가상시드꺼짐", Route.DOMESTIC, 1))
        .isEqualTo(new Answer.Failure(ModelFailure.OFF));
  }

  @Test
  void 만든_SQL은_제약을_지키고_먼저_있던_GENERATED_행을_SEEDED로_바꾼다() {
    store.saveGenerated(
        new DestinationProfile.Key("가상시드", Route.DOMESTIC, 1, TagPrompt.TAG_VERSION),
        new TagAnswer(true, List.of(), List.of(HOT)));
    SeedDestination destination =
        new SeedDestination("가상시드", Route.DOMESTIC, List.of("가상시드", "virtualseed"));
    List<SeedCell> cells =
        List.of(
            SeedCell.found("가상시드", Route.DOMESTIC, 1, true, List.of(COLD)),
            SeedCell.found("가상시드", Route.DOMESTIC, 2, false, List.of()));

    Map<String, LocalDate> reviews = Map.of("가상시드", LocalDate.of(2026, 12, 21));

    jdbc.execute(SeedOutputs.sql(List.of(destination), cells, reviews));
    jdbc.execute(SeedOutputs.sql(List.of(destination), cells, reviews)); // 두 번 넣어도 같다

    assertThat(jdbc.queryForObject("SELECT count(*)" + TEST_KEYS, Integer.class)).isEqualTo(4);
    DestinationProfile january =
        profiles
            .findById(new DestinationProfile.Key("가상시드", Route.DOMESTIC, 1, TagPrompt.TAG_VERSION))
            .orElseThrow();
    assertThat(january.getSource()).isEqualTo(Source.SEEDED);
    assertThat(january.getTags()).containsExactly(COLD);
    assertThat(january.getReviewedAt()).isEqualTo(LocalDate.of(2026, 12, 21));
    DestinationProfile alias =
        profiles
            .findById(
                new DestinationProfile.Key("virtualseed", Route.DOMESTIC, 2, TagPrompt.TAG_VERSION))
            .orElseThrow();
    assertThat(alias.isKnown()).isFalse();
    assertThat(alias.getTags()).isEmpty();
  }
}

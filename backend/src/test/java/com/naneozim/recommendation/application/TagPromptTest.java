package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.DestinationSeeder.Answer;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.trip.domain.Route;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class TagPromptTest {
  @Test
  void 평가에서는_검토한_여행지도_매달_직접_묻고_다른_달의_태그를_섞지_않는다() {
    var fake = new FakeResponsesClient();
    var source = DestinationTagsEvalRun.source(fake, JsonMapper.builder().build());
    fake.respondWith("{\"known\":true,\"destinationTags\":[\"DRIVE\"],\"monthTags\":[\"COLD\"]}");
    source.lookup("제주", Route.DOMESTIC, 1);
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");

    assertThat(source.lookup("제주", Route.DOMESTIC, 7))
        .isEqualTo(new Answer.Tags(true, List.of(PackingTag.HOT)));
    assertThat(fake.calls()).hasSize(2);
    assertThat(fake.calls().getLast().request().input())
        .isEqualTo(TagPrompt.input("제주", Route.DOMESTIC, 7));
  }

  @Test
  void 지역_특성은_연중_같고_해안이라도_물놀이_철은_따로_정한다() throws IOException {
    var cells = SeedOutputs.readJson(Files.readString(DestinationSeedRun.CELLS));
    var coast = cells.stream().filter(cell -> cell.name().equals("강릉")).toList();
    assertThat(coast)
        .hasSize(12)
        .allSatisfy(cell -> assertThat(cell.tags()).contains(PackingTag.COASTAL));
    assertThat(coast.getFirst().tags()).doesNotContain(PackingTag.WATER);
    assertThat(coast.get(6).tags()).contains(PackingTag.WATER);
    for (String name :
        List.of("URBAN_TRANSIT", "COASTAL", "ISLAND_HOPPING", "HIGHLAND", "DESERT")) {
      assertThat(TagPrompt.DESTINATION_TAGS).extracting(Enum::name).contains(name);
      assertThat(TagPrompt.MONTH_TAGS).extracting(Enum::name).doesNotContain(name);
    }
  }

  @Test
  void 태그마다_한_줄씩_판단_기준이_있다() {
    for (PackingTag tag : PackingTag.values()) {
      assertThat(TagPrompt.INSTRUCTIONS.lines().filter(line -> line.startsWith(tag.name() + " | ")))
          .hasSize(1);
    }
  }
}

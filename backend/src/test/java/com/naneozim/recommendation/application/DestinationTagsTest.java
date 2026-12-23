package com.naneozim.recommendation.application;

import static com.naneozim.reference.domain.PackingTag.DRIVE;
import static com.naneozim.reference.domain.PackingTag.HOT;
import static com.naneozim.reference.domain.PackingTag.RAINY;
import static com.naneozim.reference.domain.PackingTag.SHOPPING;
import static com.naneozim.reference.domain.PackingTag.TAP_WATER;
import static com.naneozim.reference.domain.PackingTag.WATER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.recommendation.application.TagLookup.Failed;
import com.naneozim.recommendation.application.TagLookup.None;
import com.naneozim.recommendation.application.TagLookup.Off;
import com.naneozim.recommendation.application.TagLookup.Origin;
import com.naneozim.recommendation.application.TagLookup.Ready;
import com.naneozim.recommendation.domain.DestinationProfile;
import com.naneozim.recommendation.domain.DestinationProfile.Source;
import com.naneozim.recommendation.domain.DestinationProfileRepository;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.support.Concurrent;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.trip.domain.Route;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// 여행지 태그 추출과 캐시(T06, ai-packing.md 7장 태그·AI 호출·저장). 모델은 트랜잭션 밖에서 부르므로 테스트도 트랜잭션 없이 돌린다
@IntegrationTest
class DestinationTagsTest {

  static final long USER = 1L;

  // 미리 만든 여행지(T07)와 겹치지 않게 지어낸 이름만 쓰고, 이 테스트가 쓰는 키만 지우고 센다
  static final String TEST_KEYS =
      " FROM destination_profile WHERE destination_key LIKE '가상%'"
          + " OR destination_key IN ('virtualisle', 'ㅁㄴㅇㄹ')";

  @Autowired DestinationTags destinationTags;
  @Autowired DestinationProfileStore store;
  @Autowired DestinationProfileRepository profiles;
  @Autowired FakeResponsesClient fake;
  @Autowired CallRateLimiter limiter;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;

  @BeforeEach
  void setUp() {
    fake.reset();
    limiter.clear();
    jdbc.update("DELETE" + TEST_KEYS);
  }

  @Test
  void 목적지_키는_NFC로_맞추고_공백을_지우고_영문을_소문자로_바꾼다() {
    String decomposed = "한 강"; // NFD "한 강"
    assertThat(DestinationTags.key(decomposed)).isEqualTo("한강");
    assertThat(DestinationTags.key(" Oki  Nawa ")).isEqualTo("okinawa");
  }

  @Test
  void 소문자로_바꿔_키가_20자를_넘으면_모르는_여행지로_보고_부르지도_저장하지도_않는다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");
    String destination = "\u0130".repeat(20); // 'İ'는 소문자로 바꾸면 두 글자가 된다

    TagLookup result =
        destinationTags.lookup(USER, destination, Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new None());
    assertThat(fake.calls()).isEmpty();
    assertThat(count()).isZero();
  }

  @Test
  void 캐시에_없으면_한_번_부르고_GENERATED로_저장한다() {
    fake.respondWith(
        "{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\",\"RAINY\",\"WATER\"]}");

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new Ready(List.of(HOT, RAINY, WATER), Origin.GENERATED));
    assertThat(fake.calls()).hasSize(1);
    FakeResponsesClient.Call call = fake.calls().getFirst();
    assertThat(call.request().input()).isEqualTo("목적지: 가상섬 / 국내·국제: 국제 / 출발 월: 6");
    assertThat(call.request().schemaName()).isEqualTo(TagPrompt.SCHEMA_NAME);
    assertThat(call.timeout()).isEqualTo(Attempt.FIRST.timeout());
    DestinationProfile saved =
        profiles
            .findById(
                new DestinationProfile.Key("가상섬", Route.INTERNATIONAL, 6, TagPrompt.TAG_VERSION))
            .orElseThrow();
    assertThat(saved.getSource()).isEqualTo(Source.GENERATED);
    assertThat(saved.getTags()).containsExactly(HOT, RAINY, WATER);
  }

  @Test
  void 캐시에_있으면_모델을_부르지_않는다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");
    destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);
    fake.reset();

    TagLookup result = destinationTags.lookup(USER, " 가상 섬", Route.INTERNATIONAL, 6, Attempt.RETRY);

    assertThat(result).isEqualTo(new Ready(List.of(HOT), Origin.CACHED));
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 미리_만든_SEEDED_행도_캐시로_쓴다() {
    jdbc.update(
        "INSERT INTO destination_profile VALUES ('virtualisle', 'INTERNATIONAL', 6, ?, true,"
            + " '{WATER}', 'SEEDED', DATE '2026-12-20', now())",
        TagPrompt.TAG_VERSION);

    TagLookup result =
        destinationTags.lookup(USER, "Virtual Isle", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new Ready(List.of(WATER), Origin.REVIEWED));
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 국내와_국제는_다른_키라_따로_부른다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");
    destinationTags.lookup(USER, "가상시", Route.DOMESTIC, 8, Attempt.FIRST);
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"RAINY\"]}");

    TagLookup result = destinationTags.lookup(USER, "가상시", Route.INTERNATIONAL, 8, Attempt.FIRST);

    assertThat(result).isEqualTo(new Ready(List.of(RAINY), Origin.GENERATED));
    assertThat(fake.calls()).hasSize(2);
    assertThat(fake.calls().get(1).request().input()).contains("국내·국제: 국제");
    assertThat(fake.calls().get(0).request().input()).contains("국내·국제: 국내");
    assertThat(count()).isEqualTo(2);
  }

  @Test
  void 출발_월이_다르면_다른_키다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");
    destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);
    destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 12, Attempt.FIRST);

    assertThat(fake.calls()).hasSize(2);
    assertThat(count()).isEqualTo(2);
  }

  @Test
  void 모르는_여행지도_실패가_아니라_저장하고_다시_부르지_않는다() {
    fake.respondWith("{\"known\":false,\"destinationTags\":[],\"monthTags\":[]}");

    TagLookup first = destinationTags.lookup(USER, "ㅁㄴㅇㄹ", Route.INTERNATIONAL, 6, Attempt.FIRST);
    TagLookup second = destinationTags.lookup(USER, "ㅁㄴㅇㄹ", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(first).isEqualTo(new None());
    assertThat(second).isEqualTo(first);
    assertThat(fake.calls()).hasSize(1);
    assertThat(count()).isEqualTo(1);
  }

  @Test
  void 모르는_여행지인데_태그를_주면_태그를_버린다() {
    fake.respondWith("{\"known\":false,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");

    TagLookup result = destinationTags.lookup(USER, "ㅁㄴㅇㄹ", Route.DOMESTIC, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new None());
  }

  @Test
  void 아는_곳이고_태그가_0개여도_저장한다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[]}");

    TagLookup result = destinationTags.lookup(USER, "가상도시", Route.DOMESTIC, 5, Attempt.FIRST);

    assertThat(result).isEqualTo(new None());
    assertThat(result.hasTags()).isFalse();
    assertThat(count()).isEqualTo(1);
  }

  @Test
  void 늘_붙는_태그와_달마다_태그를_합쳐_태그_순서대로_중복_없이_저장한다() {
    fake.respondWith(
        "{\"known\":true,\"destinationTags\":[\"SHOPPING\",\"TAP_WATER\",\"SHOPPING\"],"
            + "\"monthTags\":[\"WATER\",\"HOT\",\"WATER\"]}");

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result)
        .isEqualTo(new Ready(List.of(HOT, TAP_WATER, WATER, SHOPPING), Origin.GENERATED));
  }

  @Test
  void 같은_여행지의_다른_달_행이_있으면_늘_붙는_태그는_그_행_것을_쓴다() {
    seed("가상섬", 1, "GENERATED", "{COLD,TAP_WATER,DRIVE}");

    fake.respondWith("{\"known\":true,\"destinationTags\":[\"SHOPPING\"],\"monthTags\":[\"HOT\"]}");
    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new Ready(List.of(HOT, TAP_WATER, DRIVE), Origin.GENERATED));
    assertThat(fake.calls()).hasSize(1);
  }

  @Test
  void 다른_달_행이_여럿이면_SEEDED_행의_늘_붙는_태그를_쓴다() {
    seed("가상섬", 1, "GENERATED", "{SHOPPING}");
    seed("가상섬", 12, "SEEDED", "{DRIVE}");
    seed("가상섬", 3, "GENERATED", "{WALKING}");
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new Ready(List.of(HOT, DRIVE), Origin.GENERATED));
  }

  @Test
  void 다른_달_행이_아는_곳이면_모델이_모른다고_해도_늘_붙는_태그를_쓴다() {
    seed("가상섬", 1, "SEEDED", "{COLD,DRIVE}");
    fake.respondWith("{\"known\":false,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new Ready(List.of(DRIVE), Origin.GENERATED));
    assertThat(saved("가상섬", 6).isKnown()).isTrue();
  }

  @Test
  void 모르는_곳인_다른_달_행이나_다른_노선_다른_태그_버전의_행은_쓰지_않는다() {
    jdbc.update(
        "INSERT INTO destination_profile VALUES ('가상섬', 'INTERNATIONAL', 1, ?, false,"
            + " '{}', 'GENERATED', NULL, now())",
        TagPrompt.TAG_VERSION);
    jdbc.update(
        "INSERT INTO destination_profile VALUES ('가상섬', 'DOMESTIC', 2, ?, true,"
            + " '{DRIVE}', 'SEEDED', NULL, now())",
        TagPrompt.TAG_VERSION);
    jdbc.update(
        "INSERT INTO destination_profile VALUES ('가상섬', 'INTERNATIONAL', 3, ?, true,"
            + " '{WALKING}', 'SEEDED', NULL, now())",
        TagPrompt.TAG_VERSION - 1);
    fake.respondWith("{\"known\":true,\"destinationTags\":[\"SHOPPING\"],\"monthTags\":[\"HOT\"]}");

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(new Ready(List.of(HOT, SHOPPING), Origin.GENERATED));
  }

  @Test
  void 늘_붙는_칸에_달마다_태그가_오거나_그_반대면_PARSE_ERROR이고_저장하지_않는다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[\"HOT\"],\"monthTags\":[]}");
    assertThat(destinationTags.lookup(USER, "가상산", Route.INTERNATIONAL, 1, Attempt.FIRST))
        .isEqualTo(new Failed(ModelFailure.PARSE_ERROR));

    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"DRIVE\"]}");
    assertThat(destinationTags.lookup(USER, "가상산", Route.INTERNATIONAL, 1, Attempt.FIRST))
        .isEqualTo(new Failed(ModelFailure.PARSE_ERROR));

    assertThat(count()).isZero();
  }

  @ParameterizedTest
  @EnumSource(
      value = ModelFailure.class,
      names = {
        "OFF",
        "BUDGET",
        "DAILY_LIMIT",
        "REFUSAL",
        "INCOMPLETE",
        "PARSE_ERROR",
        "TOO_MANY_REQUESTS",
        "SERVER_ERROR",
        "TIMEOUT",
        "OTHER"
      })
  void 실패는_구분해_돌려주고_저장하지_않는다(ModelFailure failure) {
    if (failure == ModelFailure.OFF) {
      fake.setEnabled(false);
    } else {
      fake.failWith(failure);
    }

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);

    assertThat(result).isEqualTo(failure.isOff() ? new Off() : new Failed(failure));
    assertThat(count()).isZero();
  }

  @Test
  void 스키마에_없는_태그나_빠진_필드는_PARSE_ERROR이고_저장하지_않는다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"SNOW\"]}");
    assertThat(destinationTags.lookup(USER, "가상산", Route.INTERNATIONAL, 1, Attempt.FIRST))
        .isEqualTo(new Failed(ModelFailure.PARSE_ERROR));

    fake.respondWith("{\"known\":true}");
    assertThat(destinationTags.lookup(USER, "가상산", Route.INTERNATIONAL, 1, Attempt.FIRST))
        .isEqualTo(new Failed(ModelFailure.PARSE_ERROR));

    assertThat(count()).isZero();
  }

  @Test
  void 계정당_분당_횟수를_넘으면_RATE_LIMITED이고_저장하지_않는다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");
    for (int month = 1; month <= CallRateLimiter.LIMIT; month++) {
      destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, month, Attempt.FIRST);
    }

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 12, Attempt.FIRST);

    assertThat(result).isEqualTo(new Failed(ModelFailure.RATE_LIMITED));
    assertThat(count()).isEqualTo(CallRateLimiter.LIMIT);
  }

  @Test
  void 실패한_뒤_다시_부르면_새로_부른다() {
    fake.failWith(ModelFailure.TIMEOUT);
    destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST);
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");

    TagLookup result = destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.RETRY);

    assertThat(result).isEqualTo(new Ready(List.of(HOT), Origin.GENERATED));
    assertThat(fake.calls()).hasSize(2);
    assertThat(fake.calls().get(1).timeout()).isEqualTo(Attempt.RETRY.timeout());
  }

  @Test
  void 같은_키를_동시에_요청해도_한_행이고_둘_다_같은_태그를_받는다() throws Exception {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\",\"WATER\"]}");
    int requests = 4;
    // 모두 캐시를 놓치고 모델까지 간 뒤에 저장이 겹치게 한다
    fake.holdUntilCalls(requests);

    List<TagLookup> results =
        Concurrent.atOnce(
            java.util.stream.IntStream.range(0, requests)
                .<Callable<TagLookup>>mapToObj(
                    i ->
                        () ->
                            destinationTags.lookup(
                                100L + i, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST))
                .toList());

    assertThat(fake.calls()).hasSize(requests);
    assertThat(results).containsOnly(new Ready(List.of(HOT, WATER), Origin.GENERATED));
    assertThat(count()).isEqualTo(1);
  }

  @Test
  void 같은_여행지의_다른_달을_동시에_처음_만들어도_늘_붙는_태그가_같다() throws Exception {
    // 달마다 늘 붙는 태그를 다르게 답해, 저장이 겹치면 두 행이 달라지게 한다
    fake.respondBy(
        request ->
            request.input().endsWith("출발 월: 1")
                ? "{\"known\":true,\"destinationTags\":[\"SHOPPING\"],\"monthTags\":[\"COLD\"]}"
                : "{\"known\":true,\"destinationTags\":[\"DRIVE\"],\"monthTags\":[\"HOT\"]}");
    fake.holdUntilCalls(2);

    Concurrent.atOnce(
        List.<Callable<TagLookup>>of(
            () -> destinationTags.lookup(201L, "가상섬", Route.INTERNATIONAL, 1, Attempt.FIRST),
            () -> destinationTags.lookup(202L, "가상섬", Route.INTERNATIONAL, 2, Attempt.FIRST)));

    assertThat(fake.calls()).hasSize(2);
    List<PackingTag> january = destinationPart(saved("가상섬", 1));
    assertThat(january).hasSize(1);
    assertThat(destinationPart(saved("가상섬", 2))).isEqualTo(january);
  }

  @Test
  void 저장에서_진_쪽은_이미_저장된_행을_돌려받는다() {
    jdbc.update(
        "INSERT INTO destination_profile VALUES ('가상섬', 'INTERNATIONAL', 6, ?, true,"
            + " '{HOT}', 'SEEDED', DATE '2026-12-20', now())",
        TagPrompt.TAG_VERSION);
    DestinationProfile.Key key =
        new DestinationProfile.Key("가상섬", Route.INTERNATIONAL, 6, TagPrompt.TAG_VERSION);

    DestinationProfile kept =
        store.saveGenerated(key, new TagAnswer(true, List.of(), List.of(RAINY)));

    assertThat(kept.getTags()).containsExactly(HOT);
    assertThat(kept.getSource()).isEqualTo(Source.SEEDED);
    assertThat(count()).isEqualTo(1);
  }

  @Test
  void 트랜잭션_안에서는_모델을_부르지_않는다() {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\"]}");

    assertThatThrownBy(
            () ->
                tx.executeWithoutResult(
                    s ->
                        destinationTags.lookup(USER, "가상섬", Route.INTERNATIONAL, 6, Attempt.FIRST)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 지시문은_태그_24개와_숫자_기준을_담고_스키마는_두_칸으로_나눈_strict_enum이다() {
    for (PackingTag tag : PackingTag.values()) {
      if (CurrentTagSet.includes(tag.name())) {
        assertThat(TagPrompt.INSTRUCTIONS).contains(tag.name());
      }
    }
    // 설계 7장의 숫자 기준
    assertThat(TagPrompt.INSTRUCTIONS).contains("28℃", "5℃", "10℃", "7시간");
    assertThat(TagPrompt.TAG_VERSION).isEqualTo(3);
    assertThat(TagPrompt.SCHEMA).containsEntry("additionalProperties", false);
    assertThat(TagPrompt.SCHEMA.get("required"))
        .isEqualTo(List.of("known", "destinationTags", "monthTags"));
    assertThat(enumOf("destinationTags"))
        .containsExactlyInAnyOrder(
            "TAP_WATER",
            "LONG_FLIGHT",
            "DRESS_CODE",
            "URBAN_TRANSIT",
            "COASTAL",
            "ISLAND_HOPPING",
            "HIGHLAND",
            "DESERT",
            "WALKING",
            "SHOPPING",
            "THEME_PARK",
            "DRIVE",
            "HIKING",
            "CAMPING");
    assertThat(enumOf("monthTags"))
        .containsExactlyInAnyOrder(
            "HOT",
            "COLD",
            "RAINY",
            "TEMP_GAP",
            "STRONG_SUN",
            "DRY",
            "MOSQUITO",
            "DUST",
            "WATER",
            "SNOW_SPORT");
  }

  @SuppressWarnings("unchecked")
  private static List<String> enumOf(String property) {
    Map<String, Object> properties = (Map<String, Object>) TagPrompt.SCHEMA.get("properties");
    Map<String, Object> array = (Map<String, Object>) properties.get(property);
    Map<String, Object> items = (Map<String, Object>) array.get("items");
    return (List<String>) items.get("enum");
  }

  private void seed(String key, int month, String source, String tags) {
    jdbc.update(
        "INSERT INTO destination_profile VALUES (?, 'INTERNATIONAL', ?, ?, true, ?::varchar(20)[],"
            + " ?, NULL, now())",
        key,
        month,
        TagPrompt.TAG_VERSION,
        tags,
        source);
  }

  private static List<PackingTag> destinationPart(DestinationProfile profile) {
    return profile.getTags().stream().filter(TagPrompt.DESTINATION_TAGS::contains).toList();
  }

  private DestinationProfile saved(String key, int month) {
    return profiles
        .findById(
            new DestinationProfile.Key(key, Route.INTERNATIONAL, month, TagPrompt.TAG_VERSION))
        .orElseThrow();
  }

  private int count() {
    return jdbc.queryForObject("SELECT count(*)" + TEST_KEYS, Integer.class);
  }
}

package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.trip.domain.Route;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 검토한 여행지 태그 마이그레이션(BE #311). 30곳 × 12개월이 별칭 키마다 검토일과 함께 SEEDED로 들어가고, 그 여행지는 AI를 부르지 않는다
@IntegrationTest
class DestinationSeedMigrationTest {

  private static final String SCHEMA = "seed_upgrade";
  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_311_000);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

  /** 다음 해 6월: 오늘이 언제든 지난 날짜가 아니고 출발 월은 6이다. */
  private static final LocalDate JUNE = LocalDate.of(TODAY.getYear() + 1, 6, 10);

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired FakeResponsesClient fake;

  @BeforeEach
  void setUp() {
    fake.reset();
  }

  @AfterEach
  void dropSchema() {
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 마이그레이션_뒤_30곳_12개월이_별칭_키마다_검토한_태그와_검토일로_SEEDED에_있다() throws IOException {
    List<SeedDestination> destinations = destinations();

    assertThat(destinations).hasSize(30);
    assertSeeded(jdbc, destinations);
  }

  @Test
  void 같은_이름이라도_국내와_국제는_따로_찾는다() throws Exception {
    // 미리 만든 키는 모두 자기 노선에만 있다. 다른 노선으로 찾으면 캐시에 없어 AI를 부른다
    Map<String, Set<String>> routesByKey =
        jdbc
            .queryForList(
                "select destination_key, route from destination_profile where source = 'SEEDED'")
            .stream()
            .collect(
                Collectors.groupingBy(
                    row -> (String) row.get("destination_key"),
                    Collectors.mapping(row -> (String) row.get("route"), Collectors.toSet())));
    for (SeedDestination destination : destinations()) {
      for (String key : destination.keys()) {
        assertThat(routesByKey.get(key)).as(key).containsExactly(destination.route().name());
      }
    }
    jdbc.update(
        "delete from destination_profile where source = 'GENERATED' and destination_key = '제주'"
            + " and route = 'INTERNATIONAL'");
    fake.respondWith("{\"known\":false,\"tags\":[]}");

    suggest(body("제주", "INTERNATIONAL")).andExpect(status().isOk());

    assertThat(fake.calls()).hasSize(1);
  }

  @Test
  void 미리_만든_여행지는_대표_이름과_별칭_모두_AI를_부르지_않고_READY를_준다() throws Exception {
    for (String destination : List.of("제주", "jeju", "오키나와", "Naha")) {
      suggest(
              body(
                  destination,
                  "제주".equals(destination) || "jeju".equals(destination)
                      ? "DOMESTIC"
                      : "INTERNATIONAL"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.status").value("READY"));
    }

    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 같은_키의_GENERATED_행이_먼저_있어도_검토한_SEEDED_행으로_덮는다() throws IOException {
    JdbcTemplate upgrade = new JdbcTemplate(schema());
    flyway(upgrade.getDataSource(), "13").migrate();
    upgrade.update(
        """
        insert into destination_profile
            (destination_key, route, start_month, tag_version, known, tags, source, reviewed_at, created_at)
        values ('제주', 'DOMESTIC', 6, ?, false, '{}', 'GENERATED', null, now()),
               ('jeju', 'DOMESTIC', 1, ?, true, '{HOT}', 'GENERATED', null, now()),
               ('가상섬', 'INTERNATIONAL', 1, ?, true, '{HOT}', 'GENERATED', null, now())
        """,
        TagPrompt.TAG_VERSION,
        TagPrompt.TAG_VERSION,
        TagPrompt.TAG_VERSION);

    flyway(upgrade.getDataSource(), "latest").migrate();

    assertSeeded(upgrade, destinations());
    // 미리 만든 여행지가 아닌 실시간 캐시는 그대로 둔다
    assertThat(
            upgrade.queryForObject(
                "select source from destination_profile where destination_key = '가상섬'",
                String.class))
        .isEqualTo("GENERATED");
  }

  /** 미리 만든 키의 행이 태그 JSON·검토일 파일과 칸마다 같다. */
  private static void assertSeeded(JdbcTemplate db, List<SeedDestination> destinations)
      throws IOException {
    List<SeedCell> cells =
        SeedOutputs.readJson(Files.readString(DestinationSeedRun.CELLS)).stream()
            .filter(SeedCell::ok)
            .toList();
    Map<String, LocalDate> reviews =
        SeedOutputs.readReviews(Files.readString(DestinationSeedRun.REVIEWS));
    Set<String> expected = new HashSet<>();
    for (SeedDestination destination : destinations) {
      for (SeedCell cell : cells) {
        if (!cell.name().equals(destination.name()) || cell.route() != destination.route()) {
          continue;
        }
        for (String key : destination.keys()) {
          expected.add(
              row(
                  key,
                  destination.route(),
                  cell.month(),
                  cell.known(),
                  cell.tags().stream().sorted().map(Enum::name).toList(),
                  reviews.get(destination.name())));
        }
      }
    }
    Set<String> keys =
        destinations.stream().flatMap(d -> d.keys().stream()).collect(Collectors.toSet());
    Set<String> actual =
        db
            .queryForList(
                "select * from destination_profile where tag_version = ? and source = 'SEEDED'",
                TagPrompt.TAG_VERSION)
            .stream()
            .filter(r -> keys.contains((String) r.get("destination_key")))
            .map(
                r ->
                    row(
                        (String) r.get("destination_key"),
                        Route.valueOf((String) r.get("route")),
                        ((Number) r.get("start_month")).intValue(),
                        (Boolean) r.get("known"),
                        Arrays.asList((String[]) array(r.get("tags"))),
                        r.get("reviewed_at") == null
                            ? null
                            : ((java.sql.Date) r.get("reviewed_at")).toLocalDate()))
            .collect(Collectors.toSet());

    assertThat(expected).hasSize(1_116).doesNotContainNull();
    assertThat(expected).allMatch(r -> !r.endsWith("null"), "검토일이 모두 있다");
    assertThat(actual).isEqualTo(expected);
    assertThat(
            db.queryForObject(
                "select count(*) from destination_profile where source = 'SEEDED'"
                    + " and reviewed_at is null",
                Long.class))
        .isZero();
  }

  private static Object array(Object value) {
    try {
      return ((java.sql.Array) value).getArray();
    } catch (java.sql.SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String row(
      String key, Route route, int month, boolean known, List<String> tags, LocalDate reviewedAt) {
    return "%s/%s/%d/%s/%s/%s".formatted(key, route, month, known, tags, reviewedAt);
  }

  private static List<SeedDestination> destinations() throws IOException {
    return SeedDestinations.parse(Files.readString(SeedDestinations.DOCUMENT));
  }

  private DataSource schema() {
    HikariDataSource app = (HikariDataSource) dataSource;
    return new DriverManagerDataSource(
        app.getJdbcUrl() + (app.getJdbcUrl().contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA,
        app.getUsername(),
        app.getPassword());
  }

  private static Flyway flyway(DataSource upgrade, String target) {
    return Flyway.configure()
        .dataSource(upgrade)
        .schemas(SCHEMA)
        .locations("classpath:db/migration")
        .target(target)
        .load();
  }

  private ResultActions suggest(String body) throws Exception {
    Cookie session = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
    return mvc.perform(
        post("/packing-suggestions")
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static String body(String destination, String route) {
    return "{\"destination\":\"%s\",\"route\":\"%s\",\"startDate\":\"%s\",\"endDate\":\"%s\"}"
        .formatted(destination, route, JUNE, JUNE.plusDays(3));
  }
}

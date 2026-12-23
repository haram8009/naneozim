package com.naneozim.withdrawal;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 탈퇴 테스트의 합성 사용자와 여행방. 모두 실제 API로 만든다. */
final class WithdrawalScene {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(4_700_000_000L);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);

  private final MockMvc mvc;
  private final JdbcTemplate jdbc;

  WithdrawalScene(MockMvc mvc, JdbcTemplate jdbc) {
    this.mvc = mvc;
    this.jdbc = jdbc;
  }

  record Person(long kakaoId, long userId, Cookie session) {}

  Person person() throws Exception {
    return login(KAKAO_IDS.incrementAndGet());
  }

  Person login(long kakaoId) throws Exception {
    Cookie session = Sessions.login(mvc, kakaoId);
    long userId =
        jdbc.queryForObject("select id from app_user where kakao_user_id = ?", Long.class, kakaoId);
    return new Person(kakaoId, userId, session);
  }

  /** 로그인한 계정이 곧바로 지워질 수 있어 계정 번호를 다시 찾지 않는다. */
  Person loginDuringWithdrawal(Person who) throws Exception {
    return new Person(who.kakaoId(), who.userId(), Sessions.login(mvc, who.kakaoId()));
  }

  MockHttpServletResponse withdraw(Person who) throws Exception {
    return mvc.perform(delete("/me").cookie(who.session()).with(csrf())).andReturn().getResponse();
  }

  MockHttpServletResponse get(Person who, String path) throws Exception {
    return mvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path)
                .cookie(who.session()))
        .andReturn()
        .getResponse();
  }

  MockHttpServletResponse send(Person who, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mvc.perform(
            request
                .cookie(who.session())
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andReturn()
        .getResponse();
  }

  MockHttpServletResponse createTrip(Person host, String name) throws Exception {
    return send(
        host,
        post("/trips"),
        """
        {"destination":"제주","route":"DOMESTIC","startDate":"%s","endDate":"%s","hostName":"%s"}
        """
            .formatted(START, START.plusDays(2), name));
  }

  /** 방을 만들고 내부 ID를 준다. */
  long trip(Person host, String name) throws Exception {
    return TripFixtures.adopt(jdbc, JsonPath.read(ok(createTrip(host, name)), "$.tripId"));
  }

  MockHttpServletResponse joinTrip(Person who, long trip, String name) throws Exception {
    String token =
        jdbc.queryForObject("select token from invite where trip_id = ?", String.class, trip);
    return send(who, post("/invites/{token}/join", token), "{\"name\":\"" + name + "\"}");
  }

  /** 참여하고 멤버 ID를 준다. */
  long join(Person who, long trip, String name) throws Exception {
    return id(joinTrip(who, trip, name), "$.memberId");
  }

  MockHttpServletResponse leave(Person who, long trip) throws Exception {
    return send(who, post("/trips/{t}/me/leave", publicId(trip)), "{\"nextHostMemberId\":null}");
  }

  MockHttpServletResponse transferHost(Person host, long trip, long memberId) throws Exception {
    return send(host, put("/trips/{t}/host", publicId(trip)), "{\"memberId\":" + memberId + "}");
  }

  MockHttpServletResponse addItem(Person who, long trip, String body) throws Exception {
    return send(who, post("/trips/{t}/items", publicId(trip)), body);
  }

  MockHttpServletResponse addPersonal(Person who, long trip, String name) throws Exception {
    return addItem(
        who, trip, "{\"category\":\"PERSONAL\",\"name\":\"" + name + "\",\"visible\":true}");
  }

  long shared(Person who, long trip, String name, long assignee) throws Exception {
    return id(
        addItem(
            who,
            trip,
            "{\"category\":\"SHARED\",\"name\":\"%s\",\"needsPurchase\":true,\"assigneeMemberId\":%d}"
                .formatted(name, assignee)),
        "$.id");
  }

  MockHttpServletResponse check(Person who, long trip, long item) throws Exception {
    return send(
        who,
        post("/trips/{t}/items/{i}/check", publicId(trip), item),
        "{\"checked\":true,\"version\":" + version(item) + "}");
  }

  MockHttpServletResponse saveBaggage(Person who, long trip) throws Exception {
    return send(
        who,
        put("/trips/{t}/me/baggage", publicId(trip)),
        "{\"noFlight\":false,\"cabinAllowanceG\":10000,\"checkedAllowanceG\":15000}");
  }

  MockHttpServletResponse feedback(Person who) throws Exception {
    return send(
        who,
        post("/feedback"),
        "{\"category\":\"BUG\",\"text\":\"합성 의견\",\"screen\":\"/trips\",\"version\":\"dev\"}");
  }

  MockHttpServletResponse saveFavorite(Person who) throws Exception {
    return send(
        who, post("/me/favorite-items"), "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"합성 머그\"}]}");
  }

  MockHttpServletResponse spend(Person who, long trip, long won, long payer, long... shares)
      throws Exception {
    return send(
        who,
        post("/trips/{t}/expenses", publicId(trip)),
        "{\"title\":\"숙소\",\"amountWon\":%d,\"payerMemberId\":%d,\"shareMemberIds\":%s}"
            .formatted(won, payer, Arrays.toString(shares)));
  }

  /** 공용 짐을 '샀어요'로 등록한다(구매 지출). */
  MockHttpServletResponse buy(Person who, long trip, long item, long payer, long... shares)
      throws Exception {
    return send(
        who,
        post("/trips/{t}/expenses", publicId(trip)),
        """
        {"title":"구매","amountWon":30000,"payerMemberId":%d,"shareMemberIds":%s,
         "itemId":%d,"itemVersion":%d}
        """
            .formatted(payer, Arrays.toString(shares), item, version(item)));
  }

  long memberId(Person who, long trip) {
    return jdbc.queryForObject(
        "select id from member where trip_id = ? and user_id = ?", Long.class, trip, who.userId());
  }

  Long host(long trip) {
    return jdbc.queryForObject("select host_member_id from trip where id = ?", Long.class, trip);
  }

  boolean closed(long trip) {
    return jdbc.queryForObject(
        "select closed_at is not null from trip where id = ?", Boolean.class, trip);
  }

  /** 겹쳐 보낸 요청에서는 짐이 이미 지워졌을 수 있다. 그때는 0이고 서버는 404로 답한다. */
  long version(long item) {
    return jdbc.queryForList("select version from item where id = ?", Long.class, item).stream()
        .findFirst()
        .orElse(0L);
  }

  long count(String sql, Object... args) {
    return jdbc.queryForObject("select count(*) from " + sql, Long.class, args);
  }

  /**
   * 이 방들의 모든 행. 마지막 로그인 시각만 뺀다. 두 번 찍어 같으면 아무것도 바뀌지 않은 것이다. except의 멤버에 딸린 행은 담지 않아, 다른 사람의 기록만 비교할
   * 때도 쓴다.
   */
  Map<String, String> snapshot(List<Person> people, List<Long> trips, List<Long> except) {
    String in = ids(trips);
    String not = ids(except);
    String users = ids(people.stream().map(Person::userId).toList());
    String principals =
        people.stream()
            .map(p -> "'LoginUser[userId=" + p.userId() + "]'")
            .collect(Collectors.joining(","));
    Map<String, String> queries = new LinkedHashMap<>();
    queries.put("trip", "select * from trip where id in (" + in + ")");
    queries.put(
        "member", "select * from member where trip_id in (" + in + ") and id not in (" + not + ")");
    queries.put(
        "item",
        "select * from item where trip_id in (%s) and coalesce(owner_member_id, 0) not in (%s)"
            .formatted(in, not));
    queries.put(
        "required_item_state",
        "select * from required_item_state where trip_id in (%s) and member_id not in (%s)"
            .formatted(in, not));
    queries.put(
        "member_baggage",
        """
        select b.* from member_baggage b join member m on m.id = b.member_id
        where m.trip_id in (%s) and m.id not in (%s)
        """
            .formatted(in, not));
    queries.put("invite", "select * from invite where trip_id in (" + in + ")");
    queries.put("expense", "select * from expense where trip_id in (" + in + ")");
    queries.put("expense_share", "select * from expense_share where trip_id in (" + in + ")");
    queries.put("app_user", "select * from app_user where id in (" + users + ")");
    queries.put("feedback", "select * from feedback where user_id in (" + users + ")");
    queries.put("favorite_item", "select * from favorite_item where user_id in (" + users + ")");
    queries.put(
        "spring_session",
        "select primary_id, session_id, principal_name from spring_session where principal_name in ("
            + principals
            + ")");
    Map<String, String> rows = new LinkedHashMap<>();
    queries.forEach(
        (table, sql) ->
            rows.put(
                table,
                jdbc.queryForObject(
                    "select coalesce(string_agg(r::text, chr(10) order by r::text), '') from ("
                        + sql
                        + ") r",
                    String.class)));
    return rows;
  }

  private static String ids(List<Long> ids) {
    return ids.isEmpty()
        ? "-1"
        : ids.stream().map(String::valueOf).collect(Collectors.joining(","));
  }

  static String ok(MockHttpServletResponse response) throws Exception {
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    assertThat(response.getStatus()).as(body).isBetween(200, 299);
    return body;
  }

  static long id(MockHttpServletResponse response, String path) throws Exception {
    return ((Number) JsonPath.read(ok(response), path)).longValue();
  }
}

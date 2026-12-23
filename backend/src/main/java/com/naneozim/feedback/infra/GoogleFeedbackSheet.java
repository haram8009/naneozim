package com.naneozim.feedback.infra;

import com.naneozim.feedback.application.SheetExport;
import com.naneozim.feedback.application.SheetExport.Entry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Feedback 탭 한 곳에만 쓴다. 인증 정보와 외부 응답을 예외에 담지 않는다. */
final class GoogleFeedbackSheet implements SheetExport.Sheet {
  private static final List<String> HEADER =
      List.of("의견 ID", "대표 ID", "분류", "검토 요약", "심각도 제안", "상태", "담당", "버전", "승인 이슈 링크");
  private final RestClient client;
  private final String spreadsheetId;
  private final String url;
  private final String accessToken;

  GoogleFeedbackSheet(String spreadsheetId, String accessToken, RestClient client) {
    if (!spreadsheetId.matches("[A-Za-z0-9_-]+") || accessToken.isBlank()) {
      throw new IllegalArgumentException("의견 시트 설정을 확인하세요.");
    }
    this.client = client;
    this.spreadsheetId = spreadsheetId;
    this.url = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId + "/values:";
    this.accessToken = accessToken;
  }

  static RestClient http() {
    Duration timeout = Duration.ofSeconds(5);
    var factory =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout).build());
    factory.setReadTimeout(timeout);
    return RestClient.builder().requestFactory(factory).build();
  }

  @Override
  public Optional<Entry> read(long row) {
    String range = "Feedback!A" + row + ":I" + row;
    // 수식의 계산 결과를 저장된 ID나 요약으로 오인하지 않도록 수식 자체를 읽는다.
    var result =
        send(
            client
                .get()
                .uri(
                    url
                        + "batchGet?ranges=Feedback!A1:I1&ranges="
                        + range
                        + "&valueRenderOption=FORMULA"),
            ReadResult.class);
    var ranges = result.valueRanges();
    if (!spreadsheetId.equals(result.spreadsheetId())
        || ranges == null
        || ranges.size() != 2
        || ranges.contains(null)
        || !"Feedback!A1:I1".equals(ranges.getFirst().range())
        || !List.of(HEADER).equals(ranges.getFirst().values())
        || !range.equals(ranges.getLast().range())) {
      throw invalid();
    }
    var values = ranges.getLast().values();
    if (values == null || values.isEmpty()) {
      return Optional.empty();
    }
    if (values.size() != 1 || values.getFirst() == null) throw invalid();
    var cells = values.getFirst();
    if (cells.size() < 4
        || !Long.toString(row - 1).equals(cells.getFirst())
        || !(cells.get(3) instanceof String summary)
        || summary.isBlank()) {
      throw invalid();
    }
    return Optional.of(new Entry(row - 1, summary));
  }

  @Override
  public void writeRaw(long row, Entry entry) {
    if (row < 2 || entry.id() != row - 1) throw invalid();
    var body =
        new Update(
            "RAW",
            List.of(
                new Cell("Feedback!A" + row, List.of(List.of(Long.toString(entry.id())))),
                new Cell("Feedback!D" + row, List.of(List.of(entry.summary())))));
    var result =
        send(
            client
                .post()
                .uri(url + "batchUpdate")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body),
            WriteResult.class);
    if (!spreadsheetId.equals(result.spreadsheetId()) || result.totalUpdatedCells() != 2)
      throw invalid();
  }

  private <T> T send(RestClient.RequestHeadersSpec<?> request, Class<T> type) {
    try {
      var result = request.headers(h -> h.setBearerAuth(accessToken)).retrieve().toEntity(type);
      if (result.getStatusCode().is2xxSuccessful() && result.hasBody()) return result.getBody();
    } catch (RestClientException | IllegalArgumentException ignored) {
      // 오류 본문에는 승인 요약이나 인증 정보가 포함될 수 있다.
    }
    throw invalid();
  }

  private static IllegalStateException invalid() {
    return new IllegalStateException("의견 시트를 확인할 수 없습니다.");
  }

  private record ReadResult(String spreadsheetId, List<Range> valueRanges) {}

  private record Range(String range, List<List<Object>> values) {}

  private record Cell(String range, List<List<String>> values) {}

  private record Update(String valueInputOption, List<Cell> data) {}

  private record WriteResult(String spreadsheetId, int totalUpdatedCells) {}
}

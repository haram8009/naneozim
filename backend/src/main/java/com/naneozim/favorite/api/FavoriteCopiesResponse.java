package com.naneozim.favorite.api;

import com.naneozim.common.error.ErrorCode;
import com.naneozim.favorite.application.FavoriteCopies.Result;
import com.naneozim.item.application.SaveCarriage;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** openapi FavoriteCopiesResponse. */
public record FavoriteCopiesResponse(List<FavoriteCopyResult> rows) {

  public enum Outcome {
    CREATED,
    REJECTED,
    FAILED,
    SKIPPED
  }

  /** openapi FavoriteCopyResult. */
  public record FavoriteCopyResult(
      String clientRowId, Outcome result, Long itemId, ErrorCode code, List<String> findings) {}

  /** 저장이 커밋된 뒤 부른다. 사유는 지금 짐으로 한 번에 다시 본다. */
  public static FavoriteCopiesResponse of(
      long tripId, long userId, List<Result> results, SaveCarriage carriage) {
    List<Long> created =
        results.stream().map(r -> r.copied().itemId()).filter(Objects::nonNull).toList();
    Map<Long, List<String>> findings =
        created.isEmpty() ? Map.of() : carriage.findings(tripId, userId, created);
    return new FavoriteCopiesResponse(results.stream().map(r -> row(r, findings)).toList());
  }

  private static FavoriteCopyResult row(Result result, Map<Long, List<String>> findings) {
    Long itemId = result.copied().itemId();
    ErrorCode rejected = result.copied().rejected();
    if (itemId == null) {
      Outcome outcome =
          rejected != null
              ? Outcome.REJECTED
              : result.copied().replayed() ? Outcome.SKIPPED : Outcome.FAILED;
      return new FavoriteCopyResult(result.clientRowId(), outcome, null, rejected, null);
    }
    return new FavoriteCopyResult(
        result.clientRowId(), Outcome.CREATED, itemId, null, findings.get(itemId));
  }
}

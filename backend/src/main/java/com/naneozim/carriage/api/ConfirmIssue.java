package com.naneozim.carriage.api;

import com.naneozim.carriage.application.MyBagCheck.Issue;
import com.naneozim.carriage.application.MyBagCheck.IssueType;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/** openapi ConfirmIssue. 확정을 막는 것과 확인할 짐 시트의 경고. */
public record ConfirmIssue(IssueType type, Long itemId) {

  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

  public static List<ConfirmIssue> of(List<Issue> issues) {
    return issues.stream().map(i -> new ConfirmIssue(i.type(), i.itemId())).toList();
  }

  /** 확정 시각은 Asia/Seoul 오프셋으로 준다. */
  public static OffsetDateTime time(OffsetDateTime time) {
    return time == null ? null : time.atZoneSameInstant(SEOUL).toOffsetDateTime();
  }
}

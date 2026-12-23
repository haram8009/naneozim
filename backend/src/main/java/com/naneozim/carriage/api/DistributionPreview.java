package com.naneozim.carriage.api;

import com.naneozim.item.domain.ItemLocation;
import java.time.OffsetDateTime;
import java.util.*;

public record DistributionPreview(
    String status,
    UUID previewId,
    OffsetDateTime expiresAt,
    List<Placement> assignments,
    List<Total> totals,
    Over overG,
    List<Map<String, Object>> blockers,
    List<Excluded> excluded,
    List<String> myWarnings) {
  public record Placement(long itemId, long memberId, ItemLocation location) {}

  public record Total(
      long memberId, long beforeG, long afterG, BagSummary bagBefore, BagSummary bagAfter) {}

  public record BagSummary(int cabinTotalG, int checkedTotalG, int cabinOverG, int checkedOverG) {
    public long overG() {
      return (long) cabinOverG + checkedOverG;
    }
  }

  public record Over(long before, long after) {}

  public record Excluded(long itemId, String reason) {}
}

package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.util.List;

/**
 * 미리 만들기 한 칸(여행지 × 출발 월)의 결과. 성공하면 known과 tags, 실패하면 failure만 있다.
 *
 * @param name 여행지 대표 이름(SeedDestination.name)
 */
record SeedCell(
    String name,
    Route route,
    int month,
    Boolean known,
    List<PackingTag> tags,
    ModelFailure failure) {

  SeedCell {
    tags = tags == null ? null : List.copyOf(tags);
  }

  static SeedCell found(String name, Route route, int month, boolean known, List<PackingTag> tags) {
    return new SeedCell(name, route, month, known, tags, null);
  }

  static SeedCell failed(String name, Route route, int month, ModelFailure failure) {
    return new SeedCell(name, route, month, null, null, failure);
  }

  boolean ok() {
    return failure == null;
  }

  boolean isAt(SeedDestination destination, int month) {
    return name.equals(destination.name()) && route == destination.route() && this.month == month;
  }
}

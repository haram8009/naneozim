package com.naneozim.recommendation.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.recommendation.application.TagLookup.Ready;
import com.naneozim.recommendation.domain.RecommendationStatus;
import com.naneozim.recommendation.domain.TripRecommendation;
import com.naneozim.recommendation.domain.TripRecommendationRepository;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 처음 짐 고르기(api.md 처음 짐 고르기, 작업표 T10·T11). 방 만들기는 같은 목적지·노선·출발 월의 제안을 저장된 결과로만 다시 만들어 고른 품목을 검사하고 그
 * 방의 추천 상태를 남긴다. 멤버의 처음 개인 짐은 그 방에 남긴 추천으로 만든다. 모델을 부르지 않으므로 쓰기 트랜잭션 안에서 부른다.
 */
@Service
public class InitialPacking {

  private static final Set<ItemCategory> SHARED_REQUIRED =
      Set.of(ItemCategory.SHARED, ItemCategory.REQUIRED);
  private static final Set<ItemCategory> PERSONAL = Set.of(ItemCategory.PERSONAL);

  private final DestinationTags destinationTags;
  private final ModelCaller modelCaller;
  private final PackingCalculator calculator;
  private final TripRecommendationRepository recommendations;
  private final TripRepository trips;

  InitialPacking(
      DestinationTags destinationTags,
      ModelCaller modelCaller,
      PackingCalculator calculator,
      TripRecommendationRepository recommendations,
      TripRepository trips) {
    this.destinationTags = destinationTags;
    this.modelCaller = modelCaller;
    this.calculator = calculator;
    this.recommendations = recommendations;
    this.trips = trips;
  }

  /**
   * 다시 만든 제안. 방 만들기에서는 상태는 저장된 결과가 있으면 태그로 READY·NONE, 없으면 추천 기능이 꺼져 있을 때 OFF, 켜져 있을 때 SKIPPED다(제안이
   * 실패해 기본 짐으로 진행). 제안(T09)도 캐시를 먼저 보므로, 꺼져 있어도 저장된 결과가 있으면 READY로 같다.
   *
   * <p>처음 개인 짐에서는 그 방에 남긴 상태이고(행이 없으면 null), items는 고를 개인 짐이다.
   *
   * @param items 방 만들기에서는 제안과 같은 공용·필수 짐, 같은 순서
   */
  public record Replay(
      RecommendationStatus status, List<PackingTag> tags, List<SuggestedLine> items) {

    /** 고른 품목의 줄을 제안 순서로 준다. 같은 품목이 두 번 있으면 400(명세 uniqueItems), 제안에 없는 품목이 있으면 400(NT104). */
    public List<SuggestedLine> pick(List<Long> catalogItemIds) {
      Set<Long> chosen = new HashSet<>(catalogItemIds);
      if (chosen.size() != catalogItemIds.size()) {
        throw ApiException.of(ErrorCode.INVALID_INPUT);
      }
      List<SuggestedLine> picked =
          items.stream().filter(line -> chosen.contains(line.catalogItemId())).toList();
      if (picked.size() != chosen.size()) {
        throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "고를 수 없는 짐이 있어요. 다시 불러와 주세요.");
      }
      return picked;
    }
  }

  /** 입력 규칙(목적지, 날짜)은 부르는 쪽이 먼저 본다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Replay replay(String destination, Route route, LocalDate startDate, LocalDate endDate) {
    TagLookup lookup =
        destinationTags.stored(destination, route, startDate.getMonthValue()).orElse(null);
    RecommendationStatus status;
    List<PackingTag> tags = List.of();
    if (lookup instanceof Ready ready) {
      status = RecommendationStatus.READY;
      tags = ready.tags();
    } else if (lookup != null) {
      status = RecommendationStatus.NONE;
    } else {
      status = modelCaller.isEnabled() ? RecommendationStatus.SKIPPED : RecommendationStatus.OFF;
    }
    int nights = (int) ChronoUnit.DAYS.between(startDate, endDate);
    return new Replay(status, tags, calculator.calculate(route, nights, tags, SHARED_REQUIRED));
  }

  /** 그 방에서 쓴 추천 상태와 태그를 남긴다. 방 만들기 트랜잭션 안에서 부른다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(long tripId, Replay replay) {
    recommendations.save(
        replay.status() == RecommendationStatus.READY
            ? TripRecommendation.ready(tripId, replay.tags())
            : TripRecommendation.without(tripId, replay.status()));
  }

  /** 여행지가 바뀌어 맞지 않는 추천을 지운다. 그 뒤로 참여한 멤버는 기본 짐만 고른다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void forget(long tripId) {
    recommendations.deleteById(tripId);
  }

  /**
   * 그 방 멤버가 고를 처음 개인 짐(api.md GET /trips/{t}/me/initial-items). 추천 짐, 기본 짐 순서다. 방에 남긴 추천이 READY일 때만
   * 그 태그로 추천 짐을 더하고, 아니거나 남긴 추천이 없는 방(이 기능 전의 방, 옛 방 만들기)이면 기본 짐만이다. 모델은 부르지 않는다.
   */
  @Transactional(readOnly = true)
  public Replay personal(long tripId) {
    Trip trip = trips.findById(tripId).orElseThrow();
    TripRecommendation recommendation = recommendations.findById(tripId).orElse(null);
    RecommendationStatus status = recommendation == null ? null : recommendation.getStatus();
    List<PackingTag> tags =
        status == RecommendationStatus.READY ? recommendation.getTags() : List.of();
    int nights = (int) ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate());
    List<SuggestedLine> lines =
        calculator.calculate(trip.getRoute(), nights, tags, PERSONAL).stream()
            .sorted(Comparator.comparing(line -> !line.recommended()))
            .toList();
    return new Replay(status, tags, lines);
  }
}

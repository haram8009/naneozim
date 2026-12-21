package com.naneozim.recommendation.application;

import com.naneozim.item.domain.ItemCategory;
import com.naneozim.recommendation.application.TagLookup.Failed;
import com.naneozim.recommendation.application.TagLookup.None;
import com.naneozim.recommendation.application.TagLookup.Off;
import com.naneozim.recommendation.application.TagLookup.Ready;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.application.TripInputRules;
import com.naneozim.trip.domain.Route;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 처음 짐 고르기 제안(api.md 처음 짐 고르기, 작업표 T09). 방을 만들기 전에 기본 공용·필수 짐과 여행지 추천 공용·필수 짐을 준다. 추천을 만들지 못해도 실패로
 * 끝내지 않고 상태와 기본 짐을 준다.
 *
 * <p>모델 호출이 트랜잭션 밖이어야 하므로 이 서비스에는 트랜잭션을 두지 않는다. 계산만 읽기 트랜잭션이다.
 */
@Service
public class PackingSuggestions {

  private static final Set<ItemCategory> SHARED_REQUIRED =
      Set.of(ItemCategory.SHARED, ItemCategory.REQUIRED);

  private final DestinationTags destinationTags;
  private final PackingCalculator calculator;

  PackingSuggestions(DestinationTags destinationTags, PackingCalculator calculator) {
    this.destinationTags = destinationTags;
    this.calculator = calculator;
  }

  public record Suggestion(SuggestionStatus status, List<SuggestedLine> items) {}

  /**
   * 방 만들기와 같은 입력 규칙을 먼저 보고(어기면 400), 목적지·노선·출발 월로 태그를 찾아 계산한다.
   *
   * @param retry 다시 불러오기면 8초, 아니면 4초 기다린다
   */
  public Suggestion suggest(
      long userId,
      String destination,
      Route route,
      LocalDate startDate,
      LocalDate endDate,
      boolean retry) {
    String stripped = TripInputRules.destination(destination);
    TripInputRules.dates(startDate, endDate);

    TagLookup lookup =
        destinationTags.lookup(
            userId,
            stripped,
            route,
            startDate.getMonthValue(),
            retry ? Attempt.RETRY : Attempt.FIRST);
    SuggestionStatus status =
        switch (lookup) {
          case Ready ready -> SuggestionStatus.READY;
          case None none -> SuggestionStatus.NONE;
          case Off off -> SuggestionStatus.OFF;
          case Failed failed -> SuggestionStatus.FAILED;
        };
    List<PackingTag> tags = lookup instanceof Ready ready ? ready.tags() : List.of();
    int nights = (int) ChronoUnit.DAYS.between(startDate, endDate);
    return new Suggestion(status, calculator.calculate(route, nights, tags, SHARED_REQUIRED));
  }
}

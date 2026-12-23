package com.naneozim.onboarding.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.favorite.application.FavoriteCopies;
import com.naneozim.favorite.application.FavoriteCopies.Result;
import com.naneozim.favorite.application.FavoriteCopies.Row;
import com.naneozim.favorite.application.FavoriteSuggestions;
import com.naneozim.favorite.application.FavoriteSuggestions.Suggestion;
import com.naneozim.favorite.domain.FavoriteKey;
import com.naneozim.item.application.DefaultItemList;
import com.naneozim.item.application.DefaultItemList.ChosenPersonalItem;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.member.application.Membership;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.recommendation.application.InitialPacking;
import com.naneozim.recommendation.application.SuggestedLine;
import com.naneozim.trip.domain.TripRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 처음 개인 짐 고르기(S5, NT101~NT103, api.md GET·POST /trips/{t}/me/initial-items). 방에 남긴 추천으로 고를 짐을 만들고,
 * 고른 짐만 비공개·체크 안 된 개인 짐으로 만든다. AI는 부르지 않는다.
 */
@Service
public class InitialItemsChoice {

  /** 처음 고르기는 멤버마다 한 번이라 멱등키 대신 쓴다. */
  private static final String FIRST_CHOICE = "initial-items";

  private final Membership membership;
  private final TripRepository trips;
  private final MemberRepository members;
  private final InitialPacking initialPacking;
  private final DefaultItemList defaults;
  private final LoginAccounts accounts;
  private final FavoriteSuggestions suggestions;
  private final FavoriteCopies copies;

  InitialItemsChoice(
      Membership membership,
      TripRepository trips,
      MemberRepository members,
      InitialPacking initialPacking,
      DefaultItemList defaults,
      LoginAccounts accounts,
      FavoriteSuggestions suggestions,
      FavoriteCopies copies) {
    this.membership = membership;
    this.trips = trips;
    this.members = members;
    this.initialPacking = initialPacking;
    this.defaults = defaults;
    this.accounts = accounts;
    this.suggestions = suggestions;
    this.copies = copies;
  }

  /** 후보의 출처. 앞선 것이 같은 짐을 대신한다. */
  public enum Source {
    FAVORITE,
    SUGGESTED,
    DEFAULT
  }

  /** 중복을 뺀 후보 한 줄. favoriteId와 location은 FAVORITE가 아니면 null. */
  public record Candidate(
      Source source,
      Long favoriteId,
      Long catalogItemId,
      String name,
      int quantity,
      ItemLocation location,
      boolean carriageCaution,
      boolean alreadyAdded) {}

  /** pending이 false면 items는 비어 있고 candidates는 자주 챙기는 짐뿐이다. */
  public record Choices(boolean pending, List<SuggestedLine> items, List<Candidate> candidates) {}

  /** 멤버가 아니거나 나간 멤버면 404 TRIP_NOT_FOUND. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Choices get(long tripId, long userId) {
    long memberId = membership.requireMemberId(tripId, userId);
    if (members.hasChosenInitialItems(memberId)) {
      return new Choices(false, List.of(), candidates(userId, memberId, List.of()));
    }
    List<SuggestedLine> lines = initialPacking.personal(tripId).items();
    return new Choices(true, lines, candidates(userId, memberId, lines));
  }

  /** 자주 챙기는 짐 → 여행지 → 기본(lines의 순서). 같은 품목이거나 품목과 맞추지 못한 저장한 짐의 이름과 같으면 저장한 짐만 남긴다. */
  private List<Candidate> candidates(long userId, long memberId, List<SuggestedLine> lines) {
    List<Suggestion> saved = suggestions.list(userId, memberId);
    Set<String> keys =
        saved.stream()
            .map(s -> FavoriteKey.of(s.catalogItemId(), s.name()))
            .collect(Collectors.toSet());
    Set<Long> added = suggestions.addedCatalogItems(memberId);
    Stream<Candidate> favorites =
        saved.stream()
            .map(
                s ->
                    new Candidate(
                        Source.FAVORITE,
                        s.favoriteId(),
                        s.catalogItemId(),
                        s.name(),
                        s.quantity(),
                        s.location(),
                        s.restricted(),
                        s.alreadyAdded()));
    Stream<Candidate> rest =
        lines.stream()
            .filter(
                l ->
                    !keys.contains(FavoriteKey.of(l.catalogItemId(), l.name()))
                        && !keys.contains(FavoriteKey.of(null, l.name())))
            .map(
                l ->
                    new Candidate(
                        l.recommended() ? Source.SUGGESTED : Source.DEFAULT,
                        null,
                        l.catalogItemId(),
                        l.name(),
                        l.quantity(),
                        null,
                        l.carriageCaution(),
                        added.contains(l.catalogItemId())));
    return Stream.concat(favorites, rest).toList();
  }

  /**
   * 고른 짐만 내 개인 짐으로 만들고 고른 때를 적는다. 이미 골랐으면 아무것도 바꾸지 않는다. 고를 짐에 없는 품목이 있으면 400. 잠금 순서 trip → member →
   * item(backend/CLAUDE.md): 나가기가 trip을 먼저 잠그므로 같은 순서로 잠근다.
   *
   * <p>favorites(보내지 않았으면 null)는 만들지 못한 행이 있어도 나머지를 만들고 행별 결과를 준다(S28). 이미 골랐으면 처음 요청에서 만든 행의 결과만
   * 다시 준다. 저장 목록과 재전송 기록이 계정에 딸려 이때는 계정을 먼저 잠근다.
   */
  @Transactional
  public List<Result> choose(
      long tripId, long userId, List<Long> catalogItemIds, List<Long> manual, List<Row> favorites) {
    if (favorites != null) {
      accounts.lock(userId);
    }
    membership.requireMemberId(tripId, userId);
    trips.findForUpdate(tripId).orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    // 잠금을 기다리는 동안 나갔을 수 있어 잠근 뒤 다시 본다. 두 번 보내면 뒤 요청은 앞 요청의 커밋을 본다
    long memberId =
        members
            .lockActiveForUpdate(tripId, userId)
            .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    if (members.markInitialItemsChosen(memberId, Instant.now()) == 0) {
      return favorites == null ? List.of() : copies.previous(memberId, FIRST_CHOICE, favorites);
    }
    if (manual != null && !catalogItemIds.containsAll(manual)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    List<ChosenPersonalItem> chosen =
        initialPacking.personal(tripId).pick(catalogItemIds).stream()
            .map(
                line ->
                    new ChosenPersonalItem(
                        line.catalogItemId(),
                        line.quantity(),
                        line.recommended()
                            ? "SUGGESTED"
                            : manual != null && manual.contains(line.catalogItemId())
                                ? "DEFAULT_DIRECT"
                                : "DEFAULT_AUTO"))
            .toList();
    defaults.createChosenPersonal(tripId, memberId, chosen);
    return favorites == null
        ? List.of()
        : copies.copy(tripId, userId, memberId, FIRST_CHOICE, favorites);
  }
}

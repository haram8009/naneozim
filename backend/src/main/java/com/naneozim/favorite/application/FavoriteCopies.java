package com.naneozim.favorite.application;

import com.naneozim.common.security.LoginAccounts;
import com.naneozim.favorite.domain.FavoriteItem;
import com.naneozim.item.application.PersonalItemCopies;
import com.naneozim.item.application.PersonalItemCopies.Copied;
import com.naneozim.item.application.PersonalItemCopies.Copy;
import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.member.application.Membership;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 자주 챙기는 짐을 여행의 내 개인 짐으로 복사한다(S28 #451, F-02-07). 복사한 뒤에는 저장 목록과 이어지지 않는다. */
@Service
public class FavoriteCopies {

  private final LoginAccounts accounts;
  private final Membership membership;
  private final FavoriteItems favorites;
  private final PersonalItemCopies copies;

  FavoriteCopies(
      LoginAccounts accounts,
      Membership membership,
      FavoriteItems favorites,
      PersonalItemCopies copies) {
    this.accounts = accounts;
    this.membership = membership;
    this.favorites = favorites;
    this.copies = copies;
  }

  /** 고친 값. quantity와 conditions는 null이면 고치지 않는다. 위치는 null이 '정하지 않음'이라 보냈는지를 따로 받는다. */
  public record Edit(
      long favoriteId,
      Integer quantity,
      boolean changesLocation,
      ItemLocation location,
      ConditionValues conditions) {}

  public record Row(String clientRowId, Edit edit) {}

  public record Result(String clientRowId, Copied copied) {}

  /** 계정 → 여행방 → 멤버 순서로 잠근다. 저장 목록의 쓰기는 계정 행을 잠그므로 끝날 때까지 목록이 바뀌지 않는다. */
  @Transactional
  public List<Result> add(long tripId, long userId, UUID key, List<Row> rows) {
    accounts.lock(userId);
    long me = membership.requireMemberId(tripId, userId);
    copies.lock(tripId, me);
    return copy(tripId, userId, me, key.toString(), rows);
  }

  /** 보낸 순서대로 만든다. scope는 줄 ID가 겹치지 않는 범위다. 계정과 멤버 행을 잠근 뒤 부른다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<Result> copy(long tripId, long userId, long me, String scope, List<Row> rows) {
    List<Result> results = new ArrayList<>();
    for (Row row : rows) {
      UUID key = key(scope, row);
      results.add(
          new Result(
              row.clientRowId(),
              copies.add(tripId, userId, me, key, row.edit(), () -> copyOf(userId, row.edit()))));
    }
    if (results.stream().anyMatch(r -> r.copied().itemId() != null && !r.copied().replayed())) {
      copies.releaseConfirmation(me);
    }
    return results;
  }

  /** 만들지 않고, 같은 scope에서 이미 만든 행의 결과만 다시 준다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<Result> previous(long me, String scope, List<Row> rows) {
    return rows.stream()
        .map(row -> new Result(row.clientRowId(), copies.previous(me, key(scope, row), row.edit())))
        .toList();
  }

  private static UUID key(String scope, Row row) {
    return UUID.nameUUIDFromBytes(
        (scope + ":" + row.clientRowId()).getBytes(StandardCharsets.UTF_8));
  }

  private Copy copyOf(long userId, Edit edit) {
    FavoriteItem saved = favorites.find(userId, edit.favoriteId());
    return new Copy(
        saved.name(),
        saved.catalogItemId(),
        edit.quantity() != null ? edit.quantity() : saved.quantity(),
        saved.weightG(),
        saved.weightEstimated(),
        edit.changesLocation() ? edit.location() : saved.location(),
        edit.conditions());
  }
}

package com.naneozim.favorite.api;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginUser;
import com.naneozim.favorite.api.AddFavoriteItemsRequest.NewFavoriteItem;
import com.naneozim.favorite.api.AddFavoriteItemsResponse.Result;
import com.naneozim.favorite.application.FavoriteItems;
import com.naneozim.favorite.application.FavoriteItems.Saved;
import jakarta.validation.Valid;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 자주 챙기는 짐 관리(S28, F-02-08). 여행방과 관계없이 로그인한 계정의 것만 다룬다. */
@RestController
class FavoriteItemController {

  private final FavoriteItems favorites;

  FavoriteItemController(FavoriteItems favorites) {
    this.favorites = favorites;
  }

  @GetMapping("/me/favorite-items")
  FavoriteItemsResponse list(@AuthenticationPrincipal LoginUser user) {
    return new FavoriteItemsResponse(
        favorites.list(user.userId()).stream().map(FavoriteItemResponse::of).toList());
  }

  @PostMapping("/me/favorite-items")
  AddFavoriteItemsResponse add(
      @AuthenticationPrincipal LoginUser user, @Valid @RequestBody AddFavoriteItemsRequest body) {
    List<NewFavoriteItem> rows = body.rows();
    if (rows.stream().map(NewFavoriteItem::clientRowId).distinct().count() != rows.size()) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    List<Saved> saved =
        favorites.add(user.userId(), rows.stream().map(NewFavoriteItem::toNewFavorite).toList());
    return new AddFavoriteItemsResponse(
        IntStream.range(0, rows.size())
            .mapToObj(
                i ->
                    new AddFavoriteItemsResponse.Row(
                        rows.get(i).clientRowId(),
                        saved.get(i).created() ? Result.CREATED : Result.ALREADY_SAVED,
                        FavoriteItemResponse.of(saved.get(i).item())))
            .toList());
  }

  /** 409의 latest는 지금 저장된 값이다. */
  @PatchMapping("/me/favorite-items/{id}")
  FavoriteItemResponse update(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long id,
      @Valid @RequestBody UpdateFavoriteItemRequest body) {
    return FavoriteItemResponse.of(
        favorites.update(user.userId(), id, body.toChange(), FavoriteItemResponse::of));
  }

  @DeleteMapping("/me/favorite-items/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@AuthenticationPrincipal LoginUser user, @PathVariable long id) {
    favorites.delete(user.userId(), id);
  }
}

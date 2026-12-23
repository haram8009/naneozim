package com.naneozim.favorite.api;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.favorite.application.FavoriteCopies.Edit;
import com.naneozim.favorite.application.FavoriteCopies.Row;
import com.naneozim.item.api.ItemConditions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** openapi FavoriteCopyRow. location은 보내지 않으면 이 값 자체가 null이다. */
public record FavoriteCopyRow(
    @NotNull @Size(min = 1, max = 40) String clientRowId,
    @NotNull Long favoriteId,
    @Min(1) Integer quantity,
    LocationChange location,
    @Valid ItemConditions conditions) {

  /** 줄 ID가 겹치면 400. */
  public static List<Row> toRows(List<FavoriteCopyRow> rows) {
    if (rows.stream().map(FavoriteCopyRow::clientRowId).distinct().count() != rows.size()) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return rows.stream()
        .map(
            r ->
                new Row(
                    r.clientRowId,
                    new Edit(
                        r.favoriteId,
                        r.quantity,
                        r.location != null,
                        r.location == null ? null : r.location.location(),
                        ItemConditions.values(r.conditions))))
        .toList();
  }
}

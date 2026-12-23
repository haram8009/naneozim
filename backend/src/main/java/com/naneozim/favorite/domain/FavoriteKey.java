package com.naneozim.favorite.domain;

import com.naneozim.reference.domain.CatalogNames;

/** 한 계정에서 같은 짐인지 가르는 값. 품목이 있으면 품목, 없으면 정규화한 이름이다(favorite_item.identity_key). */
public final class FavoriteKey {

  private FavoriteKey() {}

  public static String of(Long catalogItemId, String name) {
    return catalogItemId != null ? "C:" + catalogItemId : "N:" + CatalogNames.normalize(name);
  }
}

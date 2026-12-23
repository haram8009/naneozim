package com.naneozim.favorite.domain;

import com.naneozim.reference.domain.CatalogNames;

/**
 * 한 계정에서 같은 짐인지 가르는 값. 품목이 있으면 품목, 없으면 정규화한 이름이다(favorite_item.identity_key).
 * 추천(ItemRecommendations)의 키와 같아야 저장한 짐을 다시 제안하지 않는다.
 */
public final class FavoriteKey {

  private FavoriteKey() {}

  public static String of(Long catalogItemId, String name) {
    return catalogItemId != null ? "c:" + catalogItemId : "n:" + CatalogNames.normalize(name);
  }
}

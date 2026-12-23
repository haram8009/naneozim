package com.naneozim.reference.api;

import com.naneozim.reference.application.Catalog;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CatalogSearchController {

  private final Catalog catalog;

  CatalogSearchController(Catalog catalog) {
    this.catalog = catalog;
  }

  /** 품목 사전 검색(S24). 여행에 참여하지 않아도 되고 외부 AI를 부르지 않는다. */
  @GetMapping("/catalog/items")
  CatalogSearchResponse search(@RequestParam String q) {
    return new CatalogSearchResponse(
        catalog.search(q).stream().map(CatalogSearchItem::from).toList());
  }
}

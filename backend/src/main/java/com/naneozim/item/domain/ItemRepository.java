package com.naneozim.item.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemRepository extends JpaRepository<Item, Long> {

  /** 경로의 방에 있는 짐만 찾는다(api.md 공통 멤버 확인). */
  Optional<Item> findByIdAndTripId(long id, long tripId);
}

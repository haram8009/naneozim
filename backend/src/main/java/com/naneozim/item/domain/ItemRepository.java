package com.naneozim.item.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ItemRepository extends JpaRepository<Item, Long> {

  /** 그 멤버가 볼 수 있는 짐: 경로의 방에 있고, 개인 짐이면 자기 것. 남의 개인 짐은 공개여도 없는 짐과 같다(api.md 없음과 권한 없음, NT16). */
  @Query(
      """
      select i from Item i
      where i.id = :id and i.tripId = :tripId
        and (type(i) <> PersonalItem or treat(i as PersonalItem).ownerMemberId = :viewerMemberId)
      """)
  Optional<Item> findVisible(long id, long tripId, long viewerMemberId);

  /** 방의 공용 짐. 늘 공개라 보는 사람과 관계없다. 만든 순서다. */
  @Query("select s from SharedItem s where s.tripId = :tripId order by s.id")
  List<SharedItem> findShared(long tripId);
}

package com.naneozim.member.domain;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MemberRepository extends JpaRepository<Member, Long> {

  /** 사용자가 나가지 않았고 닫히지 않은 방의 ID. 마지막으로 연 때가 늦은 순이고, 연 적이 없는 방은 뒤에 나중에 참여한 순으로 둔다(GET /me, S3). */
  @Query(
      """
      select m.tripId from Member m, Trip t
      where t.id = m.tripId
        and m.userId = :userId and m.leftAt is null and t.closedAt is null
      order by m.lastOpenedAt desc nulls last, m.joinedAt desc, m.id desc
      """)
  List<Long> findOpenTripIdsByLastOpened(long userId, Limit limit);
}

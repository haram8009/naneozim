package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.member.application.Membership;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 있는 짐을 고치기 전의 잠금(수정, 담당자 정하기, 체크). 부르는 쪽의 트랜잭션 안에서 쓴다. */
@Component
class ItemLocks {

  private final JdbcClient jdbc;
  private final Membership membership;

  ItemLocks(JdbcClient jdbc, Membership membership) {
    this.jdbc = jdbc;
    this.membership = membership;
  }

  /**
   * 짐 행을 잠근다. 동시에 온 요청은 앞 요청이 커밋한 뒤의 version을 본다. 공용 짐이면 부른 사람과 새 담당자(없으면 null)의 멤버 행을 나가기와 같은
   * 순서(member → item)로 먼저 잠그고, 그 사이 부른 사람이 나갔으면 없는 방과 같은 404다(#484). 둘을 ID 순서로 한 번에 잠가, 모든 멤버를 잠그는
   * 필수 짐 추가와 교착하지 않는다.
   *
   * <p>개인·필수 짐은 반대로 짐 행을 먼저 잠그고 부른 사람은 부르는 쪽이 이어서 잠근다(회원 탈퇴의 순서, #470). 분류는 바뀌지 않으므로 잠그기 전에 읽는다.
   */
  void lock(long tripId, long itemId, long me, Long assignee) {
    lock(tripId, itemId, me, assignee, false);
  }

  /**
   * 값이나 담당자를 고칠 때의 {@link #lock}. 공용 짐이면 확정을 다시 검사할 지금 담당자도 함께 잠근다(#659, #667). 잠그기 전에 읽은 담당자가 그 사이
   * 바뀌면 version도 올라 409가 되므로 다시 읽지 않는다.
   */
  void lockToChange(long tripId, long itemId, long me, Long assignee) {
    lock(tripId, itemId, me, assignee, true);
  }

  private void lock(long tripId, long itemId, long me, Long assignee, boolean withCurrent) {
    Optional<Target> target =
        jdbc.sql(
                "select category, assignee_member_id from item where id = :id and trip_id = :tripId")
            .param("id", itemId)
            .param("tripId", tripId)
            .query(
                (rs, i) ->
                    new Target(rs.getString(1), withCurrent ? rs.getObject(2, Long.class) : null))
            .optional();
    if (target.filter(t -> ItemCategory.SHARED.name().equals(t.category())).isPresent()) {
      List<Long> others =
          Stream.of(assignee, target.get().assignee()).filter(Objects::nonNull).toList();
      if (!membership.lockForPacking(tripId, me, others)) {
        throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
      }
    }
    // FOR NO KEY UPDATE는 값 행 INSERT의 FK 검사(KEY SHARE)를 막지 않는다
    jdbc.sql("select id from item where id = :id and trip_id = :tripId for no key update")
        .param("id", itemId)
        .param("tripId", tripId)
        .query(Long.class)
        .optional();
  }

  private record Target(String category, Long assignee) {}
}

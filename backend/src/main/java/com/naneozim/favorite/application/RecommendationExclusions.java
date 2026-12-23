package com.naneozim.favorite.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.favorite.domain.RecommendationExclusion;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 추천 제외 목록(S28 #451). 넣는 곳은 반복 추천의 '다시 추천하지 않기'(ItemRecommendations)와 저장 목록 삭제(FavoriteItems)다. 모든
 * 쿼리에 user_id를 넣어 남의 것은 없는 것과 같고, 쓰기는 계정 행을 먼저 잠근다.
 */
@Service
public class RecommendationExclusions {

  private final JdbcClient jdbc;
  private final LoginAccounts accounts;

  RecommendationExclusions(JdbcClient jdbc, LoginAccounts accounts) {
    this.jdbc = jdbc;
    this.accounts = accounts;
  }

  /** 최근에 뺀 것부터. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<RecommendationExclusion> list(long userId) {
    accounts.require(userId);
    return jdbc.sql(
            "select id, name from recommendation_exclusion where user_id = :user order by id desc")
        .param("user", userId)
        .query((rs, i) -> new RecommendationExclusion(rs.getLong("id"), rs.getString("name")))
        .list();
  }

  /** 저장 목록에는 넣지 않는다. 다음 추천 때 여행 수를 다시 세어 기준을 넘으면 추천한다. */
  @Transactional
  public void release(long userId, long id) {
    accounts.lockForUpdate(userId);
    int released =
        jdbc.sql("delete from recommendation_exclusion where id = :id and user_id = :user")
            .param("id", id)
            .param("user", userId)
            .update();
    if (released == 0) {
      throw ApiException.of(ErrorCode.ITEM_NOT_FOUND);
    }
  }
}

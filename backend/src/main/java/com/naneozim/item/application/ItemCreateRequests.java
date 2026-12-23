package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 짐 추가의 재전송 보호(S25, item_create_request). 키는 멤버마다 따로다. 짐과 같은 트랜잭션에서 기록하므로 실패한 요청은 같은 키로 다시 할 수 있다.
 * 부르는 쪽의 트랜잭션 안에서 쓴다.
 */
@Component
class ItemCreateRequests {

  private final JdbcClient jdbc;

  ItemCreateRequests(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private record Done(String hash, long itemId) {}

  /**
   * 처음 온 키면 잡고 비어 있는 값을, 이미 처리한 키면 그때 만든 짐 ID를 준다. 같은 키가 동시에 오면 앞 요청이 끝나기를 기다린다. 본문이 다르면 409
   * IDEMPOTENCY_KEY_REUSED. 계정 FK가 있어 계정을 먼저 잠근 뒤 부른다(LoginAccounts).
   */
  Optional<Long> claim(long memberId, long userId, UUID key, Record in) {
    String hash = hash(in);
    int claimed =
        jdbc.sql(
                """
                insert into item_create_request (member_id, user_id, idempotency_key, request_hash)
                values (:member, :user, :key, :hash) on conflict do nothing
                """)
            .param("member", memberId)
            .param("user", userId)
            .param("key", key)
            .param("hash", hash)
            .update();
    if (claimed == 1) {
      return Optional.empty();
    }
    Done done =
        jdbc.sql(
                """
                select request_hash, item_id from item_create_request
                where member_id = :member and idempotency_key = :key
                """)
            .param("member", memberId)
            .param("key", key)
            .query((rs, i) -> new Done(rs.getString(1), rs.getLong(2)))
            .single();
    if (!done.hash().equals(hash)) {
      throw ApiException.of(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }
    return Optional.of(done.itemId());
  }

  /** 이 키와 본문으로 이미 만든 짐. 처음 보는 키이거나 본문이 다르면 비어 있다. */
  Optional<Long> find(long memberId, UUID key, Record in) {
    return jdbc.sql(
            """
            select item_id from item_create_request
            where member_id = :member and idempotency_key = :key and request_hash = :hash
            """)
        .param("member", memberId)
        .param("key", key)
        .param("hash", hash(in))
        .query(Long.class)
        .optional();
  }

  void complete(long memberId, UUID key, long itemId) {
    jdbc.sql(
            """
            update item_create_request set item_id = :item
            where member_id = :member and idempotency_key = :key
            """)
        .param("item", itemId)
        .param("member", memberId)
        .param("key", key)
        .update();
  }

  /** 짐 이름을 그대로 남기지 않도록 해시만 둔다. */
  private static String hash(Record in) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256")
              .digest(in.toString().getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}

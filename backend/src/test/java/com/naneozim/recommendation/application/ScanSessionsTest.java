package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.*;

import com.naneozim.common.error.ApiException;
import com.naneozim.recommendation.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ScanSessionsTest {
  @Test
  void 분석한_사람과_방이_맞을_때만_커밋한_결과를_재사용한다() {
    var sessions = new ScanSessions(JsonMapper.builder().build());
    UUID id = sessions.open(1, 2, 3);
    var row =
        new ScanConfirmRequest.Row(
            "a", ScanConfirmRequest.Action.CHECK, 1L, 2L, null, null, null, null);
    var input = new ScanConfirmRequest(UUID.randomUUID(), id, List.of(row));
    var result = new ScanConfirmResponse(List.of(), false, false);
    assertThatThrownBy(() -> sessions.once(4, 2, 3, input, () -> result))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> sessions.once(1, 4, 3, input, () -> result))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> sessions.once(1, 2, 4, input, () -> result))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(
            () ->
                sessions.once(
                    1,
                    2,
                    3,
                    input,
                    () -> {
                      throw new IllegalStateException();
                    }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(sessions.once(1, 2, 3, input, () -> result)).isSameAs(result);
    assertThat(sessions.once(1, 2, 3, input, () -> fail("이미 반영함"))).isSameAs(result);
    var other = new ScanConfirmRequest(input.requestId(), sessions.open(1, 2, 3), List.of(row));
    assertThatThrownBy(() -> sessions.once(1, 2, 3, other, () -> result))
        .isInstanceOf(ApiException.class);
  }
}

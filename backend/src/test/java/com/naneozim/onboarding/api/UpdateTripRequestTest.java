package com.naneozim.onboarding.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;

class UpdateTripRequestTest {
  private final JsonMapper mapper = JsonMapper.builder().build();

  @Test
  void 여행명을_생략할_수_있지만_null로_지울_수는_없다() {
    assertThat(mapper.readValue("{}", CreateTripRequest.class).tripName()).isNull();
    assertThat(mapper.readValue("{}", UpdateTripRequest.class).tripName()).isNull();
    String body = "{\"tripName\":null}";
    assertThatThrownBy(() -> mapper.readValue(body, CreateTripRequest.class))
        .isInstanceOf(MismatchedInputException.class);
    assertThatThrownBy(() -> mapper.readValue(body, UpdateTripRequest.class))
        .isInstanceOf(MismatchedInputException.class);
  }

  @Test
  void 이미지_단독_요청은_허용하고_나머지_여행_정보가_불완전하면_거절한다() {
    assertThat(
            mapper.readValue("{\"coverId\":null}", UpdateTripRequest.class).isCompleteOrCoverOnly())
        .isTrue();
    assertThat(mapper.readValue("{}", UpdateTripRequest.class).isCompleteOrCoverOnly()).isFalse();
    assertThat(
            mapper
                .readValue("{\"destination\":\"서울\",\"coverId\":3}", UpdateTripRequest.class)
                .isCompleteOrCoverOnly())
        .isFalse();
  }

  @Test
  void 소수나_빈_문자열을_이미지_선택이나_해제로_처리하지_않는다() {
    for (String value : new String[] {"1.5", "\"\""}) {
      String body = "{\"coverId\":" + value + "}";
      assertThatThrownBy(() -> mapper.readValue(body, UpdateTripRequest.class))
          .isInstanceOf(MismatchedInputException.class);
    }
  }

  @Test
  void 여행_이미지_생략과_해제와_선택을_구분한다() {
    assertThat(mapper.readValue("{}", UpdateTripRequest.class).coverId()).isNull();
    assertThat(mapper.readValue("{\"coverId\":null}", UpdateTripRequest.class).coverId().value())
        .isNull();
    assertThat(mapper.readValue("{\"coverId\":20}", UpdateTripRequest.class).coverId().value())
        .isEqualTo(20);
  }
}

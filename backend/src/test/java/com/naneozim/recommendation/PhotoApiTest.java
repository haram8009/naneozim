package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.naneozim.support.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class PhotoApiTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;

  @Test
  void 한_장만_확인_후_전송하고_내_개인짐만_대조한다(CapturedOutput log) throws Exception {
    fake.reset();
    jdbc.update("delete from ai_month");
    var f = new TripFixtures(jdbc);
    long trip = f.trip(), kakao = 2457000000L;
    long user = f.user(kakao);
    long me = f.member(trip, user, "나", Instant.now());
    long other = f.member(trip, f.user(kakao + 1), "친구", Instant.now());
    var cookie = Sessions.login(mvc, kakao);
    for (long owner : new long[] {me, other})
      jdbc.update(
          """
          insert into item (trip_id,category,name,owner_member_id,quantity,weight_g,weight_estimated,location,visible,checked,version,created_at,updated_at)
          values (?,'PERSONAL','내 카메라',?,2,50,false,'CABIN',true,false,3,now(),now())
          """,
          trip,
          owner);
    var out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", out);
    var file = new MockMultipartFile("image", "private.png", "image/png", out.toByteArray());
    String path = "/trips/" + TripFixtures.publicId(trip) + "/items/recognize";
    var upload = multipart(path).file(file).cookie(cookie).with(csrf());
    mvc.perform(upload).andExpect(status().isBadRequest());
    var pair = multipart(path).file(file).file(file).param("confirmed", "true");
    mvc.perform(pair.cookie(cookie).with(csrf())).andExpect(status().isBadRequest());
    mvc.perform(upload.param("confirmed", "true"))
        .andExpect(jsonPath("$.unavailableReason").value("DECLINED"));
    jdbc.update(
        "insert into ai_preference(user_id,channel,enabled,notice_version) values (?,'PHOTO',true,1)",
        user);
    var invalid = new MockMultipartFile("image", "bad.jpg", "image/jpeg", new byte[5]);
    var bad = multipart(path).file(invalid).param("confirmed", "true");
    mvc.perform(bad.cookie(cookie).with(csrf())).andExpect(status().isBadRequest());
    assertThat(fake.calls()).isEmpty();
    fake.respondWith(
        """
          {"rows":[{"name":"내카메라","quantity":1,"uncertain":false}]}
          """);
    mvc.perform(upload)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].candidates.length()").value(1))
        .andExpect(jsonPath("$.rows[0].candidates[0].version").value(3))
        .andExpect(jsonPath("$.rows[0].uncertain").value(true));
    jdbc.update("update item set owner_member_id=?,quantity=1 where trip_id=?", me, trip);
    mvc.perform(upload)
        .andExpect(jsonPath("$.rows[0].candidates.length()").value(2))
        .andExpect(jsonPath("$.rows[0].uncertain").value(true));
    fake.respondWith(
        """
        {"rows":[{"name":"충전기","quantity":null,"uncertain":false}]}
        """);
    mvc.perform(upload).andExpect(jsonPath("$.rows[0].uncertain").value(true));
    assertThat(fake.calls()).hasSize(3);
    assertThat(fake.calls().getFirst().request().input())
        .startsWith("data:image/jpeg;base64,")
        .doesNotContain("내 카메라", "private.png");
    assertThat(log.getAll()).doesNotContain("data:image/jpeg;base64,", "내카메라");
    jdbc.update("delete from ai_month");
  }
}

package com.naneozim.recommendation.api;

import com.naneozim.common.error.*;
import com.naneozim.common.security.LoginUser;
import com.naneozim.recommendation.application.PhotoRecognition;
import jakarta.servlet.http.HttpServletRequest;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.*;

@RestController
record PhotoController(PhotoRecognition service) {
  @PostMapping("/trips/{tripId}/items/recognize")
  PhotoAnalysisResponse recognizeItems(
      @PathVariable long tripId,
      @AuthenticationPrincipal LoginUser user,
      HttpServletRequest request) {
    var form =
        org.springframework.web.util.WebUtils.getNativeRequest(
            request, MultipartHttpServletRequest.class);
    if (form == null
        || !Arrays.equals(form.getParameterValues("confirmed"), new String[] {"true"})
        || form.getMultiFileMap().size() != 1
        || form.getFiles("image").size() != 1) throw ApiException.of(ErrorCode.INVALID_INPUT);
    return service.recognize(tripId, user.userId(), photo(form.getFile("image")));
  }

  // 메타데이터와 원본 파일 이름을 버리고 픽셀만 다시 인코딩한다. ImageIO의 디스크 캐시도 쓰지 않는다.
  private static String photo(MultipartFile file) {
    if (file.getSize() > 5 * 1024 * 1024) throw ApiException.of(ErrorCode.INVALID_INPUT);
    try (var stream = file.getInputStream();
        var in = new MemoryCacheImageInputStream(stream)) {
      var readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) throw ApiException.of(ErrorCode.INVALID_INPUT);
      var reader = readers.next();
      try {
        String format = reader.getFormatName().toLowerCase(Locale.ROOT);
        if (!Set.of("jpeg", "png").contains(format)
            || !("image/" + format).equals(file.getContentType()))
          throw ApiException.of(ErrorCode.INVALID_INPUT);
        reader.setInput(in, true, true);
        int w = reader.getWidth(0), h = reader.getHeight(0);
        if (w <= 0 || h <= 0 || (long) w * h > 12_000_000)
          throw ApiException.of(ErrorCode.INVALID_INPUT);
        var options = reader.getDefaultReadParam();
        int sample = (Math.max(w, h) + 1599) / 1600;
        options.setSourceSubsampling(sample, sample, 0, 0);
        var image = reader.read(0, options);
        var rgb =
            new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = rgb.createGraphics();
        try {
          graphics.drawImage(image, 0, 0, null);
        } finally {
          graphics.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        try (var out = new MemoryCacheImageOutputStream(bytes)) {
          ImageIO.write(rgb, "jpeg", out);
        }
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
      } finally {
        reader.dispose();
      }
    } catch (IOException | IllegalArgumentException e) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
  }
}

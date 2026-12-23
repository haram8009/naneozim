package com.naneozim.withdrawal.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.common.security.SignOut;
import com.naneozim.withdrawal.application.Withdrawal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WithdrawalController {

  private final Withdrawal withdrawal;
  private final SignOut signOut;

  WithdrawalController(Withdrawal withdrawal, SignOut signOut) {
    this.withdrawal = withdrawal;
    this.signOut = signOut;
  }

  /** 회원 탈퇴. 되돌릴 수 없다. 성공했을 때만 이 브라우저의 세션도 끝낸다. */
  @DeleteMapping("/me")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void withdraw(@AuthenticationPrincipal LoginUser user, HttpServletRequest request) {
    withdrawal.withdraw(user.userId());
    signOut.end(request);
  }
}

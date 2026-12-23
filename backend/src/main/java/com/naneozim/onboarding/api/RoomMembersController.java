package com.naneozim.onboarding.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.member.application.MemberRename;
import com.naneozim.onboarding.application.TripEdit;
import com.naneozim.onboarding.application.TripLeave;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 여행 정보 수정(S1), 방 나가기, 방장 넘기기, 이름 고치기, 내보내기(S22·S4, api.md 방과 멤버). */
@RestController
class RoomMembersController {

  private final TripLeave leaving;
  private final MemberRename renaming;
  private final TripEdit editing;

  RoomMembersController(TripLeave leaving, MemberRename renaming, TripEdit editing) {
    this.editing = editing;
    this.leaving = leaving;
    this.renaming = renaming;
  }

  @PostMapping("/trips/{tripId}/me/leave")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void leave(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody LeaveTripRequest body) {
    leaving.leave(tripId, user.userId(), body.nextHostMemberId());
  }

  @PutMapping("/trips/{tripId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void edit(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody UpdateTripRequest body) {
    editing.edit(
        tripId,
        user.userId(),
        body.tripName(),
        body.destination(),
        body.route(),
        body.startDate(),
        body.endDate(),
        body.coverId() != null,
        body.coverId() == null ? null : body.coverId().value());
  }

  @PutMapping("/trips/{tripId}/host")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void transferHost(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody TransferHostRequest body) {
    leaving.transferHost(tripId, user.userId(), body.memberId());
  }

  @PatchMapping("/trips/{tripId}/members/{memberId}")
  MemberNameResponse rename(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long memberId,
      @Valid @RequestBody RenameMemberRequest body) {
    MemberRename.Renamed renamed = renaming.rename(tripId, user.userId(), memberId, body.name());
    return new MemberNameResponse(renamed.memberId(), renamed.name());
  }

  @DeleteMapping("/trips/{tripId}/members/{memberId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long memberId) {
    leaving.remove(tripId, user.userId(), memberId);
  }
}

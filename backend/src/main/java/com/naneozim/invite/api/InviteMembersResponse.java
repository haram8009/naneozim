package com.naneozim.invite.api;

import java.util.List;

public record InviteMembersResponse(List<String> memberNames, boolean full, String joinedTripId) {}

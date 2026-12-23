package com.naneozim.item.api;

import java.util.List;

public record FavoriteCandidatesResponse(
    boolean pending, boolean manualAvailable, List<FavoriteCandidate> items) {}

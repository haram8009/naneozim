package com.naneozim.recommendation.api;

import java.util.List;

public record PhotoAnalysisRow(
    String name, Integer quantity, boolean uncertain, List<PhotoCandidate> candidates) {}

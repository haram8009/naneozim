package com.naneozim.recommendation.api;

import com.naneozim.recommendation.application.AiUnavailableReason;
import java.util.*;

public record PhotoAnalysisResponse(
    UUID analysisId, List<PhotoAnalysisRow> rows, AiUnavailableReason unavailableReason) {}

package com.naneozim.recommendation.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** openapi ItemAnalysesRequest. */
record ItemAnalysesRequest(
    @NotNull @Size(min = 1, max = 20) List<@NotNull @Valid ItemAnalysisRow> rows) {}

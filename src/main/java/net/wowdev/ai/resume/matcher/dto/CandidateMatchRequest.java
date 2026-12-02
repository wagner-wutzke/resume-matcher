package net.wowdev.ai.resume.matcher.dto;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record CandidateMatchRequest(Map<String, BigDecimal> criterionWeights) {

  public CandidateMatchRequest {
    if (criterionWeights != null) {
      criterionWeights = Collections.unmodifiableMap(new LinkedHashMap<>(criterionWeights));
    }
  }
}

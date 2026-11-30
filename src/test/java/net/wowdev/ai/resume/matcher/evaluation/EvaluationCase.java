package net.wowdev.ai.resume.matcher.evaluation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record EvaluationCase(
    String caseId,
    String split,
    PositionFixture position,
    List<CandidateFixture> candidates,
    List<String> rankingPool,
    Map<String, Integer> relevance) {

  public EvaluationCase {
    candidates =
        candidates == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(candidates));
    rankingPool =
        rankingPool == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(rankingPool));
    relevance =
        relevance == null ? Map.of() : Collections.unmodifiableMap(new HashMap<>(relevance));
  }
}

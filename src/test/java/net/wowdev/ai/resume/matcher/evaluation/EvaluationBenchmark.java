package net.wowdev.ai.resume.matcher.evaluation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record EvaluationBenchmark(
    String version, RelevanceScale relevanceScale, List<EvaluationCase> cases) {

  public EvaluationBenchmark {
    cases = cases == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(cases));
  }
}

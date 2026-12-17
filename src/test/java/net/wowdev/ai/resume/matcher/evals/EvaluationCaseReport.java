package net.wowdev.ai.resume.matcher.evals;

import java.util.List;

public record EvaluationCaseReport(
    String jobId,
    EvaluationRunStatus status,
    EvaluationStageReport retrieval,
    EvaluationStageReport ranking,
    EvaluationStageReport matchScore,
    EvaluationStageReport explanation,
    List<EvaluationRubricCandidateReport> rubricCandidates) {

  public EvaluationCaseReport {
    rubricCandidates = List.copyOf(rubricCandidates);
  }
}

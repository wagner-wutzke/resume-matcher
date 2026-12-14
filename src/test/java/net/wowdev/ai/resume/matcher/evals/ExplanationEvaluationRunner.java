package net.wowdev.ai.resume.matcher.evals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.evaluation.Evaluator;

public final class ExplanationEvaluationRunner {

  private static final String EVALUATOR_FAILURE = "EVALUATOR_FAILED";
  private final Evaluator evaluator;

  public ExplanationEvaluationRunner(Evaluator evaluator) {
    this.evaluator = evaluator;
  }

  public ExplanationEvaluationResult evaluate(
      List<GoldenJobCase> goldenSet, List<RankingCaseResult> rankingResults) {
    Map<String, RankingCaseResult> rankingByJob = new HashMap<>();
    rankingResults.forEach(result -> rankingByJob.put(result.jobId(), result));
    List<ExplanationCaseResult> results = new ArrayList<>();
    int totalPassed = 0;
    int totalEvaluated = 0;
    for (GoldenJobCase jobCase : goldenSet) {
      ExplanationCaseResult result = evaluateCase(jobCase, rankingByJob.get(jobCase.jobId()));
      results.add(result);
      totalPassed += result.passed();
      totalEvaluated += result.explanationsEvaluated();
    }
    EvaluationMetricAggregate aggregate =
        totalEvaluated == 0
            ? new EvaluationMetricAggregate(null, 0)
            : new EvaluationMetricAggregate((double) totalPassed / totalEvaluated, totalEvaluated);
    return new ExplanationEvaluationResult(results, aggregate);
  }

  private ExplanationCaseResult evaluateCase(GoldenJobCase jobCase, RankingCaseResult ranking) {
    if (ranking == null
        || ranking.status() != EvaluationStageStatus.COMPLETED
        || ranking.rankedCandidates().isEmpty()) {
      return new ExplanationCaseResult(
          jobCase.jobId(),
          EvaluationStageStatus.NOT_APPLICABLE,
          EvaluationMetricValue.notApplicable("NO_RANKED_CANDIDATES"),
          0,
          0,
          0,
          null);
    }

    int passed = 0;
    int evaluated = 0;
    int failed = 0;
    for (RankedCandidate ranked : ranking.rankedCandidates()) {
      try {
        EvaluationResponse response = evaluator.evaluate(request(jobCase, ranked));
        if (!isUsable(response)) {
          failed++;
        } else {
          evaluated++;
          if (response.isPass()) {
            passed++;
          }
        }
      } catch (RuntimeException exception) {
        failed++;
      }
    }
    EvaluationMetricValue passRate =
        evaluated == 0
            ? EvaluationMetricValue.notApplicable("NO_USABLE_EVALUATOR_RESULTS")
            : EvaluationMetricValue.applicable((double) passed / evaluated);
    return new ExplanationCaseResult(
        jobCase.jobId(),
        failed == 0 ? EvaluationStageStatus.COMPLETED : EvaluationStageStatus.FAILED,
        passRate,
        evaluated,
        passed,
        failed,
        failed == 0 ? null : EVALUATOR_FAILURE);
  }

  private static EvaluationRequest request(GoldenJobCase jobCase, RankedCandidate ranked) {
    Candidate candidate = ranked.candidate();
    if (candidate == null || ranked.explanation() == null || ranked.explanation().isBlank()) {
      throw new IllegalArgumentException("Ranking result has no explanation or candidate evidence");
    }
    return new EvaluationRequest(
        jobCase.jobDescription(),
        List.of(new Document(candidateEvidenceForEvaluation(candidate))),
        ranked.explanation());
  }

  static String candidateEvidenceForEvaluation(Candidate candidate) {
    StringBuilder evidence = new StringBuilder();
    append(evidence, "position", candidate.position());
    append(evidence, "skills", candidate.skills());
    append(evidence, "country", candidate.country());
    append(evidence, "city", candidate.city());
    append(evidence, "allocation", candidate.allocation());
    append(evidence, "yearsOfExperience", candidate.yearsOfExperience());
    candidate.certifications().forEach(value -> append(evidence, "certification", value));
    for (CandidateExperience experience : candidate.experiences()) {
      append(evidence, "experience.title", experience.title());
      append(evidence, "experience.company", experience.company());
      append(evidence, "experience.period", experience.period());
      append(evidence, "experience.responsibilities", experience.responsibilities());
      append(evidence, "experience.achievements", experience.achievements());
    }
    return evidence.toString();
  }

  private static void append(StringBuilder evidence, String field, String value) {
    if (value != null && !value.isBlank()) {
      evidence.append(field).append(": ").append(value).append('\n');
    }
  }

  private static boolean isUsable(EvaluationResponse response) {
    if (response == null || !Float.isFinite(response.getScore())) {
      return false;
    }
    float score = response.getScore();
    return score >= 0.0f && score <= 1.0f && (response.isPass() ? score == 1.0f : score == 0.0f);
  }
}

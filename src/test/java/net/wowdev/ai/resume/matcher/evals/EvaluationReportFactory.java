package net.wowdev.ai.resume.matcher.evals;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class EvaluationReportFactory {

  public EvaluationReport create(
      EvaluationRunMetadata metadata,
      List<GoldenJobCase> goldenSet,
      RetrievalEvaluationResult retrieval,
      RankingEvaluationResult ranking,
      ExplanationEvaluationResult explanation,
      String runFailureCategory) {
    validateFailureCategory(runFailureCategory);
    Map<String, RetrievalCaseResult> retrievalByJob = indexRetrieval(retrieval);
    Map<String, RankingCaseResult> rankingByJob = indexRanking(ranking);
    Map<String, ExplanationCaseResult> explanationByJob = indexExplanation(explanation);
    List<EvaluationCaseReport> reports = new ArrayList<>();

    for (GoldenJobCase jobCase : goldenSet) {
      EvaluationStageReport retrievalReport =
          reportRetrieval(metadata.properties().mode(), retrievalByJob.get(jobCase.jobId()));
      EvaluationStageReport rankingReport =
          reportRanking(metadata.properties().mode(), rankingByJob.get(jobCase.jobId()));
      EvaluationStageReport explanationReport =
          reportExplanation(metadata.properties().mode(), explanationByJob.get(jobCase.jobId()));
      EvaluationStageReport scoreReport =
          reportScore(metadata.properties().mode(), rankingByJob.get(jobCase.jobId()));
      boolean failed =
          isSelected(metadata.properties().mode(), "retrieval")
                  && retrievalReport.status() == EvaluationStageStatus.FAILED
              || isSelected(metadata.properties().mode(), "ranking")
                  && rankingReport.status() == EvaluationStageStatus.FAILED
              || isSelected(metadata.properties().mode(), "explanation")
                  && explanationReport.status() == EvaluationStageStatus.FAILED;
      reports.add(
          new EvaluationCaseReport(
              jobCase.jobId(),
              failed ? EvaluationRunStatus.FAILED : EvaluationRunStatus.COMPLETED,
              retrievalReport,
              rankingReport,
              scoreReport,
              explanationReport));
    }

    int failedCases =
        (int)
            reports.stream()
                .filter(report -> report.status() == EvaluationRunStatus.FAILED)
                .count();
    int completedCases = reports.size() - failedCases;
    int notApplicableCases =
        (int)
            reports.stream()
                .filter(report -> report.status() == EvaluationRunStatus.COMPLETED)
                .filter(
                    report -> allSelectedMetricsNotApplicable(metadata.properties().mode(), report))
                .count();
    EvaluationRunStatus status = runStatus(reports.size(), failedCases, runFailureCategory);

    return new EvaluationReport(
        metadata.runId(),
        metadata.datasetRevision(),
        metadata.startedAt().toString(),
        metadata.endedAt().toString(),
        metadata.properties().mode(),
        metadata.properties().retrievalK(),
        metadata.properties().rankingK(),
        metadata.chatModelId(),
        metadata.evaluatorId(),
        metadata.matchingConfiguration(),
        metadata.integrationMode(),
        reports.size(),
        completedCases,
        failedCases,
        notApplicableCases,
        status,
        runFailureCategory,
        metricSummary(retrieval, metadata.properties().mode()),
        metricSummary(ranking, metadata.properties().mode()),
        scoreMetricSummary(ranking, metadata.properties().mode(), true),
        scoreMetricSummary(ranking, metadata.properties().mode(), false),
        scoreEvaluatorSummary(ranking, metadata.properties().mode()),
        metricSummary(explanation, metadata.properties().mode()),
        reports);
  }

  private static EvaluationMetricSummary scoreEvaluatorSummary(
      RankingEvaluationResult result, EvaluationMode mode) {
    if ((!isSelected(mode, "ranking") && !isSelected(mode, "explanation")) || result == null) {
      return new EvaluationMetricSummary(null, 0, 0, 0);
    }
    int passed = result.cases().stream().mapToInt(RankingCaseResult::scoreEvaluatorPassed).sum();
    int flagged = result.cases().stream().mapToInt(RankingCaseResult::scoreEvaluatorFlagged).sum();
    int failed = result.cases().stream().mapToInt(RankingCaseResult::scoreEvaluatorFailed).sum();
    int included = passed + flagged;
    int notApplicable =
        (int) result.cases().stream().filter(item -> item.rankedCandidates().isEmpty()).count();
    return new EvaluationMetricSummary(
        included == 0 ? null : (double) passed / included, included, failed, notApplicable);
  }

  private static EvaluationStageReport reportScore(EvaluationMode mode, RankingCaseResult result) {
    if (!isSelected(mode, "ranking") && !isSelected(mode, "explanation")) {
      return notSelected();
    }
    if (result == null) {
      return missingResult();
    }
    EvaluationMetricValue metric = result.meanAbsoluteError();
    Map<String, Integer> counts = new HashMap<>();
    counts.put("judgedCandidates", result.rankedJudgedCandidates());
    counts.put("unjudgedCandidates", result.unjudgedCandidates());
    counts.put("evaluatorPassed", result.scoreEvaluatorPassed());
    counts.put("evaluatorFlagged", result.scoreEvaluatorFlagged());
    counts.put("evaluatorFailed", result.scoreEvaluatorFailed());
    if (result.rootMeanSquaredError().isApplicable()) {
      counts.put("rmseHundredths", (int) Math.round(result.rootMeanSquaredError().value() * 100));
    }
    result.matchingLabelCounts().forEach((label, count) -> counts.put(safeLabelKey(label), count));
    return new EvaluationStageReport(
        result.status(),
        roundedScorePoints(metric.value()),
        metricReason(metric),
        result.failureCategory(),
        counts);
  }

  private static String safeLabelKey(String label) {
    return switch (label) {
      case "no match" -> "noMatch";
      case "low match" -> "lowMatch";
      case "good match" -> "goodMatch";
      case "strong match" -> "strongMatch";
      default -> "otherLabel";
    };
  }

  private static EvaluationMetricSummary scoreMetricSummary(
      RankingEvaluationResult result, EvaluationMode mode, boolean mae) {
    if ((!isSelected(mode, "ranking") && !isSelected(mode, "explanation")) || result == null) {
      return new EvaluationMetricSummary(null, 0, 0, 0);
    }
    EvaluationMetricAggregate aggregate =
        mae ? result.meanAbsoluteError() : result.rootMeanSquaredError();
    List<EvaluationStageStatus> statuses =
        result.cases().stream().map(RankingCaseResult::status).toList();
    int notApplicable =
        (int)
            result.cases().stream()
                .filter(
                    item ->
                        !(mae ? item.meanAbsoluteError() : item.rootMeanSquaredError())
                            .isApplicable())
                .count();
    return new EvaluationMetricSummary(
        roundedScorePoints(aggregate.mean()),
        aggregate.observationsIncluded(),
        (int) statuses.stream().filter(status -> status == EvaluationStageStatus.FAILED).count(),
        notApplicable);
  }

  private static Double roundedScorePoints(Double value) {
    if (value == null) {
      return null;
    }
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
  }

  private static EvaluationStageReport reportRetrieval(
      EvaluationMode mode, RetrievalCaseResult result) {
    if (!isSelected(mode, "retrieval")) {
      return notSelected();
    }
    if (result == null) {
      return missingResult();
    }
    return new EvaluationStageReport(
        result.status(),
        rounded(result.recallAt20().value()),
        metricReason(result.recallAt20()),
        result.failureCategory(),
        Map.of(
            "relevantCandidates", result.relevantCandidates(),
            "retrievedCandidates", result.retrievedCandidates(),
            "relevantCandidatesRetrieved", result.relevantCandidatesRetrieved()));
  }

  private static EvaluationStageReport reportRanking(
      EvaluationMode mode, RankingCaseResult result) {
    if (!isSelected(mode, "ranking")) {
      return notSelected();
    }
    if (result == null) {
      return missingResult();
    }
    return new EvaluationStageReport(
        result.status(),
        rounded(result.ndcgAt5().value()),
        metricReason(result.ndcgAt5()),
        result.failureCategory(),
        Map.of(
            "judgedCandidates", result.judgedCandidates(),
            "rankedJudgedCandidates", result.rankedJudgedCandidates(),
            "unjudgedCandidates", result.unjudgedCandidates()));
  }

  private static EvaluationStageReport reportExplanation(
      EvaluationMode mode, ExplanationCaseResult result) {
    if (!isSelected(mode, "explanation")) {
      return notSelected();
    }
    if (result == null) {
      return missingResult();
    }
    return new EvaluationStageReport(
        result.status(),
        rounded(result.passRate().value()),
        metricReason(result.passRate()),
        result.failureCategory(),
        Map.of(
            "explanationsEvaluated", result.explanationsEvaluated(),
            "passed", result.passed(),
            "failed", result.failed()));
  }

  private static EvaluationStageReport notSelected() {
    return new EvaluationStageReport(
        EvaluationStageStatus.NOT_APPLICABLE, null, "NOT_SELECTED", null, Map.of());
  }

  private static EvaluationStageReport missingResult() {
    return new EvaluationStageReport(
        EvaluationStageStatus.FAILED, null, null, "EVALUATION_RESULT_MISSING", Map.of());
  }

  private static String metricReason(EvaluationMetricValue metric) {
    return metric.isApplicable() ? null : metric.reason();
  }

  private static EvaluationMetricSummary metricSummary(
      RetrievalEvaluationResult result, EvaluationMode mode) {
    if (!isSelected(mode, "retrieval")) {
      return new EvaluationMetricSummary(null, 0, 0, 0);
    }
    return summary(
        result == null ? null : result.recallAt20(),
        result == null
            ? List.of()
            : result.cases().stream().map(RetrievalCaseResult::status).toList(),
        result == null
            ? 0
            : (int)
                result.cases().stream()
                    .filter(item -> item.status() != EvaluationStageStatus.FAILED)
                    .filter(item -> !item.recallAt20().isApplicable())
                    .count());
  }

  private static EvaluationMetricSummary metricSummary(
      RankingEvaluationResult result, EvaluationMode mode) {
    if (!isSelected(mode, "ranking")) {
      return new EvaluationMetricSummary(null, 0, 0, 0);
    }
    return summary(
        result == null ? null : result.ndcgAt5(),
        result == null
            ? List.of()
            : result.cases().stream().map(RankingCaseResult::status).toList(),
        result == null
            ? 0
            : (int)
                result.cases().stream()
                    .filter(item -> item.status() != EvaluationStageStatus.FAILED)
                    .filter(item -> !item.ndcgAt5().isApplicable())
                    .count());
  }

  private static EvaluationMetricSummary metricSummary(
      ExplanationEvaluationResult result, EvaluationMode mode) {
    if (!isSelected(mode, "explanation")) {
      return new EvaluationMetricSummary(null, 0, 0, 0);
    }
    return summary(
        result == null ? null : result.passRate(),
        result == null
            ? List.of()
            : result.cases().stream().map(ExplanationCaseResult::status).toList(),
        result == null
            ? 0
            : (int)
                result.cases().stream()
                    .filter(item -> item.status() == EvaluationStageStatus.NOT_APPLICABLE)
                    .count());
  }

  private static EvaluationMetricSummary summary(
      EvaluationMetricAggregate aggregate,
      List<EvaluationStageStatus> statuses,
      int notApplicable) {
    int failed =
        (int) statuses.stream().filter(status -> status == EvaluationStageStatus.FAILED).count();
    return new EvaluationMetricSummary(
        aggregate == null ? null : rounded(aggregate.mean()),
        aggregate == null ? 0 : aggregate.observationsIncluded(),
        failed,
        notApplicable);
  }

  private static boolean allSelectedMetricsNotApplicable(
      EvaluationMode mode, EvaluationCaseReport report) {
    return (!isSelected(mode, "retrieval") || report.retrieval().score() == null)
        && (!isSelected(mode, "ranking") || report.ranking().score() == null)
        && (!isSelected(mode, "ranking") && !isSelected(mode, "explanation")
            || report.matchScore().score() == null)
        && (!isSelected(mode, "explanation") || report.explanation().score() == null);
  }

  private static boolean isSelected(EvaluationMode mode, String stage) {
    return mode == EvaluationMode.ALL || mode.name().equalsIgnoreCase(stage);
  }

  private static EvaluationRunStatus runStatus(
      int selected, int failed, String runFailureCategory) {
    if (runFailureCategory != null || selected == 0 || failed == selected) {
      return EvaluationRunStatus.FAILED;
    }
    return failed > 0 ? EvaluationRunStatus.PARTIAL : EvaluationRunStatus.COMPLETED;
  }

  private static Double rounded(Double value) {
    if (value == null) {
      return null;
    }
    return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).doubleValue();
  }

  private static void validateFailureCategory(String category) {
    if (category != null && !category.matches("[A-Z0-9_]{1,40}")) {
      throw new IllegalArgumentException("Run failure category is not sanitized");
    }
  }

  private static Map<String, RetrievalCaseResult> indexRetrieval(RetrievalEvaluationResult result) {
    Map<String, RetrievalCaseResult> indexed = new HashMap<>();
    if (result != null) {
      result.cases().forEach(item -> indexed.put(item.jobId(), item));
    }
    return indexed;
  }

  private static Map<String, RankingCaseResult> indexRanking(RankingEvaluationResult result) {
    Map<String, RankingCaseResult> indexed = new HashMap<>();
    if (result != null) {
      result.cases().forEach(item -> indexed.put(item.jobId(), item));
    }
    return indexed;
  }

  private static Map<String, ExplanationCaseResult> indexExplanation(
      ExplanationEvaluationResult result) {
    Map<String, ExplanationCaseResult> indexed = new HashMap<>();
    if (result != null) {
      result.cases().forEach(item -> indexed.put(item.jobId(), item));
    }
    return indexed;
  }
}

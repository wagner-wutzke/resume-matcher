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
    Map<String, RetrievalCaseResult> retrievalByJob =
        index(retrieval == null ? List.of() : retrieval.cases(), RetrievalCaseResult::jobId);
    Map<String, RankingCaseResult> rankingByJob =
        index(ranking == null ? List.of() : ranking.cases(), RankingCaseResult::jobId);
    Map<String, ExplanationCaseResult> explanationByJob =
        index(explanation == null ? List.of() : explanation.cases(), ExplanationCaseResult::jobId);
    List<EvaluationCaseReport> reports = new ArrayList<>();

    for (GoldenJobCase jobCase : goldenSet) {
      EvaluationStageReport retrievalReport =
          reportRetrieval(metadata.properties().mode(), retrievalByJob.get(jobCase.jobId()));
      EvaluationStageReport rankingReport =
          reportRanking(metadata.properties().mode(), rankingByJob.get(jobCase.jobId()));
      MatchBandAccuracyReport bandAccuracyReport =
          reportBandAccuracy(metadata.properties().mode(), rankingByJob.get(jobCase.jobId()));
      EvaluationStageReport explanationReport =
          reportExplanation(metadata.properties().mode(), explanationByJob.get(jobCase.jobId()));
      EvaluationStageReport scoreReport =
          reportScore(metadata.properties().mode(), rankingByJob.get(jobCase.jobId()));
      boolean failed =
          selectedReports(
                  metadata.properties().mode(), retrievalReport, rankingReport, explanationReport)
              .stream()
              .anyMatch(report -> report.status() == EvaluationStageStatus.FAILED);
      reports.add(
          new EvaluationCaseReport(
              jobCase.jobId(),
              failed ? EvaluationRunStatus.FAILED : EvaluationRunStatus.COMPLETED,
              retrievalReport,
              rankingReport,
              bandAccuracyReport,
              scoreReport,
              explanationReport,
              rubricCandidates(metadata.properties().mode(), rankingByJob.get(jobCase.jobId()))));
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
        metricSummaryBandAccuracy(ranking, metadata.properties().mode()),
        metricSummary(explanation, metadata.properties().mode()),
        reports);
  }

  private static MatchBandAccuracyReport reportBandAccuracy(
      EvaluationMode mode, RankingCaseResult result) {
    if (!isSelected(mode, "ranking")) {
      return new MatchBandAccuracyReport(
          EvaluationStageStatus.NOT_APPLICABLE,
          null,
          "NOT_SELECTED",
          null,
          null,
          0,
          0,
          0,
          0,
          Map.of(),
          Map.of());
    }
    if (result == null) {
      return new MatchBandAccuracyReport(
          EvaluationStageStatus.FAILED,
          null,
          null,
          "EVALUATION_RESULT_MISSING",
          null,
          0,
          0,
          0,
          0,
          Map.of(),
          Map.of());
    }
    if (result.status() == EvaluationStageStatus.FAILED) {
      return new MatchBandAccuracyReport(
          EvaluationStageStatus.FAILED,
          null,
          null,
          result.failureCategory(),
          null,
          0,
          0,
          0,
          0,
          Map.of(),
          Map.of());
    }
    MatchBandAccuracyResult metric = result.matchBandAccuracy();
    return new MatchBandAccuracyReport(
        result.status(),
        rounded(metric.accuracy().value()),
        metricReason(metric.accuracy()),
        result.failureCategory(),
        rounded(metric.coverage().value()),
        metric.exactMatches(),
        metric.labeledReturnedCandidates(),
        metric.unjudgedReturnedCandidates(),
        metric.labeledCandidatesNotReturned(),
        metric.confusionMatrix(),
        metric.perBandMetrics());
  }

  private static EvaluationStageReport reportScore(EvaluationMode mode, RankingCaseResult result) {
    if (!isSelected(mode, "ranking") && !isSelected(mode, "explanation")) {
      return notSelected();
    }
    if (result == null) {
      return missingResult();
    }
    Map<String, Integer> counts = new HashMap<>();
    result.matchingLabelCounts().forEach((label, count) -> counts.put(safeLabelKey(label), count));
    return new EvaluationStageReport(
        result.status(), null, "DESCRIPTIVE_SCORE_BANDS_ONLY", result.failureCategory(), counts);
  }

  private static String safeLabelKey(String label) {
    return switch (label) {
      case "no match" -> "noMatch";
      case "low match" -> "lowMatch";
      case "good match" -> "goodMatch";
      case "strong match" -> "strongMatch";
      case "invalidScore" -> "invalidScore";
      default -> "otherLabel";
    };
  }

  private static List<EvaluationRubricCandidateReport> rubricCandidates(
      EvaluationMode mode, RankingCaseResult result) {
    if ((!isSelected(mode, "ranking") && !isSelected(mode, "explanation"))
        || result == null
        || result.status() != EvaluationStageStatus.COMPLETED) {
      return List.of();
    }
    List<String> sortedCandidateIds =
        result.rankedCandidates().stream()
            .map(candidate -> candidate.candidate().id())
            .distinct()
            .sorted()
            .toList();
    Map<String, String> aliases = new HashMap<>();
    for (int index = 0; index < sortedCandidateIds.size(); index++) {
      aliases.put(sortedCandidateIds.get(index), "candidate-%03d".formatted(index + 1));
    }
    return result.rankedCandidates().stream()
        .map(
            candidate ->
                new EvaluationRubricCandidateReport(
                    aliases.get(candidate.candidate().id()),
                    candidate.rank(),
                    candidate.rubricScore().weightedTotalScore(),
                    candidate.rubricScore().rubricBreakdown()))
        .toList();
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
    if (!isSelected(mode, "retrieval")) return emptySummary();
    return summary(
        result == null ? null : result.recallAt20(),
        statuses(result == null ? List.of() : result.cases(), RetrievalCaseResult::status),
        notApplicable(
            result == null ? List.of() : result.cases(),
            RetrievalCaseResult::status,
            RetrievalCaseResult::recallAt20));
  }

  private static EvaluationMetricSummary metricSummary(
      RankingEvaluationResult result, EvaluationMode mode) {
    if (!isSelected(mode, "ranking")) return emptySummary();
    return summary(
        result == null ? null : result.ndcgAt5(),
        statuses(result == null ? List.of() : result.cases(), RankingCaseResult::status),
        notApplicable(
            result == null ? List.of() : result.cases(),
            RankingCaseResult::status,
            RankingCaseResult::ndcgAt5));
  }

  private static EvaluationMetricSummary metricSummaryBandAccuracy(
      RankingEvaluationResult result, EvaluationMode mode) {
    if (!isSelected(mode, "ranking")) return emptySummary();
    return summary(
        result == null ? null : result.matchBandAccuracy(),
        statuses(result == null ? List.of() : result.cases(), RankingCaseResult::status),
        result == null
            ? 0
            : (int)
                result.cases().stream()
                    .filter(item -> item.status() != EvaluationStageStatus.FAILED)
                    .filter(item -> !item.matchBandAccuracy().accuracy().isApplicable())
                    .count());
  }

  private static EvaluationMetricSummary metricSummary(
      ExplanationEvaluationResult result, EvaluationMode mode) {
    if (!isSelected(mode, "explanation")) return emptySummary();
    return summary(
        result == null ? null : result.passRate(),
        statuses(result == null ? List.of() : result.cases(), ExplanationCaseResult::status),
        result == null
            ? 0
            : (int)
                result.cases().stream()
                    .filter(item -> item.status() == EvaluationStageStatus.NOT_APPLICABLE)
                    .count());
  }

  private static EvaluationMetricSummary emptySummary() {
    return new EvaluationMetricSummary(null, 0, 0, 0);
  }

  private static <T> List<EvaluationStageStatus> statuses(
      List<T> cases, java.util.function.Function<T, EvaluationStageStatus> status) {
    return cases.stream().map(status).toList();
  }

  private static <T> int notApplicable(
      List<T> cases,
      java.util.function.Function<T, EvaluationStageStatus> status,
      java.util.function.Function<T, EvaluationMetricValue> metric) {
    return (int)
        cases.stream()
            .filter(item -> status.apply(item) != EvaluationStageStatus.FAILED)
            .filter(item -> !metric.apply(item).isApplicable())
            .count();
  }

  private static List<EvaluationStageReport> selectedReports(
      EvaluationMode mode,
      EvaluationStageReport retrieval,
      EvaluationStageReport ranking,
      EvaluationStageReport explanation) {
    List<EvaluationStageReport> selected = new ArrayList<>();
    if (isSelected(mode, "retrieval")) selected.add(retrieval);
    if (isSelected(mode, "ranking")) selected.add(ranking);
    if (isSelected(mode, "explanation")) selected.add(explanation);
    return selected;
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
        && (!isSelected(mode, "ranking") || report.matchBandAccuracy().accuracy() == null)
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

  private static <T> Map<String, T> index(
      List<T> cases, java.util.function.Function<T, String> key) {
    Map<String, T> indexed = new HashMap<>();
    cases.forEach(item -> indexed.put(key.apply(item), item));
    return indexed;
  }
}

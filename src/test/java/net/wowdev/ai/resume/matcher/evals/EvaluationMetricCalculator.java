package net.wowdev.ai.resume.matcher.evals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.wowdev.ai.resume.matcher.matching.MatchBand;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;
import net.wowdev.ai.resume.matcher.model.Candidate;

public final class EvaluationMetricCalculator {

  private EvaluationMetricCalculator() {}

  public static EvaluationMetricValue recallAtK(
      List<String> retrievedIds, Map<String, String> relevanceById, int k) {
    requirePositive(k, "k");
    requireLabels(relevanceById);
    Set<String> relevantIds =
        relevanceById.entrySet().stream()
            .filter(entry -> isRelevant(entry.getValue()))
            .map(Map.Entry::getKey)
            .collect(Collectors.toSet());
    if (relevantIds.isEmpty()) {
      return EvaluationMetricValue.notApplicable("NO_RELEVANT_CANDIDATES");
    }

    Set<String> uniqueRetrieved = uniqueNonEmptyIds(retrievedIds);
    long hits = uniqueRetrieved.stream().limit(k).filter(relevantIds::contains).count();
    return EvaluationMetricValue.applicable((double) hits / relevantIds.size());
  }

  public static boolean isRelevant(String relevanceBand) {
    requireSupportedBand(relevanceBand);
    return !"no match".equals(relevanceBand);
  }

  public static boolean isSupportedBand(String relevanceBand) {
    return "no match".equals(relevanceBand)
        || "low match".equals(relevanceBand)
        || "good match".equals(relevanceBand)
        || "strong match".equals(relevanceBand);
  }

  public static EvaluationMetricValue ndcgAtK(
      List<String> rankedIds,
      Map<String, String> relevanceById,
      Set<String> rankingPoolIds,
      int k) {
    requirePositive(k, "k");
    requireLabels(relevanceById);
    if (rankingPoolIds == null) {
      throw new IllegalArgumentException("rankingPoolIds must not be null");
    }
    List<String> uniqueRanked = uniqueIds(rankedIds);
    Set<String> judgedPool = new HashSet<>(rankingPoolIds);
    if (!relevanceById.keySet().containsAll(judgedPool)) {
      throw new IllegalArgumentException("ranking pool contains an unjudged candidate");
    }

    List<Integer> actualGrades =
        uniqueRanked.stream()
            .filter(judgedPool::contains)
            .map(relevanceById::get)
            .map(EvaluationMetricCalculator::relevanceGrade)
            .limit(k)
            .toList();
    List<Integer> idealGrades =
        judgedPool.stream()
            .map(relevanceById::get)
            .map(EvaluationMetricCalculator::relevanceGrade)
            .sorted(Comparator.reverseOrder())
            .limit(k)
            .toList();
    double idealDcg = discountedGain(idealGrades);
    if (idealDcg == 0.0) {
      return EvaluationMetricValue.notApplicable("ZERO_IDEAL_DCG");
    }
    return EvaluationMetricValue.applicable(discountedGain(actualGrades) / idealDcg);
  }

  public static EvaluationMetricAggregate macroAverage(List<EvaluationMetricValue> values) {
    List<Double> applicable =
        values.stream()
            .filter(EvaluationMetricValue::isApplicable)
            .map(EvaluationMetricValue::value)
            .toList();
    if (applicable.isEmpty()) {
      return new EvaluationMetricAggregate(null, 0);
    }
    double mean = applicable.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
    return new EvaluationMetricAggregate(mean, applicable.size());
  }

  public static MatchBandAccuracyResult matchBandAccuracy(
      List<RankedCandidate> rankedCandidates, Map<String, String> relevanceById) {
    if (rankedCandidates == null || relevanceById == null) {
      throw new IllegalArgumentException("ranking and relevance labels must not be null");
    }
    requireLabels(relevanceById);
    Map<String, Map<String, Integer>> matrix = emptyConfusionMatrix();
    int exactMatches = 0;
    int labeledReturned = 0;
    int unjudgedReturned = 0;
    for (RankedCandidate ranked : rankedCandidates) {
      if (ranked == null || ranked.candidate() == null || ranked.candidate().email() == null) {
        throw new IllegalArgumentException("ranked candidates must have identifiers");
      }
      String candidateId = Candidate.normalizeEmail(ranked.candidate().email());
      String recruiterBand = relevanceById.get(candidateId);
      if (recruiterBand == null) {
        unjudgedReturned++;
        continue;
      }
      if (ranked.rubricScore() == null) {
        throw new IllegalArgumentException("ranked candidate must have a rubric score");
      }
      String predictedBand =
          MatchBand.fromWeightedTotal(ranked.rubricScore().weightedTotalScore()).label();
      matrix.get(recruiterBand).merge(predictedBand, 1, Integer::sum);
      labeledReturned++;
      if (recruiterBand.equals(predictedBand)) {
        exactMatches++;
      }
    }
    int labeledNotReturned = relevanceById.size() - labeledReturned;
    EvaluationMetricValue accuracy =
        labeledReturned == 0
            ? EvaluationMetricValue.notApplicable("NO_LABELED_RETURNED_CANDIDATES")
            : EvaluationMetricValue.applicable((double) exactMatches / labeledReturned);
    EvaluationMetricValue coverage =
        relevanceById.isEmpty()
            ? EvaluationMetricValue.notApplicable("NO_RECRUITER_LABELS")
            : EvaluationMetricValue.applicable((double) labeledReturned / relevanceById.size());
    return new MatchBandAccuracyResult(
        accuracy,
        coverage,
        exactMatches,
        labeledReturned,
        unjudgedReturned,
        labeledNotReturned,
        matrix,
        perBandMetrics(matrix));
  }

  public static String rubricScoreBand(int score) {
    if (score < 0 || score > 100) {
      throw new IllegalArgumentException("matching score must be between 0 and 100");
    }
    return rubricScoreBand(java.math.BigDecimal.valueOf(score));
  }

  public static String rubricScoreBand(java.math.BigDecimal score) {
    return MatchBand.fromWeightedTotal(score).label();
  }

  private static Map<String, Map<String, Integer>> emptyConfusionMatrix() {
    Map<String, Map<String, Integer>> matrix = new java.util.LinkedHashMap<>();
    for (MatchBand actual : MatchBand.values()) {
      Map<String, Integer> row = new java.util.LinkedHashMap<>();
      for (MatchBand predicted : MatchBand.values()) {
        row.put(predicted.label(), 0);
      }
      matrix.put(actual.label(), row);
    }
    return matrix;
  }

  private static Map<String, BandClassificationMetrics> perBandMetrics(
      Map<String, Map<String, Integer>> matrix) {
    Map<String, BandClassificationMetrics> metrics = new java.util.LinkedHashMap<>();
    for (MatchBand band : MatchBand.values()) {
      String label = band.label();
      int truePositives = matrix.get(label).get(label);
      int actual = matrix.get(label).values().stream().mapToInt(Integer::intValue).sum();
      int predicted = matrix.values().stream().mapToInt(row -> row.get(label)).sum();
      EvaluationMetricValue precision =
          predicted == 0
              ? EvaluationMetricValue.notApplicable("NO_PREDICTIONS_FOR_BAND")
              : EvaluationMetricValue.applicable((double) truePositives / predicted);
      EvaluationMetricValue recall =
          actual == 0
              ? EvaluationMetricValue.notApplicable("NO_ACTUAL_LABELS_FOR_BAND")
              : EvaluationMetricValue.applicable((double) truePositives / actual);
      EvaluationMetricValue f1 =
          predicted + actual == 0
              ? EvaluationMetricValue.notApplicable("NO_PREDICTIONS_OR_LABELS_FOR_BAND")
              : EvaluationMetricValue.applicable((2.0 * truePositives) / (predicted + actual));
      metrics.put(
          label,
          new BandClassificationMetrics(precision, recall, f1, truePositives, predicted, actual));
    }
    return metrics;
  }

  private static double discountedGain(List<Integer> grades) {
    double total = 0.0;
    for (int index = 0; index < grades.size(); index++) {
      double gain = Math.pow(2.0, grades.get(index)) - 1.0;
      total += gain / (Math.log(index + 2.0) / Math.log(2.0));
    }
    return total;
  }

  private static int relevanceGrade(String relevanceBand) {
    requireSupportedBand(relevanceBand);
    return switch (relevanceBand) {
      case "no match" -> 0;
      case "low match" -> 1;
      case "good match" -> 2;
      case "strong match" -> 3;
      default -> throw new IllegalStateException("Unknown matching label");
    };
  }

  private static List<String> uniqueIds(List<String> ids) {
    if (ids == null) {
      throw new IllegalArgumentException("candidate IDs must not be null");
    }
    List<String> unique = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (String id : ids) {
      if (id == null || id.isBlank()) {
        throw new IllegalArgumentException("candidate IDs must be non-empty");
      }
      if (!seen.add(id)) {
        throw new IllegalArgumentException("candidate IDs must be unique");
      }
      unique.add(id);
    }
    return List.copyOf(unique);
  }

  private static Set<String> uniqueNonEmptyIds(List<String> ids) {
    if (ids == null) {
      throw new IllegalArgumentException("candidate IDs must not be null");
    }
    Set<String> unique = new LinkedHashSet<>();
    for (String id : ids) {
      if (id == null || id.isBlank()) {
        throw new IllegalArgumentException("candidate IDs must be non-empty");
      }
      unique.add(id);
    }
    return unique;
  }

  private static void requireLabels(Map<String, String> relevanceById) {
    if (relevanceById == null) {
      throw new IllegalArgumentException("relevance labels must not be null");
    }
    for (Map.Entry<String, String> entry : relevanceById.entrySet()) {
      String band = entry.getValue();
      if (entry.getKey() == null || entry.getKey().isBlank() || !isSupportedBand(band)) {
        throw new IllegalArgumentException(
            "relevance labels must use non-empty IDs and supported match bands");
      }
    }
  }

  private static void requireSupportedBand(String relevanceBand) {
    if (!isSupportedBand(relevanceBand)) {
      throw new IllegalArgumentException("relevance band must be a supported match band");
    }
  }

  private static void requirePositive(int value, String name) {
    if (value <= 0) {
      throw new IllegalArgumentException(name + " must be positive");
    }
  }
}

package net.wowdev.ai.resume.matcher.evals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class EvaluationMetricCalculator {

  private EvaluationMetricCalculator() {}

  public static EvaluationMetricValue recallAtK(
      List<String> retrievedIds,
      Map<String, Integer> relevanceById,
      int relevanceThreshold,
      int k) {
    requirePositive(k, "k");
    requireThreshold(relevanceThreshold);
    requireScoreRange(relevanceById);
    Set<String> relevantIds =
        relevanceById.entrySet().stream()
            .filter(entry -> entry.getValue() >= relevanceThreshold)
            .map(Map.Entry::getKey)
            .collect(Collectors.toSet());
    if (relevantIds.isEmpty()) {
      return EvaluationMetricValue.notApplicable("NO_RELEVANT_CANDIDATES");
    }

    Set<String> uniqueRetrieved = uniqueNonEmptyIds(retrievedIds);
    long hits = uniqueRetrieved.stream().limit(k).filter(relevantIds::contains).count();
    return EvaluationMetricValue.applicable((double) hits / relevantIds.size());
  }

  public static EvaluationMetricValue ndcgAtK(
      List<String> rankedIds,
      Map<String, Integer> relevanceById,
      Set<String> rankingPoolIds,
      int k) {
    requirePositive(k, "k");
    requireScoreRange(relevanceById);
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
            .limit(k)
            .toList();
    List<Integer> idealGrades =
        judgedPool.stream()
            .map(relevanceById::get)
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

  private static double discountedGain(List<Integer> grades) {
    double total = 0.0;
    for (int index = 0; index < grades.size(); index++) {
      double gain = Math.pow(2.0, grades.get(index) / 100.0) - 1.0;
      total += gain / (Math.log(index + 2.0) / Math.log(2.0));
    }
    return total;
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

  private static void requireScoreRange(Map<String, Integer> relevanceById) {
    if (relevanceById == null) {
      throw new IllegalArgumentException("relevance labels must not be null");
    }
    for (Map.Entry<String, Integer> entry : relevanceById.entrySet()) {
      Integer score = entry.getValue();
      if (entry.getKey() == null
          || entry.getKey().isBlank()
          || score == null
          || score < 0
          || score > 100) {
        throw new IllegalArgumentException(
            "relevance labels must use non-empty IDs and scores 0-100");
      }
    }
  }

  private static void requirePositive(int value, String name) {
    if (value <= 0) {
      throw new IllegalArgumentException(name + " must be positive");
    }
  }

  private static void requireThreshold(int relevanceThreshold) {
    if (relevanceThreshold < 0 || relevanceThreshold > 100) {
      throw new IllegalArgumentException("relevance threshold must be between 0 and 100");
    }
  }
}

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

  public static String rubricScoreBand(int score) {
    if (score < 0 || score > 100) {
      throw new IllegalArgumentException("matching score must be between 0 and 100");
    }
    if (score <= 50) {
      return "no match";
    }
    if (score <= 70) {
      return "low match";
    }
    if (score <= 85) {
      return "good match";
    }
    return "strong match";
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

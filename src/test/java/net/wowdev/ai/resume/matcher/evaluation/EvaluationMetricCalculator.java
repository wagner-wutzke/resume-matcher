package net.wowdev.ai.resume.matcher.evaluation;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class EvaluationMetricCalculator {

  public MetricResult recallAtK(Map<String, Integer> relevance, List<String> retrievedIds, int k) {
    validateInputs(relevance, retrievedIds, k);
    long relevantCount = relevance.values().stream().filter(grade -> grade > 0).count();
    if (relevantCount == 0) {
      return MetricResult.notApplicable("NO_RELEVANT_CANDIDATES_IN_CORPUS");
    }

    long retrievedRelevantCount =
        retrievedIds.stream()
            .limit(k)
            .filter(candidateId -> relevance.get(candidateId) > 0)
            .count();
    return MetricResult.available((double) retrievedRelevantCount / relevantCount);
  }

  public MetricResult ndcgAtK(Map<String, Integer> relevance, List<String> rankedIds, int k) {
    validateInputs(relevance, rankedIds, k);
    double dcg = discountedGain(relevance, rankedIds, k);
    List<String> idealRanking =
        relevance.entrySet().stream()
            .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
            .map(Map.Entry::getKey)
            .toList();
    double idealDcg = discountedGain(relevance, idealRanking, k);
    if (idealDcg == 0) {
      return MetricResult.notApplicable("ZERO_IDEAL_DISCOUNTED_GAIN");
    }
    return MetricResult.available(dcg / idealDcg);
  }

  public MetricResult precisionAtK(
      Map<String, Integer> relevance, List<String> rankedIds, int k, int relevantThreshold) {
    validateInputs(relevance, rankedIds, k);
    if (relevantThreshold <= 0) {
      throw new IllegalArgumentException("Relevance threshold must be positive");
    }
    int resultCount = Math.min(k, rankedIds.size());
    if (resultCount == 0) {
      return MetricResult.notApplicable("NO_RANKED_CANDIDATES");
    }
    long relevantResultCount =
        rankedIds.stream()
            .limit(k)
            .filter(candidateId -> relevance.get(candidateId) >= relevantThreshold)
            .count();
    return MetricResult.available((double) relevantResultCount / resultCount);
  }

  public MetricAggregate macroAverage(List<MetricResult> caseMetrics) {
    if (caseMetrics == null || caseMetrics.isEmpty()) {
      return new MetricAggregate(MetricResult.notApplicable("NO_CASE_METRICS"), 0, 0);
    }
    double sum = 0;
    int included = 0;
    int notApplicable = 0;
    for (MetricResult metric : caseMetrics) {
      if (metric == null) {
        throw new IllegalArgumentException("Case metric cannot be null");
      }
      if (metric.isAvailable()) {
        sum += metric.value();
        included++;
      } else {
        notApplicable++;
      }
    }
    if (included == 0) {
      return new MetricAggregate(
          MetricResult.notApplicable("NO_APPLICABLE_CASE_METRICS"), 0, notApplicable);
    }
    return new MetricAggregate(MetricResult.available(sum / included), included, notApplicable);
  }

  private double discountedGain(Map<String, Integer> relevance, List<String> ranking, int k) {
    double dcg = 0;
    int limit = Math.min(k, ranking.size());
    for (int index = 0; index < limit; index++) {
      int grade = relevance.get(ranking.get(index));
      double gain = Math.pow(2, grade) - 1;
      dcg += gain / (Math.log(index + 2) / Math.log(2));
    }
    return dcg;
  }

  private void validateInputs(Map<String, Integer> relevance, List<String> ids, int k) {
    if (k <= 0) {
      throw new IllegalArgumentException("Evaluation cutoff must be positive");
    }
    if (relevance == null || ids == null) {
      throw new IllegalArgumentException("Evaluation metric inputs are required");
    }
    for (Integer grade : relevance.values()) {
      if (grade == null || grade < 0) {
        throw new IllegalArgumentException("Relevance grades must be non-negative integers");
      }
    }
    Set<String> seenIds = new HashSet<>();
    for (String candidateId : ids) {
      if (!relevance.containsKey(candidateId)) {
        throw new EvaluationMetricException("Ranking contains an unknown candidate ID");
      }
      if (!seenIds.add(candidateId)) {
        throw new EvaluationMetricException("Ranking contains a duplicate candidate ID");
      }
    }
  }
}

package net.wowdev.ai.resume.matcher.evals;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.wowdev.ai.resume.matcher.matching.CandidateChunkRanking;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;
import net.wowdev.ai.resume.matcher.matching.RubricWeightsResolver;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;

public final class RankingEvaluationRunner {

  private static final String RANKING_FAILURE = "RANKING_FAILED";
  private final CandidateMatchRanker ranker;
  private final CandidateMatchAggregator aggregator;
  private final RubricWeightsResolver rubricWeightsResolver;
  private final int rankingK;

  public RankingEvaluationRunner(
      CandidateMatchRanker ranker,
      CandidateMatchAggregator aggregator,
      RubricWeightsResolver rubricWeightsResolver,
      int rankingK) {
    this.ranker = ranker;
    this.aggregator = aggregator;
    this.rubricWeightsResolver = rubricWeightsResolver;
    this.rankingK = rankingK;
  }

  public RankingEvaluationResult evaluate(
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail,
      Map<String, List<Candidate>> rankingPoolsByJobId) {
    validateInputs(goldenSet, candidatesByEmail, rankingPoolsByJobId);
    List<RankingCaseResult> results =
        goldenSet.stream()
            .map(job -> evaluateCase(job, rankingPoolsByJobId.get(job.jobId())))
            .toList();
    return new RankingEvaluationResult(
        results,
        aggregate(results, RankingCaseResult::ndcgAt5, false),
        aggregate(results, result -> result.matchBandAccuracy().accuracy(), true));
  }

  public RankingCaseResult evaluateCase(GoldenJobCase jobCase, List<Candidate> rankingPool) {
    Map<String, String> labels = normalizedLabels(jobCase);
    List<String> poolEmails = rankingPool.stream().map(Candidate::email).toList();
    Set<String> poolIds = Set.copyOf(poolEmails);
    if (rankingPool.isEmpty()) {
      return new RankingCaseResult(
          jobCase.jobId(),
          EvaluationStageStatus.NOT_APPLICABLE,
          EvaluationMetricValue.notApplicable("NO_RANKED_CANDIDATES"),
          0,
          0,
          0,
          null,
          List.of(),
          Map.of(),
          EvaluationMetricCalculator.matchBandAccuracy(List.of(), labels));
    }
    try {
      List<List<CandidateChunkRanking>> chunks =
          ranker.rankChunks(position(jobCase), rankingPool, rubricWeightsResolver.resolve(null));
      validateRankerOutput(rankingPool, chunks);
      List<RankedCandidate> ranked = aggregator.aggregate(rankingPool, chunks);
      validateAggregatedOutput(rankingPool, ranked);
      return completed(jobCase, rankingPool, poolIds, labels, ranked);
    } catch (RuntimeException exception) {
      return failed(jobCase, poolIds.size(), labels);
    }
  }

  private RankingCaseResult completed(
      GoldenJobCase jobCase,
      List<Candidate> pool,
      Set<String> poolIds,
      Map<String, String> labels,
      List<RankedCandidate> ranked) {
    List<String> rankedEmails = ranked.stream().map(RankingEvaluationRunner::email).toList();
    EvaluationMetricValue ndcg =
        EvaluationMetricCalculator.ndcgAtK(
            rankedEmails, labels, judgedPool(pool, labels), rankingK);
    Map<String, Integer> scoreBands = scoreBandCounts(ranked);
    MatchBandAccuracyResult bandAccuracy =
        EvaluationMetricCalculator.matchBandAccuracy(ranked, labels);
    int judgedCount = (int) rankedEmails.stream().filter(labels::containsKey).count();
    return new RankingCaseResult(
        jobCase.jobId(),
        EvaluationStageStatus.COMPLETED,
        ndcg,
        poolIds.size(),
        judgedCount,
        ranked.size() - judgedCount,
        null,
        ranked,
        scoreBands,
        bandAccuracy);
  }

  private static String email(RankedCandidate candidate) {
    return Candidate.normalizeEmail(candidate.candidate().email());
  }

  private static Set<String> judgedPool(List<Candidate> pool, Map<String, String> labels) {
    return pool.stream()
        .map(Candidate::email)
        .map(Candidate::normalizeEmail)
        .filter(labels::containsKey)
        .collect(java.util.stream.Collectors.toSet());
  }

  private static EvaluationMetricAggregate aggregate(
      List<RankingCaseResult> results,
      java.util.function.Function<RankingCaseResult, EvaluationMetricValue> metric,
      boolean applicableOnly) {
    return EvaluationMetricCalculator.macroAverage(
        results.stream()
            .filter(result -> result.status() == EvaluationStageStatus.COMPLETED)
            .map(metric)
            .filter(value -> !applicableOnly || value.isApplicable())
            .toList());
  }

  private static Map<String, Integer> scoreBandCounts(List<RankedCandidate> ranked) {
    Map<String, Integer> counts = new HashMap<>();
    for (RankedCandidate result : ranked) {
      if (result.rubricScore() == null || result.rubricScore().weightedTotalScore() == null) {
        counts.merge("invalidScore", 1, Integer::sum);
        continue;
      }
      double score = result.rubricScore().weightedTotalScore().doubleValue();
      if (!Double.isFinite(score) || score < 0 || score > 100) {
        counts.merge("invalidScore", 1, Integer::sum);
        continue;
      }
      String label =
          EvaluationMetricCalculator.rubricScoreBand(result.rubricScore().weightedTotalScore());
      counts.merge(label, 1, Integer::sum);
    }
    return Map.copyOf(counts);
  }

  private void validateRankerOutput(
      List<Candidate> rankingPool, List<List<CandidateChunkRanking>> chunkRankings) {
    if (chunkRankings == null) {
      throw new IllegalArgumentException("Ranker output must not be null");
    }
    Set<String> expectedIds = candidateIds(rankingPool);
    Set<String> actualIds = new HashSet<>();
    for (List<CandidateChunkRanking> chunk : chunkRankings) {
      if (chunk == null) {
        throw new IllegalArgumentException("Ranker returned a null chunk");
      }
      for (CandidateChunkRanking ranking : chunk) {
        if (ranking == null
            || ranking.candidateId() == null
            || !expectedIds.contains(ranking.candidateId())
            || !actualIds.add(ranking.candidateId())
            || ranking.rubricScore() == null
            || ranking.rubricScore().rubricBreakdown() == null) {
          throw new IllegalArgumentException("Ranker returned malformed or duplicate output");
        }
      }
    }
    if (!actualIds.equals(expectedIds)) {
      throw new IllegalArgumentException("Ranker returned incomplete output");
    }
  }

  private void validateAggregatedOutput(List<Candidate> rankingPool, List<RankedCandidate> ranked) {
    if (ranked == null) {
      throw new IllegalArgumentException("Aggregator output must not be null");
    }
    Set<String> expectedIds = candidateIds(rankingPool);
    Set<String> actualIds = new HashSet<>();
    for (RankedCandidate candidate : ranked) {
      if (candidate == null
          || candidate.candidate() == null
          || !expectedIds.contains(candidate.candidate().id())
          || !actualIds.add(candidate.candidate().id())) {
        throw new IllegalArgumentException("Aggregator returned malformed or duplicate output");
      }
    }
  }

  private static Set<String> candidateIds(List<Candidate> candidates) {
    Set<String> ids = new HashSet<>();
    for (Candidate candidate : candidates) {
      if (candidate == null
          || candidate.id() == null
          || candidate.id().isBlank()
          || !ids.add(candidate.id())) {
        throw new EvaluationDataValidationException("Ranking pool contains invalid candidate IDs");
      }
    }
    return ids;
  }

  private static void validateInputs(
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail,
      Map<String, List<Candidate>> rankingPoolsByJobId) {
    if (goldenSet == null
        || goldenSet.isEmpty()
        || candidatesByEmail == null
        || rankingPoolsByJobId == null) {
      throw new EvaluationDataValidationException("Ranking evaluation inputs are incomplete");
    }
    for (GoldenJobCase jobCase : goldenSet) {
      if (!rankingPoolsByJobId.containsKey(jobCase.jobId())) {
        throw new EvaluationDataValidationException("Ranking pool is missing for a job case");
      }
      for (ExpectedCandidate expected : jobCase.expectedCandidates()) {
        if (!candidatesByEmail.containsKey(Candidate.normalizeEmail(expected.email()))) {
          throw new EvaluationDataValidationException(
              "Candidate fixture is missing for a job case");
        }
      }
    }
  }

  private static Map<String, String> normalizedLabels(GoldenJobCase jobCase) {
    Map<String, String> labels = new HashMap<>();
    for (ExpectedCandidate candidate : jobCase.expectedCandidates()) {
      labels.put(Candidate.normalizeEmail(candidate.email()), candidate.relevanceBand());
    }
    return Map.copyOf(labels);
  }

  private static JobOffer position(GoldenJobCase jobCase) {
    return new JobOffer(
        jobCase.jobId(), jobCase.jobId(), "", "", jobCase.jobDescription(), "", null, "", "");
  }

  private static RankingCaseResult failed(
      GoldenJobCase jobCase, int judgedCount, Map<String, String> labels) {
    return new RankingCaseResult(
        jobCase.jobId(),
        EvaluationStageStatus.FAILED,
        EvaluationMetricValue.notApplicable(RANKING_FAILURE),
        judgedCount,
        0,
        0,
        RANKING_FAILURE,
        List.of(),
        Map.of(),
        EvaluationMetricCalculator.matchBandAccuracy(List.of(), labels));
  }
}

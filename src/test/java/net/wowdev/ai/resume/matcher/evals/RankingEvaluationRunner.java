package net.wowdev.ai.resume.matcher.evals;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.wowdev.ai.resume.matcher.matching.CandidateChunkRanking;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.RankedCandidate;
import net.wowdev.ai.resume.matcher.matching.RubricWeightsResolver;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.evaluation.Evaluator;

public final class RankingEvaluationRunner {

  private static final String RANKING_FAILURE = "RANKING_FAILED";
  private final CandidateMatchRanker ranker;
  private final CandidateMatchAggregator aggregator;
  private final RubricWeightsResolver rubricWeightsResolver;
  private final int rankingK;
  private final Evaluator scoreEvaluator;

  public RankingEvaluationRunner(
      CandidateMatchRanker ranker,
      CandidateMatchAggregator aggregator,
      RubricWeightsResolver rubricWeightsResolver,
      int rankingK,
      Evaluator scoreEvaluator) {
    this.ranker = ranker;
    this.aggregator = aggregator;
    this.rubricWeightsResolver = rubricWeightsResolver;
    this.rankingK = rankingK;
    this.scoreEvaluator = scoreEvaluator;
  }

  public RankingEvaluationResult evaluate(
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail,
      Map<String, List<Candidate>> rankingPoolsByJobId) {
    validateInputs(goldenSet, candidatesByEmail, rankingPoolsByJobId);
    List<RankingCaseResult> results = new ArrayList<>();
    List<EvaluationMetricValue> metrics = new ArrayList<>();
    List<EvaluationMetricValue> maeMetrics = new ArrayList<>();
    List<EvaluationMetricValue> rmseMetrics = new ArrayList<>();
    for (GoldenJobCase jobCase : goldenSet) {
      RankingCaseResult result = evaluateCase(jobCase, rankingPoolsByJobId.get(jobCase.jobId()));
      results.add(result);
      if (result.status() == EvaluationStageStatus.COMPLETED) {
        metrics.add(result.ndcgAt5());
        if (result.meanAbsoluteError().isApplicable()) {
          maeMetrics.add(result.meanAbsoluteError());
        }
        if (result.rootMeanSquaredError().isApplicable()) {
          rmseMetrics.add(result.rootMeanSquaredError());
        }
      }
    }
    return new RankingEvaluationResult(
        results,
        EvaluationMetricCalculator.macroAverage(metrics),
        EvaluationMetricCalculator.macroAverage(maeMetrics),
        EvaluationMetricCalculator.macroAverage(rmseMetrics));
  }

  public RankingCaseResult evaluateCase(GoldenJobCase jobCase, List<Candidate> rankingPool) {
    Map<String, Integer> labels = normalizedLabels(jobCase);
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
          EvaluationMetricValue.notApplicable("NO_RANKED_CANDIDATES"),
          EvaluationMetricValue.notApplicable("NO_RANKED_CANDIDATES"),
          0,
          0,
          0,
          Map.of());
    }
    try {
      List<List<CandidateChunkRanking>> chunks =
          ranker.rankChunks(position(jobCase), rankingPool, rubricWeightsResolver.resolve(null));
      validateRankerOutput(rankingPool, chunks);
      List<RankedCandidate> ranked = aggregator.aggregate(rankingPool, chunks);
      validateAggregatedOutput(rankingPool, ranked);
      List<String> rankedEmails =
          ranked.stream()
              .map(candidate -> Candidate.normalizeEmail(candidate.candidate().email()))
              .toList();
      EvaluationMetricValue ndcg =
          EvaluationMetricCalculator.ndcgAtK(
              rankedEmails,
              labels,
              poolEmails.stream()
                  .map(Candidate::normalizeEmail)
                  .filter(labels::containsKey)
                  .collect(java.util.stream.Collectors.toSet()),
              rankingK);
      ScoreEvaluation scoreEvaluation = evaluateScores(jobCase, ranked, labels);
      int rankedJudgedCount = (int) rankedEmails.stream().filter(labels::containsKey).count();
      int unjudgedCount = rankedEmails.size() - rankedJudgedCount;
      int scoreJudgedCount =
          (int)
              ranked.stream()
                  .map(result -> Candidate.normalizeEmail(result.candidate().email()))
                  .filter(labels::containsKey)
                  .count();
      return new RankingCaseResult(
          jobCase.jobId(),
          EvaluationStageStatus.COMPLETED,
          ndcg,
          poolIds.size(),
          scoreJudgedCount,
          unjudgedCount,
          null,
          ranked,
          scoreEvaluation.mae(),
          scoreEvaluation.rmse(),
          scoreEvaluation.passed(),
          scoreEvaluation.flagged(),
          scoreEvaluation.failed(),
          scoreEvaluation.labelCounts());
    } catch (RuntimeException exception) {
      return failed(jobCase.jobId(), poolIds.size());
    }
  }

  private ScoreEvaluation evaluateScores(
      GoldenJobCase jobCase, List<RankedCandidate> ranked, Map<String, Integer> labels) {
    List<Double> returnedScores = new ArrayList<>();
    List<Integer> referenceScores = new ArrayList<>();
    Map<String, Integer> labelCounts = new TreeMap<>();
    int passed = 0;
    int flagged = 0;
    int failed = 0;
    for (RankedCandidate result : ranked) {
      String email = Candidate.normalizeEmail(result.candidate().email());
      Integer reference = labels.get(email);
      if (reference == null) {
        continue;
      }
      BigDecimal rawScore = result.rubricScore().weightedTotalScore();
      if (rawScore == null
          || !Double.isFinite(rawScore.doubleValue())
          || rawScore.doubleValue() < 0
          || rawScore.doubleValue() > 100) {
        failed++;
        continue;
      }
      double score = rawScore.doubleValue();
      returnedScores.add(score);
      referenceScores.add(reference);
      String label = EvaluationMetricCalculator.matchingLabel((int) Math.round(score));
      labelCounts.merge(label, 1, Integer::sum);
      if (scoreEvaluator == null) continue;
      try {
        EvaluationResponse response =
            scoreEvaluator.evaluate(scoreRequest(jobCase, result, score, reference, label));
        if (usable(response)) {
          if (response.isPass()) {
            passed++;
          } else {
            flagged++;
          }
        } else {
          failed++;
        }
      } catch (RuntimeException exception) {
        failed++;
      }
    }
    return new ScoreEvaluation(
        EvaluationMetricCalculator.meanAbsoluteError(returnedScores, referenceScores),
        EvaluationMetricCalculator.rootMeanSquaredError(returnedScores, referenceScores),
        passed,
        flagged,
        failed,
        labelCounts);
  }

  private static EvaluationRequest scoreRequest(
      GoldenJobCase jobCase, RankedCandidate ranked, double score, int reference, String label) {
    String context =
        "Candidate evidence:\n"
            + ExplanationEvaluationRunner.candidateEvidenceForEvaluation(ranked.candidate())
            + "\nReturned weighted match score: "
            + score
            + "\nReference relevance score: "
            + reference
            + "\nmatchingLabel: "
            + label;
    return new EvaluationRequest(
        jobCase.jobDescription(), List.of(new Document(context)), ranked.explanation());
  }

  private static boolean usable(EvaluationResponse response) {
    if (response == null || !Float.isFinite(response.getScore())) {
      return false;
    }
    float score = response.getScore();
    return score >= 0 && score <= 1 && (response.isPass() ? score == 1 : score == 0);
  }

  private record ScoreEvaluation(
      EvaluationMetricValue mae,
      EvaluationMetricValue rmse,
      int passed,
      int flagged,
      int failed,
      Map<String, Integer> labelCounts) {}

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

  private static Map<String, Integer> normalizedLabels(GoldenJobCase jobCase) {
    Map<String, Integer> labels = new HashMap<>();
    for (ExpectedCandidate candidate : jobCase.expectedCandidates()) {
      labels.put(Candidate.normalizeEmail(candidate.email()), candidate.relevanceScore());
    }
    return Map.copyOf(labels);
  }

  private static JobOffer position(GoldenJobCase jobCase) {
    return new JobOffer(
        jobCase.jobId(), jobCase.jobId(), "", "", jobCase.jobDescription(), "", null, "", "");
  }

  private static RankingCaseResult failed(String jobId, int judgedCount) {
    return new RankingCaseResult(
        jobId,
        EvaluationStageStatus.FAILED,
        EvaluationMetricValue.notApplicable(RANKING_FAILURE),
        judgedCount,
        0,
        0,
        RANKING_FAILURE,
        List.of(),
        EvaluationMetricValue.notApplicable(RANKING_FAILURE),
        EvaluationMetricValue.notApplicable(RANKING_FAILURE),
        0,
        0,
        0,
        Map.of());
  }
}

package net.wowdev.ai.resume.matcher.evals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.wowdev.ai.resume.matcher.ingestion.CandidateEmbeddingDocumentBuilder;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchingProperties;
import net.wowdev.ai.resume.matcher.matching.QdrantCandidateSemanticRetriever;
import net.wowdev.ai.resume.matcher.matching.RubricWeightsResolver;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.springframework.ai.evaluation.Evaluator;
import org.springframework.ai.vectorstore.VectorStore;

public final class EvaluationHarness {

  private final GoldenSetLoader goldenSetLoader;
  private final CandidateFixtureLoader candidateFixtureLoader;
  private final EvaluationResourceLoader resourceLoader;
  private final EvaluationVectorStoreManager vectorStoreManager;
  private final CandidateEmbeddingDocumentBuilder documentBuilder;
  private final CandidateMatchRanker ranker;
  private final CandidateMatchAggregator aggregator;
  private final RubricWeightsResolver weightsResolver;
  private final CandidateMatchingProperties matchingProperties;
  private final Evaluator evaluator;
  private final EvaluationReportFactory reportFactory;
  private final EvaluationReportWriter reportWriter;

  public EvaluationHarness(
      GoldenSetLoader goldenSetLoader,
      CandidateFixtureLoader candidateFixtureLoader,
      EvaluationResourceLoader resourceLoader,
      EvaluationVectorStoreManager vectorStoreManager,
      CandidateEmbeddingDocumentBuilder documentBuilder,
      CandidateMatchRanker ranker,
      CandidateMatchAggregator aggregator,
      RubricWeightsResolver weightsResolver,
      CandidateMatchingProperties matchingProperties,
      Evaluator evaluator,
      ObjectMapper objectMapper) {
    this.goldenSetLoader = goldenSetLoader;
    this.candidateFixtureLoader = candidateFixtureLoader;
    this.resourceLoader = resourceLoader;
    this.vectorStoreManager = vectorStoreManager;
    this.documentBuilder = documentBuilder;
    this.ranker = ranker;
    this.aggregator = aggregator;
    this.weightsResolver = weightsResolver;
    this.matchingProperties = matchingProperties;
    this.evaluator = evaluator;
    this.reportFactory = new EvaluationReportFactory();
    this.reportWriter = new EvaluationReportWriter(objectMapper);
  }

  public EvaluationReport run(
      EvaluationProperties properties,
      String productionQdrantCollection,
      String chatModelId,
      String integrationMode) {
    Instant startedAt = Instant.now();
    byte[] goldenBytes = resourceLoader.read(properties.dataset(), "golden dataset");
    byte[] fixtureBytes = resourceLoader.read(properties.candidateFixtures(), "candidate fixtures");
    List<GoldenJobCase> goldenSet =
        goldenSetLoader.loadGoldenSet(new ByteArrayInputStream(goldenBytes));
    Map<String, Candidate> candidatesByEmail =
        candidateFixtureLoader.load(new ByteArrayInputStream(fixtureBytes));
    candidateFixtureLoader.validateCoverage(goldenSet, candidatesByEmail);

    RetrievalEvaluationResult retrieval = null;
    String runFailureCategory = null;
    if (runsRetrieval(properties.mode())) {
      try {
        retrieval =
            runRetrieval(properties, productionQdrantCollection, goldenSet, candidatesByEmail);
      } catch (RuntimeException exception) {
        retrieval = failedRetrieval(goldenSet, failureCategory(exception));
        if (hasCleanupFailure(exception)) {
          runFailureCategory = "CLEANUP_FAILED";
        }
      }
    }

    RankingEvaluationResult ranking = null;
    if (runsRanking(properties.mode()) || properties.mode() == EvaluationMode.EXPLANATION) {
      Map<String, List<Candidate>> rankingPools =
          rankingPools(properties.mode(), goldenSet, candidatesByEmail, retrieval);
      ranking =
          new RankingEvaluationRunner(
                  ranker,
                  aggregator,
                  weightsResolver,
                  properties.rankingK(),
                  runsExplanations(properties.mode()) ? evaluator : null)
              .evaluate(goldenSet, candidatesByEmail, rankingPools);
    }

    ExplanationEvaluationResult explanations = null;
    if (runsExplanations(properties.mode())) {
      explanations =
          new ExplanationEvaluationRunner(evaluator).evaluate(goldenSet, ranking.cases());
    }

    Instant endedAt = Instant.now();
    EvaluationRunMetadata metadata =
        new EvaluationRunMetadata(
            UUID.randomUUID().toString(),
            revision(goldenBytes, fixtureBytes),
            startedAt,
            endedAt,
            properties,
            chatModelId,
            runsRanking(properties.mode()) || runsExplanations(properties.mode())
                ? "spring-ai-Evaluator(score-discrepancy)+RelevancyEvaluator"
                : null,
            new EvaluationMatchingConfiguration(
                matchingProperties.getChunkSize(),
                matchingProperties.getPoolCap(),
                matchingProperties.getMaxResults()),
            integrationMode);
    EvaluationReport report =
        reportFactory.create(
            metadata, goldenSet, retrieval, ranking, explanations, runFailureCategory);
    reportWriter.write(report, Path.of(properties.report()));
    return report;
  }

  private RetrievalEvaluationResult runRetrieval(
      EvaluationProperties properties,
      String productionQdrantCollection,
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail) {
    CandidateMatchingProperties evaluationMatchingProperties =
        new CandidateMatchingProperties(
            Integer.toString(matchingProperties.getMaxResults()),
            Integer.toString(properties.retrievalK()),
            Integer.toString(matchingProperties.getChunkSize()));
    return vectorStoreManager.runWithTemporaryCollection(
        properties,
        productionQdrantCollection,
        evaluationVectorStore ->
            retrievalRunner(properties, evaluationVectorStore, evaluationMatchingProperties)
                .evaluate(goldenSet, candidatesByEmail));
  }

  private RetrievalEvaluationRunner retrievalRunner(
      EvaluationProperties properties,
      VectorStore evaluationVectorStore,
      CandidateMatchingProperties evaluationMatchingProperties) {
    return new RetrievalEvaluationRunner(
        evaluationVectorStore,
        new QdrantCandidateSemanticRetriever(evaluationVectorStore, evaluationMatchingProperties),
        documentBuilder,
        properties.retrievalK());
  }

  private static Map<String, List<Candidate>> rankingPools(
      EvaluationMode mode,
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail,
      RetrievalEvaluationResult retrieval) {
    Map<String, RetrievalCaseResult> retrievalByJob = new HashMap<>();
    if (retrieval != null) {
      retrieval.cases().forEach(result -> retrievalByJob.put(result.jobId(), result));
    }
    Map<String, List<Candidate>> pools = new HashMap<>();
    for (GoldenJobCase jobCase : goldenSet) {
      Set<String> judgedEmails = new HashSet<>();
      jobCase
          .expectedCandidates()
          .forEach(candidate -> judgedEmails.add(Candidate.normalizeEmail(candidate.email())));
      Set<String> eligibleEmails = new HashSet<>();
      if (mode == EvaluationMode.ALL) {
        RetrievalCaseResult retrievalCase = retrievalByJob.get(jobCase.jobId());
        if (retrievalCase != null && retrievalCase.status() == EvaluationStageStatus.COMPLETED) {
          eligibleEmails.addAll(retrievalCase.retrievedCandidateEmails());
        }
        eligibleEmails.retainAll(
            candidatesByEmail.keySet().stream()
                .map(Candidate::normalizeEmail)
                .collect(java.util.stream.Collectors.toSet()));
      } else {
        eligibleEmails.addAll(judgedEmails);
      }
      List<Candidate> pool =
          eligibleEmails.stream()
              .map(candidatesByEmail::get)
              .filter(candidate -> candidate != null)
              .sorted(java.util.Comparator.comparing(Candidate::email))
              .toList();
      pools.put(jobCase.jobId(), pool);
    }
    return Map.copyOf(pools);
  }

  private static RetrievalEvaluationResult failedRetrieval(
      List<GoldenJobCase> goldenSet, String failureCategory) {
    List<RetrievalCaseResult> failures = new ArrayList<>();
    for (GoldenJobCase jobCase : goldenSet) {
      int relevant =
          (int)
              jobCase.expectedCandidates().stream()
                  .filter(
                      candidate ->
                          EvaluationMetricCalculator.isRelevant(candidate.relevanceScore()))
                  .count();
      failures.add(
          new RetrievalCaseResult(
              jobCase.jobId(),
              EvaluationStageStatus.FAILED,
              EvaluationMetricValue.notApplicable(failureCategory),
              relevant,
              0,
              0,
              failureCategory,
              List.of()));
    }
    return new RetrievalEvaluationResult(failures, new EvaluationMetricAggregate(null, 0));
  }

  private static String failureCategory(RuntimeException exception) {
    if (exception instanceof EvaluationVectorStoreException vectorStoreException) {
      return vectorStoreException.failureCategory();
    }
    return "RETRIEVAL_UNAVAILABLE";
  }

  private static boolean hasCleanupFailure(RuntimeException exception) {
    if (exception instanceof EvaluationVectorStoreException vectorStoreException
        && "CLEANUP_FAILED".equals(vectorStoreException.failureCategory())) {
      return true;
    }
    for (Throwable suppressed : exception.getSuppressed()) {
      if (suppressed instanceof EvaluationVectorStoreException vectorStoreException
          && "CLEANUP_FAILED".equals(vectorStoreException.failureCategory())) {
        return true;
      }
    }
    return false;
  }

  private static boolean runsRetrieval(EvaluationMode mode) {
    return mode == EvaluationMode.RETRIEVAL || mode == EvaluationMode.ALL;
  }

  private static boolean runsRanking(EvaluationMode mode) {
    return mode == EvaluationMode.RANKING || mode == EvaluationMode.ALL;
  }

  private static boolean runsExplanations(EvaluationMode mode) {
    return mode == EvaluationMode.EXPLANATION || mode == EvaluationMode.ALL;
  }

  private static String revision(byte[] goldenSet, byte[] fixtures) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      digest.update(goldenSet);
      digest.update((byte) 0);
      digest.update(fixtures);
      return "sha256:" + java.util.HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable");
    }
  }
}

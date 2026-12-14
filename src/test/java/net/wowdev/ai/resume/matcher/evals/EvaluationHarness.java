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

    RetrievalRun retrievalRun =
        evaluateRetrieval(properties, productionQdrantCollection, goldenSet, candidatesByEmail);
    RankingEvaluationResult ranking =
        evaluateRanking(properties, goldenSet, candidatesByEmail, retrievalRun.result());
    ExplanationEvaluationResult explanations =
        evaluateExplanations(properties.mode(), goldenSet, ranking);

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
            metadata,
            goldenSet,
            retrievalRun.result(),
            ranking,
            explanations,
            retrievalRun.failureCategory());
    reportWriter.write(report, Path.of(properties.report()));
    return report;
  }

  private RetrievalRun evaluateRetrieval(
      EvaluationProperties properties,
      String productionQdrantCollection,
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail) {
    if (!runsRetrieval(properties.mode())) {
      return new RetrievalRun(null, null);
    }
    try {
      return new RetrievalRun(
          runRetrieval(properties, productionQdrantCollection, goldenSet, candidatesByEmail), null);
    } catch (RuntimeException exception) {
      return new RetrievalRun(
          failedRetrieval(goldenSet, failureCategory(exception)),
          hasCleanupFailure(exception) ? "CLEANUP_FAILED" : null);
    }
  }

  private RankingEvaluationResult evaluateRanking(
      EvaluationProperties properties,
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail,
      RetrievalEvaluationResult retrieval) {
    if (!runsRanking(properties.mode()) && properties.mode() != EvaluationMode.EXPLANATION) {
      return null;
    }
    return new RankingEvaluationRunner(
            ranker,
            aggregator,
            weightsResolver,
            properties.rankingK(),
            runsExplanations(properties.mode()) ? evaluator : null)
        .evaluate(
            goldenSet,
            candidatesByEmail,
            rankingPools(properties, goldenSet, candidatesByEmail, retrieval));
  }

  private ExplanationEvaluationResult evaluateExplanations(
      EvaluationMode mode, List<GoldenJobCase> goldenSet, RankingEvaluationResult ranking) {
    if (!runsExplanations(mode)) {
      return null;
    }
    return new ExplanationEvaluationRunner(evaluator).evaluate(goldenSet, ranking.cases());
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
      EvaluationProperties properties,
      List<GoldenJobCase> goldenSet,
      Map<String, Candidate> candidatesByEmail,
      RetrievalEvaluationResult retrieval) {
    Map<String, RetrievalCaseResult> retrievalByJob = indexRetrieval(retrieval);
    Set<String> availableEmails = normalizedEmails(candidatesByEmail);
    Map<String, List<Candidate>> pools = new HashMap<>();
    for (GoldenJobCase jobCase : goldenSet) {
      Set<String> eligible = eligibleEmails(properties.mode(), jobCase, retrievalByJob);
      eligible.retainAll(availableEmails);
      pools.put(jobCase.jobId(), candidates(eligible, candidatesByEmail));
    }
    return Map.copyOf(pools);
  }

  private static Set<String> eligibleEmails(
      EvaluationMode mode, GoldenJobCase jobCase, Map<String, RetrievalCaseResult> retrievalByJob) {
    if (mode != EvaluationMode.ALL) {
      return jobCase.expectedCandidates().stream()
          .map(candidate -> Candidate.normalizeEmail(candidate.email()))
          .collect(java.util.stream.Collectors.toSet());
    }
    RetrievalCaseResult result = retrievalByJob.get(jobCase.jobId());
    if (result == null || result.status() != EvaluationStageStatus.COMPLETED) {
      return new HashSet<>();
    }
    return new HashSet<>(result.retrievedCandidateEmails());
  }

  private static Set<String> normalizedEmails(Map<String, Candidate> candidatesByEmail) {
    return candidatesByEmail.keySet().stream()
        .map(Candidate::normalizeEmail)
        .collect(java.util.stream.Collectors.toSet());
  }

  private static List<Candidate> candidates(
      Set<String> emails, Map<String, Candidate> candidatesByEmail) {
    return emails.stream()
        .map(candidatesByEmail::get)
        .filter(java.util.Objects::nonNull)
        .sorted(java.util.Comparator.comparing(Candidate::email))
        .toList();
  }

  private static Map<String, RetrievalCaseResult> indexRetrieval(RetrievalEvaluationResult result) {
    if (result == null) {
      return Map.of();
    }
    return index(result.cases(), RetrievalCaseResult::jobId);
  }

  private static <T> Map<String, T> index(
      List<T> cases, java.util.function.Function<T, String> jobId) {
    Map<String, T> indexed = new HashMap<>();
    cases.forEach(item -> indexed.put(jobId.apply(item), item));
    return indexed;
  }

  private record RetrievalRun(RetrievalEvaluationResult result, String failureCategory) {}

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

package net.wowdev.ai.resume.matcher.matching;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchItemResponse;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchRequest;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchResponse;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import net.wowdev.ai.resume.matcher.repository.JobOfferRepository;
import net.wowdev.ai.resume.matcher.service.JobOfferNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
public class CandidateMatchService {

  private static final Logger logger = LoggerFactory.getLogger(CandidateMatchService.class);

  public static final String CHUNK_RANKING = "CHUNK-RANKING";
  public static final String SKIPPED_EMPTY_POOL = "SKIPPED-EMPTY-POOL";
  public static final String CANDIDATE_RESOLUTION = "CANDIDATE-RESOLUTION";
  public static final String RESULT_AGGREGATION = "RESULT-AGGREGATION";
  public static final String COMPLETED = "COMPLETED";
  public static final String POSITION_LOAD = "POSITION-LOAD";
  public static final String STORAGE_UNAVAILABLE = "STORAGE-UNAVAILABLE";
  public static final String NOT_FOUND = "NOT-FOUND";
  public static final String INVALID_RANKING_RESULT = "INVALID-RANKING-RESULT";
  public static final String RESPONSE = "RESPONSE";
  public static final String RANKING_FAILED = "RANKING-FAILED";
  public static final String EMPTY = "EMPTY";
  public static final String SEMANTIC_RETRIEVAL = "SEMANTIC-RETRIEVAL";
  public static final String RETRIEVAL_UNAVAILABLE = "RETRIEVAL-UNAVAILABLE";

  private final JobOfferRepository jobOfferRepository;
  private final CandidateSemanticRetriever semanticRetriever;
  private final CandidatePoolResolver poolResolver;
  private final CandidateMatchRanker ranker;
  private final CandidateMatchAggregator aggregator;
  private final RubricWeightsResolver rubricWeightsResolver;
  private final RequestCostCalculator requestCostCalculator;

  @Autowired
  public CandidateMatchService(
      JobOfferRepository jobOfferRepository,
      CandidateSemanticRetriever semanticRetriever,
      CandidatePoolResolver poolResolver,
      CandidateMatchRanker ranker,
      CandidateMatchAggregator aggregator,
      RubricWeightsResolver rubricWeightsResolver,
      RequestCostCalculator requestCostCalculator) {
    this.jobOfferRepository = jobOfferRepository;
    this.semanticRetriever = semanticRetriever;
    this.poolResolver = poolResolver;
    this.ranker = ranker;
    this.aggregator = aggregator;
    this.rubricWeightsResolver = rubricWeightsResolver;
    this.requestCostCalculator = requestCostCalculator;
  }

  public CandidateMatchService(
      JobOfferRepository jobOfferRepository,
      CandidateSemanticRetriever semanticRetriever,
      CandidatePoolResolver poolResolver,
      CandidateMatchRanker ranker,
      CandidateMatchAggregator aggregator,
      RubricWeightsResolver rubricWeightsResolver) {
    this(
        jobOfferRepository,
        semanticRetriever,
        poolResolver,
        ranker,
        aggregator,
        rubricWeightsResolver,
        new RequestCostCalculator(new CandidateMatchingPricing("0.10", "0.50")));
  }

  public CandidateMatchResponse findMatches(String positionId, CandidateMatchRequest request) {
    JobOffer position = loadPosition(positionId);
    RequestMeasurementContext measurements = new RequestMeasurementContext();
    RubricWeights rubricWeights = rubricWeightsResolver.resolve(request);
    Set<String> retrievedEmails;
    try {
      String semanticQuery = semanticQuery(position);
      logger.info("Vector Store Semantic Search started");
      long retrievalStarted = System.nanoTime();
      CandidateRetrievalResult retrieval =
          semanticRetriever.retrieveWithMeasurements(semanticQuery);
      if (retrieval == null) {
        retrievedEmails = semanticRetriever.retrieveCandidateEmails(semanticQuery);
        measurements.recordRag((System.nanoTime() - retrievalStarted) / 1_000_000, null);
      } else {
        retrievedEmails = retrieval.candidateEmails();
        measurements.recordRag(retrieval.durationMillis(), retrieval.usage());
      }
      logSuccess(SEMANTIC_RETRIEVAL, COMPLETED);
    } catch (RuntimeException exception) {
      logFailure(SEMANTIC_RETRIEVAL, RETRIEVAL_UNAVAILABLE);
      throw new CandidateMatchingUnavailableException(exception);
    }

    List<Candidate> candidates;
    try {
      candidates = poolResolver.resolve(retrievedEmails);
      logSuccess(CANDIDATE_RESOLUTION, candidates.isEmpty() ? EMPTY : COMPLETED);
    } catch (RuntimeException exception) {
      logFailure(CANDIDATE_RESOLUTION, STORAGE_UNAVAILABLE);
      throw new CandidateMatchingUnavailableException(exception);
    }
    if (candidates.isEmpty()) {
      logSuccess(CHUNK_RANKING, SKIPPED_EMPTY_POOL);
      logSuccess(RESPONSE, EMPTY);
      return new CandidateMatchResponse(
          position.id(), List.of(), measurements.snapshot(requestCostCalculator));
    }

    List<List<CandidateChunkRanking>> chunkRankings;
    try {
      CandidateMatchRanker.MeasuredCandidateRankings measuredRankings =
          ranker.rankChunksWithMeasurements(position, candidates, rubricWeights);
      if (measuredRankings == null) {
        chunkRankings = ranker.rankChunks(position, candidates, rubricWeights);
      } else {
        chunkRankings = measuredRankings.rankings();
        measuredRankings.measurements().forEach(measurements::recordLlm);
      }
      logSuccess(CHUNK_RANKING, COMPLETED);
    } catch (RuntimeException exception) {
      logFailure(CHUNK_RANKING, RANKING_FAILED);
      exception.printStackTrace();
      throw new CandidateMatchingUnavailableException(exception);
    }

    try {
      List<CandidateMatchItemResponse> items =
          aggregator.aggregate(candidates, chunkRankings).stream()
              .map(
                  ranked -> {
                    if (ranked == null || ranked.candidate() == null) {
                      throw new IllegalStateException(
                          "Aggregated ranking is missing candidate data");
                    }
                    return CandidateMatchItemResponse.from(
                        ranked.rank(),
                        ranked.rubricScore(),
                        ranked.candidate(),
                        ranked.explanation());
                  })
              .toList();
      logSuccess(RESULT_AGGREGATION, COMPLETED);
      CandidateMatchResponse response =
          new CandidateMatchResponse(
              position.id(), items, measurements.snapshot(requestCostCalculator));
      logSuccess(RESPONSE, COMPLETED);
      return response;
    } catch (RuntimeException exception) {
      logFailure(RESULT_AGGREGATION, INVALID_RANKING_RESULT);
      exception.printStackTrace();
      throw new CandidateMatchingUnavailableException(exception);
    }
  }

  private JobOffer loadPosition(String positionId) {
    try {
      var position = jobOfferRepository.findById(positionId);
      if (position.isEmpty()) {
        logSuccess(POSITION_LOAD, NOT_FOUND);
        throw new JobOfferNotFoundException(positionId);
      }
      logSuccess(POSITION_LOAD, COMPLETED);
      return position.get();
    } catch (DataAccessException exception) {
      logFailure(POSITION_LOAD, STORAGE_UNAVAILABLE);
      throw new CandidateMatchingUnavailableException(exception);
    }
  }

  private void logSuccess(String stage, String outcome) {
    logger.info("Candidate matching stage = {}, outcome = {}", stage, outcome);
  }

  private void logFailure(String stage, String category) {
    logger.warn(
        "Candidate matching stage = {}, outcome = {}, category = {}", stage, "FAILED", category);
  }

  private String semanticQuery(JobOffer position) {
    return List.of(
            value(position.jobTitle()),
            value(position.jobDescription()),
            value(position.requiredQualifications()))
        .stream()
        .filter(field -> !field.isBlank())
        .collect(Collectors.joining(" "));
  }

  private String value(String field) {
    return field == null ? "" : field;
  }
}

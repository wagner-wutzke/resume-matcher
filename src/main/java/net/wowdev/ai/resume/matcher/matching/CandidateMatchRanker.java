package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Service;

@Service
public class CandidateMatchRanker {

  private static final String RANKING_RESPONSE_SCHEMA =
      """
      {
        "type": "object",
        "additionalProperties": false,
        "required": ["items"],
        "properties": {
          "items": {
            "type": "array",
            "items": {
              "type": "object",
              "additionalProperties": false,
              "required": ["candidateId", "weightedTotalScore", "rubricBreakdown", "explanation"],
              "properties": {
                "candidateId": {"type": "string"},
                "weightedTotalScore": {"type": "number"},
                "rubricBreakdown": {
                  "type": "object",
                  "additionalProperties": false,
                  "required": ["requiredSkills", "yearsOfExperience", "professionalExperience", "certifications"],
                  "properties": {
                    "requiredSkills": {"$ref": "#/$defs/criterion"},
                    "yearsOfExperience": {"$ref": "#/$defs/criterion"},
                    "professionalExperience": {"$ref": "#/$defs/criterion"},
                    "certifications": {"$ref": "#/$defs/criterion"}
                  }
                },
                "explanation": {"type": "string"}
              }
            }
          }
        },
        "$defs": {
          "criterion": {
            "type": "object",
            "additionalProperties": false,
            "required": ["weight", "rawScore", "weightedScore", "citation"],
            "properties": {
              "weight": {"type": "number"},
              "rawScore": {"type": "integer", "minimum": 0, "maximum": 5},
              "weightedScore": {"type": "number"},
              "citation": {"type": "string"}
            }
          }
        }
      }
      """;

  private final ChatClient chatClient;
  private final CandidateMatchPromptBuilder promptBuilder;
  private final CandidateMatchingProperties properties;
  private final RubricScoreCalculator rubricScoreCalculator;

  public CandidateMatchRanker(
      ChatClient.Builder chatClientBuilder,
      CandidateMatchPromptBuilder promptBuilder,
      CandidateMatchingProperties properties,
      RubricScoreCalculator rubricScoreCalculator) {
    this.chatClient = chatClientBuilder.build();
    this.promptBuilder = promptBuilder;
    this.properties = properties;
    this.rubricScoreCalculator = rubricScoreCalculator;
  }

  public List<List<CandidateChunkRanking>> rankChunks(
      JobOffer position, List<Candidate> candidates, RubricWeights rubricWeights) {
    return rankChunksWithMeasurements(position, candidates, rubricWeights).rankings();
  }

  public MeasuredCandidateRankings rankChunksWithMeasurements(
      JobOffer position, List<Candidate> candidates, RubricWeights rubricWeights) {
    List<List<Candidate>> chunks = partition(candidates);
    if (chunks.isEmpty()) {
      return new MeasuredCandidateRankings(List.of(), List.of());
    }

    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      CompletionService<ChunkResult> completionService = new ExecutorCompletionService<>(executor);
      List<Future<ChunkResult>> futures = new ArrayList<>();
      for (int index = 0; index < chunks.size(); index++) {
        int chunkIndex = index;
        List<Candidate> chunk = chunks.get(index);
        futures.add(
            completionService.submit(
                () -> new ChunkResult(chunkIndex, rankChunk(position, chunk, rubricWeights))));
      }

      List<List<CandidateChunkRanking>> results =
          new ArrayList<>(java.util.Collections.nCopies(chunks.size(), null));
      List<LlmOperationMeasurement> measurements =
          new ArrayList<>(java.util.Collections.nCopies(chunks.size(), null));
      try {
        for (int completed = 0; completed < chunks.size(); completed++) {
          ChunkResult result = completionService.take().get();
          results.set(result.index(), result.rankings());
          measurements.set(result.index(), result.measurement());
        }
      } catch (InterruptedException exception) {
        cancel(futures);
        Thread.currentThread().interrupt();
        throw new CandidateChunkRankingException();
      } catch (ExecutionException | CancellationException exception) {
        cancel(futures);
        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
        throw new CandidateChunkRankingException(cause);
      }
      return new MeasuredCandidateRankings(
          results.stream().map(List::copyOf).toList(), List.copyOf(measurements));
    }
  }

  private ChunkRankResult rankChunk(
      JobOffer position, List<Candidate> chunk, RubricWeights rubricWeights) {
    String promptText = promptBuilder.build(position, chunk, rubricWeights);

    long started = System.nanoTime();
    var responseEntity =
        chatClient
            .prompt()
            .options(
                OpenAiChatOptions.builder()
                    .temperature(properties.getTemperature())
                    .topP(properties.getTopP())
                    .seed(properties.getSeed())
                    .responseFormat(
                        OpenAiChatModel.ResponseFormat.builder()
                            .type(OpenAiChatModel.ResponseFormat.Type.JSON_SCHEMA)
                            .jsonSchema(RANKING_RESPONSE_SCHEMA)
                            .strict(true)
                            .build()))
            .user(promptText)
            .call()
            .responseEntity(RankingResponse.class);
    var chatResponse = responseEntity.response();
    var usage = chatResponse == null ? null : chatResponse.getMetadata().getUsage();
    var measurement = new LlmOperationMeasurement((System.nanoTime() - started) / 1_000_000, usage);
    RankingResponse response = responseEntity.entity();
    if (response == null || response.items() == null) {
      throw new CandidateChunkRankingException();
    }
    List<CandidateChunkRanking> rankings =
        response.items().stream()
            .map(
                item -> {
                  RubricBreakdown breakdown = item.rubricBreakdown();
                  CandidateRubricScore rubricScore =
                      rubricScoreCalculator.calculate(
                          rubricWeights,
                          new RubricEvidence(
                              evidence(breakdown.requiredSkills()),
                              evidence(breakdown.yearsOfExperience()),
                              evidence(breakdown.professionalExperience()),
                              evidence(breakdown.certifications())));
                  return new CandidateChunkRanking(
                      item.candidateId(), 0, item.explanation(), rubricScore);
                })
            .toList();
    return new ChunkRankResult(rankings, measurement);
  }

  private RubricCriterionEvidence evidence(RubricCriterionScore score) {
    return new RubricCriterionEvidence(score.rawScore(), score.citation());
  }

  private List<List<Candidate>> partition(List<Candidate> candidates) {
    List<List<Candidate>> chunks = new ArrayList<>();
    for (int start = 0; start < candidates.size(); start += properties.getChunkSize()) {
      int end = Math.min(start + properties.getChunkSize(), candidates.size());
      chunks.add(List.copyOf(candidates.subList(start, end)));
    }
    return List.copyOf(chunks);
  }

  private void cancel(List<Future<ChunkResult>> futures) {
    futures.forEach(future -> future.cancel(true));
  }

  private record ChunkResult(int index, ChunkRankResult chunkRankResult) {
    private List<CandidateChunkRanking> rankings() {
      return chunkRankResult.rankings();
    }

    private LlmOperationMeasurement measurement() {
      return chunkRankResult.measurement();
    }
  }

  private record ChunkRankResult(
      List<CandidateChunkRanking> rankings, LlmOperationMeasurement measurement) {}

  public record MeasuredCandidateRankings(
      List<List<CandidateChunkRanking>> rankings, List<LlmOperationMeasurement> measurements) {}

  record RankingResponse(List<RankingItem> items) {}

  record RankingItem(
      String candidateId,
      BigDecimal weightedTotalScore,
      RubricBreakdown rubricBreakdown,
      String explanation) {}
}

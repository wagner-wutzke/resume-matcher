package net.wowdev.ai.resume.matcher.matching;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.math.BigDecimal;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Service;

@Service
public class CandidateMatchRanker {

  private final ChatClient chatClient;
  private final CandidateMatchPromptBuilder promptBuilder;
  private final CandidateMatchingProperties properties;

  public CandidateMatchRanker(
      ChatClient.Builder chatClientBuilder,
      CandidateMatchPromptBuilder promptBuilder,
      CandidateMatchingProperties properties) {
    this.chatClient = chatClientBuilder.build();
    this.promptBuilder = promptBuilder;
    this.properties = properties;
  }

  public List<List<CandidateChunkRanking>> rankChunks(
      JobOffer position, List<Candidate> candidates, RubricWeights rubricWeights) {
    List<List<Candidate>> chunks = partition(candidates);
    if (chunks.isEmpty()) {
      return List.of();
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
      try {
        for (int completed = 0; completed < chunks.size(); completed++) {
          ChunkResult result = completionService.take().get();
          results.set(result.index(), result.rankings());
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
      return results.stream().map(List::copyOf).toList();
    }
  }

  private List<CandidateChunkRanking> rankChunk(
      JobOffer position, List<Candidate> chunk, RubricWeights rubricWeights) {
    String promptText = promptBuilder.build(position, chunk, rubricWeights);

    RankingResponse response =
        chatClient
            .prompt()
            .options(
                OpenAiChatOptions.builder()
                    .temperature(properties.getTemperature())
                    .topP(properties.getTopP())
                    .seed(properties.getSeed()))
            .user(promptText)
            .call()
            .entity(RankingResponse.class);
    if (response == null || response.items() == null) {
      throw new CandidateChunkRankingException();
    }
    return response.items().stream()
        .map(
            item ->
                new CandidateChunkRanking(
                    item.candidateId(),
                    0,
                    item.explanation(),
                    new CandidateRubricScore(
                        item.weightedTotalScore() == null
                            ? BigDecimal.ZERO
                            : item.weightedTotalScore(),
                        item.rubricBreakdown())))
        .toList();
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

  private record ChunkResult(int index, List<CandidateChunkRanking> rankings) {}

  record RankingResponse(List<RankingItem> items) {}

  record RankingItem(
      String candidateId,
      BigDecimal weightedTotalScore,
      RubricBreakdown rubricBreakdown,
      String explanation) {}
}

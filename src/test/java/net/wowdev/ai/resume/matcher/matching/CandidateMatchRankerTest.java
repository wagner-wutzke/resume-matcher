package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.core.io.ClassPathResource;

class CandidateMatchRankerTest {

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final CandidateMatchPromptBuilder promptBuilder =
      new CandidateMatchPromptBuilder(
          objectMapper, new ClassPathResource("prompts/rank-candidates.st"));

  @Test
  void shouldRunOneVirtualThreadPerChunkAndJoinResultsInChunkOrder() throws Exception {
    ChatModel chatModel = mock(ChatModel.class);
    CountDownLatch workersEntered = new CountDownLatch(3);
    ConcurrentLinkedQueue<Boolean> virtualThreads = new ConcurrentLinkedQueue<>();
    AtomicInteger calls = new AtomicInteger();
    when(chatModel.call(any(Prompt.class)))
        .thenAnswer(
            invocation -> {
              virtualThreads.add(Thread.currentThread().isVirtual());
              calls.incrementAndGet();
              workersEntered.countDown();
              if (!workersEntered.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Chunk workers did not run in parallel");
              }
              return responseFor(invocation.getArgument(0));
            });
    CandidateMatchRanker ranker = ranker(chatModel, 2);

    List<List<CandidateChunkRanking>> result =
        ranker.rankChunks(position(), candidates(5), defaultWeights());

    assertThat(calls).hasValue(3);
    assertThat(virtualThreads).containsOnly(true);
    assertThat(result).extracting(List::size).containsExactly(2, 2, 1);
    assertThat(result.get(0))
        .extracting(CandidateChunkRanking::candidateId)
        .containsExactly("candidate-1", "candidate-2");
    assertThat(result.get(1))
        .extracting(CandidateChunkRanking::candidateId)
        .containsExactly("candidate-3", "candidate-4");
    assertThat(result.get(2))
        .extracting(CandidateChunkRanking::candidateId)
        .containsExactly("candidate-5");
  }

  @Test
  void shouldCancelOtherWorkersAndFailWithoutReturningPartialRankings() throws Exception {
    ChatModel chatModel = mock(ChatModel.class);
    CountDownLatch otherWorkersEntered = new CountDownLatch(2);
    AtomicInteger interruptedWorkers = new AtomicInteger();
    when(chatModel.call(any(Prompt.class)))
        .thenAnswer(
            invocation -> {
              String prompt = ((Prompt) invocation.getArgument(0)).getContents();
              if (prompt.contains("candidate-1")) {
                if (!otherWorkersEntered.await(5, TimeUnit.SECONDS)) {
                  throw new IllegalStateException("Other chunk workers did not start");
                }
                throw new IllegalStateException("Sensitive provider failure");
              }
              otherWorkersEntered.countDown();
              try {
                new CountDownLatch(1).await();
                return responseFor(invocation.getArgument(0));
              } catch (InterruptedException exception) {
                interruptedWorkers.incrementAndGet();
                Thread.currentThread().interrupt();
                throw exception;
              }
            });
    CandidateMatchRanker ranker = ranker(chatModel, 1);

    assertThatThrownBy(() -> ranker.rankChunks(position(), candidates(3), defaultWeights()))
        .isInstanceOf(CandidateChunkRankingException.class)
        .hasMessage("Candidate chunk ranking failed");
    assertThat(interruptedWorkers).hasValue(2);
  }

  @Test
  void shouldSkipModelCallsWhenCandidatePoolIsEmpty() {
    ChatModel chatModel = mock(ChatModel.class);
    CandidateMatchRanker ranker = ranker(chatModel, 2);

    assertThat(ranker.rankChunks(position(), List.of(), defaultWeights())).isEmpty();

    verifyNoInteractions(chatModel);
  }

  @Test
  void shouldFailWhenModelReturnsNoResponse() {
    ChatModel chatModel = mock(ChatModel.class);
    when(chatModel.call(any(Prompt.class))).thenReturn(null);
    CandidateMatchRanker ranker = ranker(chatModel, 2);

    assertThatThrownBy(() -> ranker.rankChunks(position(), candidates(1), defaultWeights()))
        .isInstanceOf(CandidateChunkRankingException.class)
        .hasMessage("Candidate chunk ranking failed");
  }

  @Test
  void shouldRequestStrictJsonSchemaOutputFromTheChatModel() throws Exception {
    ChatModel chatModel = mock(ChatModel.class);
    AtomicReference<OpenAiChatOptions> receivedOptions = new AtomicReference<>();
    when(chatModel.call(any(Prompt.class)))
        .thenAnswer(
            invocation -> {
              Prompt prompt = invocation.getArgument(0);
              receivedOptions.set((OpenAiChatOptions) prompt.getOptions());
              return responseFor(prompt);
            });
    CandidateMatchRanker ranker = ranker(chatModel, 2);

    ranker.rankChunks(position(), candidates(1), defaultWeights());

    OpenAiChatModel.ResponseFormat responseFormat = receivedOptions.get().getResponseFormat();
    assertThat(responseFormat.getType()).isEqualTo(OpenAiChatModel.ResponseFormat.Type.JSON_SCHEMA);
    assertThat(responseFormat.getStrict()).isTrue();
    JsonNode schema = objectMapper.readTree(responseFormat.getJsonSchema());
    assertThat(schema.path("properties").path("items").path("type").asText()).isEqualTo("array");
    assertThat(schema.path("properties").path("items").path("items").path("required"))
        .extracting(JsonNode::asText)
        .containsExactly("candidateId", "weightedTotalScore", "rubricBreakdown", "explanation");
  }

  @Test
  void shouldCalculateWeightedScoresFromRawScoresAndEffectiveWeights() throws Exception {
    ChatModel chatModel = mock(ChatModel.class);
    when(chatModel.call(any(Prompt.class)))
        .thenAnswer(
            invocation -> {
              ChatResponse response = responseFor(invocation.getArgument(0));
              JsonNode parsed = objectMapper.readTree(response.getResult().getOutput().getText());
              ObjectNode item = (ObjectNode) parsed.path("items").get(0);
              item.put("weightedTotalScore", 999.0);
              ObjectNode breakdown = (ObjectNode) item.path("rubricBreakdown");
              setCriterion(breakdown, "requiredSkills", 5);
              setCriterion(breakdown, "yearsOfExperience", 4);
              setCriterion(breakdown, "professionalExperience", 3);
              setCriterion(breakdown, "certifications", 2);
              return new ChatResponse(
                  List.of(
                      new Generation(
                          new AssistantMessage(objectMapper.writeValueAsString(parsed)))));
            });
    CandidateMatchRanker ranker = ranker(chatModel, 2);

    CandidateChunkRanking ranking =
        ranker.rankChunks(position(), candidates(1), defaultWeights()).getFirst().getFirst();

    assertThat(ranking.rubricScore().weightedTotalScore()).isEqualByComparingTo("76.0");
    RubricBreakdown calculatedBreakdown = ranking.rubricScore().rubricBreakdown();
    assertThat(calculatedBreakdown.requiredSkills().weight()).isEqualByComparingTo("40");
    assertThat(calculatedBreakdown.requiredSkills().weightedScore()).isEqualByComparingTo("40.0");
    assertThat(calculatedBreakdown.yearsOfExperience().weightedScore())
        .isEqualByComparingTo("12.0");
    assertThat(calculatedBreakdown.professionalExperience().weightedScore())
        .isEqualByComparingTo("18.0");
    assertThat(calculatedBreakdown.certifications().weightedScore()).isEqualByComparingTo("6.0");
  }

  @Test
  void shouldReturnProviderUsageAndElapsedTimeWithChunkRanking() {
    ChatModel chatModel = mock(ChatModel.class);
    when(chatModel.call(any(Prompt.class)))
        .thenAnswer(invocation -> responseFor(invocation.getArgument(0)));
    CandidateMatchRanker ranker = ranker(chatModel, 2);

    CandidateMatchRanker.MeasuredCandidateRankings result =
        ranker.rankChunksWithMeasurements(position(), candidates(1), defaultWeights());

    assertThat(result.rankings()).hasSize(1);
    assertThat(result.measurements()).hasSize(1);
    assertThat(result.measurements().getFirst().usage().getPromptTokens()).isEqualTo(10);
    assertThat(result.measurements().getFirst().usage().getCompletionTokens()).isEqualTo(5);
    assertThat(result.measurements().getFirst().durationMillis()).isGreaterThanOrEqualTo(0);
  }

  private void setCriterion(ObjectNode breakdown, String criterion, int rawScore) {
    ObjectNode score = (ObjectNode) breakdown.path(criterion);
    score.put("weight", 999);
    score.put("rawScore", rawScore);
    score.put("weightedScore", 999.0);
    score.put("citation", "Evidence: " + criterion);
  }

  private ChatResponse responseFor(Prompt prompt) throws Exception {
    String contents = prompt.getContents();
    String marker = "Ranking input:\n";
    JsonNode context =
        objectMapper.readTree(contents.substring(contents.indexOf(marker) + marker.length()));
    ArrayNode candidates = (ArrayNode) context.path("candidates");
    JsonNode weights = context.path("position").path("criterionWeights");
    ObjectNode response = objectMapper.createObjectNode();
    ArrayNode items = response.putArray("items");
    for (int index = 0; index < candidates.size(); index++) {
      ObjectNode item = items.addObject();
      item.put("candidateId", candidates.get(index).path("candidateId").asText());
      item.put("weightedTotalScore", 0.0);
      ObjectNode breakdown = item.putObject("rubricBreakdown");
      for (String criterion :
          List.of(
              "requiredSkills", "yearsOfExperience", "professionalExperience", "certifications")) {
        ObjectNode criterionScore = breakdown.putObject(criterion);
        criterionScore.set("weight", weights.path(criterion).deepCopy());
        criterionScore.put("rawScore", 0);
        criterionScore.put("weightedScore", 0.0);
        criterionScore.put("citation", "No evidence provided.");
      }
      item.put("explanation", "Evidence: relevant experience. Gaps: none established.");
    }
    return new ChatResponse(
        List.of(new Generation(new AssistantMessage(objectMapper.writeValueAsString(response)))),
        ChatResponseMetadata.builder().usage(new DefaultUsage(10, 5, 15)).build());
  }

  private CandidateMatchRanker ranker(ChatModel chatModel, int chunkSize) {
    when(chatModel.getOptions()).thenReturn(OpenAiChatOptions.builder().build());
    return new CandidateMatchRanker(
        ChatClient.builder(chatModel),
        promptBuilder,
        new CandidateMatchingProperties("10", "50", String.valueOf(chunkSize)),
        new RubricScoreCalculator());
  }

  private RubricWeights defaultWeights() {
    return new RubricWeights(
        new java.math.BigDecimal("40"),
        new java.math.BigDecimal("15"),
        new java.math.BigDecimal("30"),
        new java.math.BigDecimal("15"));
  }

  private JobOffer position() {
    return new JobOffer(
        "position-1",
        "JD-00000001",
        "Example Co.",
        "Software Engineer",
        "Build backend services",
        "Cloud platform engineer",
        5,
        "Remote",
        "Remote");
  }

  private List<Candidate> candidates(int count) {
    return java.util.stream.IntStream.rangeClosed(1, count)
        .mapToObj(index -> candidate("candidate-" + index))
        .toList();
  }

  private Candidate candidate(String id) {
    return new Candidate(
        id,
        id + "@example.com",
        "Candidate " + id,
        "Brazil",
        "São Paulo",
        "Engineer",
        "Java",
        "Remote",
        "5 years and 0 months",
        List.of());
  }
}

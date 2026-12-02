package net.wowdev.ai.resume.matcher.matching;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import net.wowdev.ai.resume.matcher.controller.CandidateMatchController;
import net.wowdev.ai.resume.matcher.controller.CandidateMatchExceptionHandler;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.JobOffer;
import net.wowdev.ai.resume.matcher.repository.CandidateRepository;
import net.wowdev.ai.resume.matcher.repository.JobOfferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class CandidateMatchWorkflowTest {

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final JobOfferRepository jobOfferRepository = mock(JobOfferRepository.class);
  private final CandidateRepository candidateRepository = mock(CandidateRepository.class);
  private final CandidateSemanticRetriever semanticRetriever =
      mock(CandidateSemanticRetriever.class);
  private final ChatModel chatModel = mock(ChatModel.class);
  private final CandidateMatchingProperties properties =
      new CandidateMatchingProperties("10", "20", "2", "60");
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    when(chatModel.getOptions()).thenReturn(OpenAiChatOptions.builder().build());
    CandidateMatchPromptBuilder promptBuilder =
        new CandidateMatchPromptBuilder(
            objectMapper, new ClassPathResource("prompts/rank-candidates.st"));
    CandidateMatchRanker ranker =
        new CandidateMatchRanker(ChatClient.builder(chatModel), promptBuilder, properties);
    CandidateMatchService service =
        new CandidateMatchService(
            jobOfferRepository,
            semanticRetriever,
            new CandidatePoolResolver(candidateRepository, properties),
            ranker,
            new CandidateMatchAggregator(properties),
            new RubricWeightsResolver());
    mockMvc =
        MockMvcBuilders.standaloneSetup(new CandidateMatchController(service))
            .setControllerAdvice(new CandidateMatchExceptionHandler())
            .build();
    when(jobOfferRepository.findById("position-1")).thenReturn(java.util.Optional.of(position()));
  }

  @Test
  void appliesCustomWeightsRanksAcrossChunksFiltersBelowCutoffAndMapsResponse() throws Exception {
    List<Candidate> candidates =
        List.of(candidate("candidate-a"), candidate("candidate-b"), candidate("candidate-c"));
    when(semanticRetriever.retrieveCandidateEmails(any()))
        .thenReturn(
            Set.of(
                "candidate-a@example.com", "candidate-b@example.com", "candidate-c@example.com"));
    candidates.forEach(
        candidate ->
            when(candidateRepository.findByEmail(candidate.email()))
                .thenReturn(java.util.Optional.of(candidate)));
    when(chatModel.call(any(Prompt.class)))
        .thenAnswer(
            invocation -> {
              Prompt prompt = invocation.getArgument(0);
              return new ChatResponse(
                  List.of(
                      new Generation(new AssistantMessage(rankResponse(prompt.getContents())))));
            });

    mockMvc
        .perform(
            post("/api/job-offers/position-1/matches")
                .contentType("application/json")
                .content(
                    "{\"criterionWeights\":{\"requiredSkills\":35,\"yearsOfExperience\":20,"
                        + "\"professionalExperience\":25,\"certifications\":20}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].candidate.id").value("candidate-b"))
        .andExpect(jsonPath("$.items[0].rank").value(1))
        .andExpect(jsonPath("$.items[0].weightedTotalScore").value(67.0))
        .andExpect(jsonPath("$.items[0].matchPercentage").value(60))
        .andExpect(jsonPath("$.items[0].rubricBreakdown.requiredSkills.weight").value(35))
        .andExpect(jsonPath("$.items[1].candidate.id").value("candidate-c"))
        .andExpect(jsonPath("$.items[1].rank").value(2));
  }

  @Test
  void returnsEmptySuccessWithoutCallingModelWhenCandidatePoolIsEmpty() throws Exception {
    when(semanticRetriever.retrieveCandidateEmails(any())).thenReturn(Set.of());

    mockMvc
        .perform(post("/api/job-offers/position-1/matches"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());

    verify(chatModel, never()).call(any(Prompt.class));
  }

  @Test
  void rejectsInvalidModelResponseWithoutReturningPartialMatches() throws Exception {
    Candidate candidate = candidate("candidate-a");
    when(semanticRetriever.retrieveCandidateEmails(any())).thenReturn(Set.of(candidate.email()));
    when(candidateRepository.findByEmail(candidate.email()))
        .thenReturn(java.util.Optional.of(candidate));
    when(chatModel.call(any(Prompt.class)))
        .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("not-json")))));

    mockMvc
        .perform(post("/api/job-offers/position-1/matches"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("CANDIDATE_MATCHING_UNAVAILABLE"))
        .andExpect(jsonPath("$.items").doesNotExist());
  }

  private String rankResponse(String prompt) throws Exception {
    String marker = "Ranking input:\n";
    JsonNode input =
        objectMapper.readTree(prompt.substring(prompt.indexOf(marker) + marker.length()));
    JsonNode weights = input.path("position").path("criterionWeights");
    ArrayNode items = objectMapper.createArrayNode();
    for (JsonNode candidate : input.path("candidates")) {
      String id = candidate.path("candidateId").asText();
      int[] rawScores = scores(id);
      String[] criteria = {
        "requiredSkills", "yearsOfExperience", "professionalExperience", "certifications"
      };
      ObjectNode breakdown = objectMapper.createObjectNode();
      BigDecimal total = BigDecimal.ZERO;
      for (int index = 0; index < criteria.length; index++) {
        String criterion = criteria[index];
        BigDecimal weight = weights.path(criterion).decimalValue();
        BigDecimal weighted =
            BigDecimal.valueOf(rawScores[index])
                .multiply(weight)
                .divide(BigDecimal.valueOf(5))
                .setScale(1, java.math.RoundingMode.HALF_UP);
        total = total.add(weighted);
        breakdown.set(
            criterion,
            objectMapper
                .createObjectNode()
                .put("weight", weight)
                .put("rawScore", rawScores[index])
                .put("weightedScore", weighted)
                .put("citation", "resume evidence"));
      }
      int percentage = id.equals("candidate-a") ? 59 : id.equals("candidate-b") ? 60 : 95;
      ObjectNode item =
          objectMapper
              .createObjectNode()
              .put("candidateId", id)
              .put("weightedTotalScore", total.setScale(1, java.math.RoundingMode.HALF_UP))
              .put("matchPercentage", percentage);
      item.set("rubricBreakdown", breakdown);
      item.put("explanation", "Resume evidence supports the scored criteria.");
      items.add(item);
    }
    return objectMapper.writeValueAsString(objectMapper.createObjectNode().set("items", items));
  }

  private int[] scores(String id) {
    return switch (id) {
      case "candidate-a" -> new int[] {5, 5, 5, 5};
      case "candidate-b" -> new int[] {4, 4, 3, 2};
      default -> new int[] {2, 2, 4, 2};
    };
  }

  private Candidate candidate(String id) {
    return new Candidate(
        id,
        id + "@example.com",
        id,
        "Brazil",
        "São Paulo",
        "Engineer",
        "Java",
        "Full-time",
        "5 years",
        List.of(),
        List.of("AWS Certified Developer"));
  }

  private JobOffer position() {
    return new JobOffer(
        "position-1",
        "job-1",
        "Example Inc",
        "Engineer",
        "Build software",
        "Java",
        5,
        "São Paulo",
        "Full-time");
  }
}

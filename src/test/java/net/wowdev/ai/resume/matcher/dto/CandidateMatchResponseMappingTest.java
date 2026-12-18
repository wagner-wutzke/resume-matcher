package net.wowdev.ai.resume.matcher.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import net.wowdev.ai.resume.matcher.matching.CandidateRubricScore;
import net.wowdev.ai.resume.matcher.matching.RequestCost;
import net.wowdev.ai.resume.matcher.matching.RequestInformationResponse;
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;
import net.wowdev.ai.resume.matcher.matching.RubricCriterionScore;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;
import org.junit.jupiter.api.Test;

class CandidateMatchResponseMappingTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void shouldMapCandidateToMatchSummaryWithoutSensitiveFields() throws Exception {
    Candidate candidate = candidate();
    CandidateMatchResponse response =
        new CandidateMatchResponse(
            "position-1",
            List.of(
                CandidateMatchItemResponse.from(
                    1, rubricScore(), candidate, "Evidence: Java experience.")));

    JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(response));
    JsonNode item = json.path("items").get(0);

    assertThat(json.path("positionId").asText()).isEqualTo("position-1");
    assertThat(item.path("rank").asInt()).isEqualTo(1);
    assertThat(item.has("matchPercentage")).isFalse();
    assertThat(item.path("weightedTotalScore").decimalValue()).isEqualByComparingTo("85.0");
    assertThat(item.path("matchBand").asText()).isEqualTo("good match");
    assertThat(item.path("rubricBreakdown").size()).isEqualTo(4);
    assertThat(item.path("rubricBreakdown").path("requiredSkills").path("weight").asInt())
        .isEqualTo(40);
    assertThat(item.path("rubricBreakdown").path("requiredSkills").path("rawScore").asInt())
        .isEqualTo(5);
    assertThat(
            item.path("rubricBreakdown")
                .path("requiredSkills")
                .path("weightedScore")
                .decimalValue())
        .isEqualByComparingTo("40.0");
    assertThat(item.path("rubricBreakdown").path("requiredSkills").path("citation").asText())
        .isEqualTo("skills: Java, Spring");
    assertThat(item.path("candidate").path("id").asText()).isEqualTo("candidate-1");
    assertThat(item.path("candidate").path("fullname").asText()).isEqualTo("Jane Doe");
    assertThat(item.path("explanation").asText()).isEqualTo("Evidence: Java experience.");
    assertThat(item.path("candidate").has("email")).isFalse();
    assertThat(item.path("candidate").has("skills")).isFalse();
    assertThat(item.has("resumeText")).isFalse();
    assertThat(item.has("vector")).isFalse();
  }

  @Test
  void shouldCopyItemsAndDefaultNullItemsToEmpty() {
    CandidateMatchItemResponse item =
        CandidateMatchItemResponse.from(
            1, rubricScore(), candidate(), "Evidence: Java experience.");
    CandidateMatchResponse response = new CandidateMatchResponse("position-1", List.of(item));
    CandidateMatchResponse emptyResponse = new CandidateMatchResponse("position-1", null);

    assertThat(response.items()).containsExactly(item);
    assertThat(emptyResponse.items()).isEmpty();
    assertThrows(UnsupportedOperationException.class, () -> response.items().add(item));
  }

  @Test
  void shouldSerializeStableGenericErrorFields() throws Exception {
    CandidateMatchErrorResponse error =
        new CandidateMatchErrorResponse(
            CandidateMatchErrorResponse.MATCHING_UNAVAILABLE_CODE,
            "Candidate matching is unavailable.");

    JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(error));

    assertThat(json.size()).isEqualTo(2);
    assertThat(json.has("code")).isTrue();
    assertThat(json.has("message")).isTrue();
    assertThat(json.path("code").asText())
        .isEqualTo(CandidateMatchErrorResponse.MATCHING_UNAVAILABLE_CODE);
    assertThat(json.path("message").asText()).isEqualTo("Candidate matching is unavailable.");
  }

  @Test
  void shouldSerializeSeparateRequestMeasurementsWithoutCrossCategoryTotals() throws Exception {
    RequestInformationResponse information =
        new RequestInformationResponse(
            new RequestCost(null, null, 12L, null, null, null),
            new RequestCost(
                java.math.BigInteger.TEN,
                java.math.BigInteger.valueOf(5),
                80L,
                new BigDecimal("0.000001"),
                new BigDecimal("0.0000025"),
                new BigDecimal("0.0000035")));
    CandidateMatchResponse response =
        new CandidateMatchResponse("position-1", List.of(), information);

    JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(response));

    assertThat(json.path("requestInformation").has("overall")).isFalse();
    assertThat(json.path("requestInformation").path("rag").has("totalTokens")).isFalse();
    assertThat(json.path("requestInformation").path("llm").has("totalTokens")).isFalse();
    assertThat(json.path("requestInformation").path("rag").path("inputTokens").isNull()).isTrue();
    assertThat(json.path("requestInformation").path("rag").path("durationMillis").asLong())
        .isEqualTo(12L);
    assertThat(json.path("requestInformation").path("llm").path("totalCostUsd").decimalValue())
        .isEqualByComparingTo("0.0000035");
  }

  private Candidate candidate() {
    return new Candidate(
        "candidate-1",
        "jane@example.com",
        "Jane Doe",
        "Brazil",
        "São Paulo",
        "Software Engineer",
        "Java, Spring",
        "Remote",
        "5 years and 0 months",
        List.of(
            new CandidateExperience(
                "Engineer", "Example Co.", "2021 – Present", "Built services", "Improved uptime")));
  }

  private CandidateRubricScore rubricScore() {
    RubricBreakdown breakdown =
        new RubricBreakdown(
            criterion("40", 5, "40.0", "skills: Java, Spring"),
            criterion("15", 4, "12.0", "yearsOfExperience: 8 years and 0 months"),
            criterion("30", 4, "24.0", "experience: built APIs"),
            criterion("15", 3, "9.0", "certifications: AWS Developer"));
    return new CandidateRubricScore(new BigDecimal("85.0"), breakdown);
  }

  private RubricCriterionScore criterion(
      String weight, int rawScore, String weightedScore, String citation) {
    return new RubricCriterionScore(
        new BigDecimal(weight), rawScore, new BigDecimal(weightedScore), citation);
  }
}

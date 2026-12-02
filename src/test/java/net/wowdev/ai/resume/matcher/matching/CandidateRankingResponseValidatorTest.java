package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.junit.jupiter.api.Test;

class CandidateRankingResponseValidatorTest {

  private final CandidateRankingResponseValidator validator =
      new CandidateRankingResponseValidator(new ObjectMapper(), new RubricScoreCalculator());

  @Test
  void shouldValidateCompleteChunkAndReturnInputOrderWithoutModelRanks() {
    String response =
        "{\"items\":[" + item("candidate-2", 3, "100") + "," + item("candidate-1", 5, "0") + "]}";

    List<CandidateChunkRanking> result =
        validator.validate(response, candidates(), defaultWeights());

    assertThat(result)
        .extracting(CandidateChunkRanking::candidateId)
        .containsExactly("candidate-1", "candidate-2");
    assertThat(result).extracting(CandidateChunkRanking::rank).containsExactly(1, 2);
    assertThat(result)
        .extracting(ranking -> ranking.rubricScore().weightedTotalScore())
        .containsExactly(new BigDecimal("40.0"), new BigDecimal("24.0"));
    assertThat(result.getFirst().rubricScore().rubricBreakdown().requiredSkills().citation())
        .isEqualTo("skills: Java");
  }

  @Test
  void shouldRejectMalformedJsonAndTextAroundTheJsonObject() {
    assertInvalid("not JSON");
    assertInvalid("Here is the ranking: {\"items\":[]}");
    assertInvalid("{\"items\":[]} trailing text");
    assertInvalid(
        "{\"items\":["
            + item("candidate-1", 5, "80")
            + ","
            + item("candidate-2", 3, "70")
            + "]} trailing text");
    assertInvalid("{\"items\":[],\"extra\":true}");
  }

  @Test
  void shouldRejectMissingDuplicateAndOutOfChunkCandidates() {
    assertInvalid("{\"items\":[" + item("candidate-1", 5, "80") + "]}");
    assertInvalid(
        "{\"items\":[" + item("candidate-1", 5, "80") + "," + item("candidate-1", 3, "70") + "]}");
    assertInvalid(
        "{\"items\":[" + item("candidate-1", 5, "80") + "," + item("candidate-3", 3, "70") + "]}");
  }

  @Test
  void shouldRejectMissingExplanationAndUnexpectedItemOrCriterionFields() {
    assertInvalid(
        "{\"items\":["
            + item("candidate-1", 5, "80").replace(",\"explanation\":\"Fit\"", "")
            + ","
            + item("candidate-2", 3, "70")
            + "]}");
    assertInvalid(
        "{\"items\":["
            + item("candidate-1", 5, "80")
                .replace("\"explanation\":", "\"rank\":1,\"explanation\":")
            + ","
            + item("candidate-2", 3, "70")
            + "]}");
    assertInvalid(
        "{\"items\":["
            + item("candidate-1", 5, "80")
                .replace("\"certifications\":", "\"extra\":{},\"certifications\":")
            + ","
            + item("candidate-2", 3, "70")
            + "]}");
  }

  @Test
  void shouldRejectMissingNonIntegerAndOutOfRangeMatchPercentages() {
    assertInvalid(
        "{\"items\":["
            + item("candidate-1", 5, "80").replace(",\"matchPercentage\":80", "")
            + ","
            + item("candidate-2", 3, "70")
            + "]}");
    assertInvalid(responseWithPercentage("85.5"));
    assertInvalid(responseWithPercentage("-1"));
    assertInvalid(responseWithPercentage("101"));
  }

  @Test
  void shouldAcceptInclusiveMatchPercentageBounds() {
    String response =
        "{\"items\":[" + item("candidate-1", 5, "100") + "," + item("candidate-2", 3, "0") + "]}";

    assertThat(validator.validate(response, candidates(), defaultWeights()))
        .extracting(CandidateChunkRanking::matchPercentage)
        .containsExactly(100, 0);
  }

  @Test
  void shouldRejectInvalidRawScoresWeightsAndCitations() {
    assertInvalid(responseWithRequiredCriterion("40", "6", "48.0", "skills: Java", "48.0"));
    assertInvalid(responseWithRequiredCriterion("40", "-1", "-8.0", "skills: Java", "-8.0"));
    assertInvalid(responseWithRequiredCriterion("39", "5", "39.0", "skills: Java", "39.0"));
    assertInvalid(responseWithRequiredCriterion("40", "0", "0.0", "skills: Java", "0.0"));
    assertInvalid(
        responseWithRequiredCriterion("40", "5", "40.0", "No evidence provided.", "40.0"));
    assertInvalid(responseWithRequiredCriterion("40", "5", "40.0", " ", "40.0"));
  }

  @Test
  void shouldRejectIncorrectCriterionWeightedScoreAndTotal() {
    assertInvalid(responseWithRequiredCriterion("40", "5", "39.9", "skills: Java", "40.0"));
    assertInvalid(responseWithRequiredCriterion("40", "5", "40.0", "skills: Java", "39.9"));
  }

  private String responseWithPercentage(String percentage) {
    return "{\"items\":["
        + item("candidate-1", 5, percentage)
        + ","
        + item("candidate-2", 3, "70")
        + "]}";
  }

  private String responseWithRequiredCriterion(
      String weight, String rawScore, String weightedScore, String citation, String total) {
    String firstItem = item("candidate-1", 5, "80");
    String invalidCriterion = criterion(weight, rawScore, weightedScore, citation);
    firstItem = firstItem.replace(criterion("40", "5", "40.0", "skills: Java"), invalidCriterion);
    firstItem = firstItem.replace("\"weightedTotalScore\":40.0", "\"weightedTotalScore\":" + total);
    return "{\"items\":[" + firstItem + "," + item("candidate-2", 3, "70") + "]}";
  }

  private String item(String candidateId, int requiredSkillsScore, String percentage) {
    BigDecimal weightedScore = BigDecimal.valueOf(requiredSkillsScore * 8L).setScale(1);
    return "{\"candidateId\":\""
        + candidateId
        + "\",\"weightedTotalScore\":"
        + weightedScore
        + ",\"matchPercentage\":"
        + percentage
        + ",\"rubricBreakdown\":{\"requiredSkills\":"
        + criterion(
            "40", String.valueOf(requiredSkillsScore), weightedScore.toString(), "skills: Java")
        + ",\"yearsOfExperience\":"
        + criterion("15", "0", "0.0", "No evidence provided.")
        + ",\"professionalExperience\":"
        + criterion("30", "0", "0.0", "No evidence provided.")
        + ",\"certifications\":"
        + criterion("15", "0", "0.0", "No evidence provided.")
        + "},\"explanation\":\"Fit\"}";
  }

  private String criterion(String weight, String score, String weightedScore, String citation) {
    return "{\"weight\":"
        + weight
        + ",\"rawScore\":"
        + score
        + ",\"weightedScore\":"
        + weightedScore
        + ",\"citation\":\""
        + citation
        + "\"}";
  }

  private void assertInvalid(String response) {
    assertThatThrownBy(() -> validator.validate(response, candidates(), defaultWeights()))
        .isInstanceOf(CandidateRankingResponseException.class)
        .hasMessage("Candidate ranking response is invalid");
  }

  private RubricWeights defaultWeights() {
    return new RubricWeights(
        new BigDecimal("40"), new BigDecimal("15"), new BigDecimal("30"), new BigDecimal("15"));
  }

  private List<Candidate> candidates() {
    return List.of(candidate("candidate-1"), candidate("candidate-2"));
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

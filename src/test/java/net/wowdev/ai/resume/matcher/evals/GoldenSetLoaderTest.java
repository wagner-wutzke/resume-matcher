package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoldenSetLoaderTest {

  private final GoldenSetLoader loader = new GoldenSetLoader(new ObjectMapper());

  @Test
  void shouldLoadValidGoldenSet() {
    List<GoldenJobCase> cases = loader.loadGoldenSet(stream(validGoldenSet()));

    assertThat(cases).hasSize(1);
    assertThat(cases.getFirst().jobId()).isEqualTo("JD-1");
    assertThat(cases.getFirst().groundTruthScoreMap()).containsEntry("candidate@example.test", 75);
  }

  @Test
  void shouldRejectEmptyOrNonArrayGoldenSet() {
    assertInvalid("[]", "non-empty array");
    assertInvalid("{}", "non-empty array");
  }

  @Test
  void shouldRejectMalformedGoldenSet() {
    assertThatThrownBy(() -> loader.loadGoldenSet(stream("{")))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Unable to parse golden dataset");
  }

  @Test
  void shouldRejectMissingRequiredFieldsAndWrongTypes() {
    assertInvalid("[{}]", "jobId");
    assertInvalid("[{\"jobId\":\"JD-1\"}]", "jobDescription");
    assertInvalid("[{\"jobId\":\"JD-1\",\"jobDescription\":\"x\"}]", "expectedCandidates");
    assertInvalid(
        "[{\"jobId\":\"JD-1\",\"jobDescription\":\"x\",\"expectedCandidates\":[{}]}]", "email");
  }

  @Test
  void shouldRejectDuplicateJobIds() {
    String json =
        "[" + job("JD-1", "a@example.test", 10) + "," + job("JD-1", "b@example.test", 20) + "]";

    assertInvalid(json, "jobId must be unique");
  }

  @Test
  void shouldRejectDuplicateCandidateEmailsIgnoringCaseAndWhitespace() {
    String json =
        "["
            + jobWithCandidates(
                "JD-1",
                "{\"email\":\"a@example.test\",\"relevanceScore\":10},"
                    + "{\"email\":\" A@example.test \",\"relevanceScore\":20}")
            + "]";

    assertInvalid(json, "duplicates a candidate");
  }

  @Test
  void shouldRejectNonIntegerAndOutOfRangeScores() {
    assertInvalid(jobJson("\"75\""), "must be an integer");
    assertInvalid(jobJson("75.5"), "must be an integer");
    assertInvalid(jobJson("-1"), "between 0 and 100");
    assertInvalid(jobJson("101"), "between 0 and 100");
  }

  @Test
  void shouldRejectMissingOrBlankDescriptionAndCandidateListType() {
    assertInvalid(
        "[{\"jobId\":\"JD-1\",\"jobDescription\":\" \",\"expectedCandidates\":[]}]",
        "jobDescription");
    assertInvalid(
        "[{\"jobId\":\"JD-1\",\"jobDescription\":\"x\",\"expectedCandidates\":{}}]",
        "expectedCandidates");
  }

  private void assertInvalid(String json, String message) {
    assertThatThrownBy(() -> loader.loadGoldenSet(stream(json)))
        .isInstanceOf(EvaluationDataValidationException.class)
        .hasMessageContaining(message);
  }

  private static String validGoldenSet() {
    return "[" + job("JD-1", "candidate@example.test", 75) + "]";
  }

  private static String job(String jobId, String email, int score) {
    return jobWithCandidates(
        jobId, "{\"email\":\"" + email + "\",\"relevanceScore\":" + score + "}");
  }

  private static String jobWithCandidates(String jobId, String candidates) {
    return "{\"jobId\":\""
        + jobId
        + "\",\"jobDescription\":\"Position\",\"expectedCandidates\":["
        + candidates
        + "]}";
  }

  private static String jobJson(String score) {
    return "[{\"jobId\":\"JD-1\",\"jobDescription\":\"Position\","
        + "\"expectedCandidates\":[{\"email\":\"a@example.test\","
        + "\"relevanceScore\":"
        + score
        + "}]}]";
  }

  private static ByteArrayInputStream stream(String value) {
    return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
  }
}

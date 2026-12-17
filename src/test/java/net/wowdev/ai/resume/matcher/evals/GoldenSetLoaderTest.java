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
    assertThat(cases.getFirst().groundTruthBandMap())
        .containsEntry("candidate@example.test", "good match");
  }

  @Test
  void shouldLoadEverySupportedRecruiterBand() {
    String json =
        "[{\"jobId\":\"JD-1\",\"jobDescription\":\"Position\","
            + "\"expectedCandidates\":["
            + candidateJson("a@example.test", "no match")
            + ","
            + candidateJson("b@example.test", "low match")
            + ","
            + candidateJson("c@example.test", "good match")
            + ","
            + candidateJson("d@example.test", "strong match")
            + "]}]";

    assertThat(loader.loadGoldenSet(stream(json)).getFirst().groundTruthBandMap())
        .containsEntry("a@example.test", "no match")
        .containsEntry("b@example.test", "low match")
        .containsEntry("c@example.test", "good match")
        .containsEntry("d@example.test", "strong match");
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
        "["
            + job("JD-1", "a@example.test", "no match")
            + ","
            + job("JD-1", "b@example.test", "low match")
            + "]";

    assertInvalid(json, "jobId must be unique");
  }

  @Test
  void shouldRejectDuplicateCandidateEmailsIgnoringCaseAndWhitespace() {
    String json =
        "["
            + jobWithCandidates(
                "JD-1",
                "{\"email\":\"a@example.test\",\"relevanceBand\":\"no match\"},"
                    + "{\"email\":\" A@example.test \",\"relevanceBand\":\"low match\"}")
            + "]";

    assertInvalid(json, "duplicates a candidate");
  }

  @Test
  void shouldRejectMissingWrongTypeAndUnsupportedBands() {
    assertInvalid(
        "[{\"jobId\":\"JD-1\",\"jobDescription\":\"Position\","
            + "\"expectedCandidates\":[{\"email\":\"a@example.test\","
            + "\"relevanceScore\":75}]}]",
        "relevanceBand");
    assertInvalid(jobJson("null"), "must be a supported match band");
    assertInvalid(jobJson("75"), "must be a supported match band");
    assertInvalid(jobJson("\"excellent match\""), "must be a supported match band");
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
    return "[" + job("JD-1", "candidate@example.test", "good match") + "]";
  }

  private static String job(String jobId, String email, String band) {
    return jobWithCandidates(
        jobId, "{\"email\":\"" + email + "\",\"relevanceBand\":\"" + band + "\"}");
  }

  private static String jobWithCandidates(String jobId, String candidates) {
    return "{\"jobId\":\""
        + jobId
        + "\",\"jobDescription\":\"Position\",\"expectedCandidates\":["
        + candidates
        + "]}";
  }

  private static String jobJson(String band) {
    return "[{\"jobId\":\"JD-1\",\"jobDescription\":\"Position\","
        + "\"expectedCandidates\":[{\"email\":\"a@example.test\","
        + "\"relevanceBand\":"
        + band
        + "}]}]";
  }

  private static String candidateJson(String email, String band) {
    return "{\"email\":\"" + email + "\",\"relevanceBand\":\"" + band + "\"}";
  }

  private static ByteArrayInputStream stream(String value) {
    return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
  }
}

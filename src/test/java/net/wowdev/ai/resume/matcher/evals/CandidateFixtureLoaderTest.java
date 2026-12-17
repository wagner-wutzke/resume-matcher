package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.junit.jupiter.api.Test;

class CandidateFixtureLoaderTest {

  private final CandidateFixtureLoader loader = new CandidateFixtureLoader(new ObjectMapper());

  @Test
  void shouldLoadFixtureWithAllRequiredFields() {
    Map<String, Candidate> candidates = loader.load(stream(validFixture()));

    assertThat(candidates).containsKey("candidate@example.test");
    Candidate candidate = candidates.get("candidate@example.test");
    assertThat(candidate.id()).isEqualTo("eval-candidate-1");
    assertThat(candidate.skills()).isEqualTo("Java, Spring");
    assertThat(candidate.experiences()).hasSize(1);
    assertThat(candidate.certifications()).containsExactly("Example certification");
  }

  @Test
  void shouldLoadDefaultEvaluationFixtureAndCoverGoldenSet() throws IOException {
    ObjectMapper objectMapper = new ObjectMapper();
    Map<String, Candidate> candidates;
    List<GoldenJobCase> goldenSet;
    try (InputStream fixtureStream =
            getClass().getResourceAsStream("/evals/candidate-fixtures.json");
        InputStream goldenStream =
            getClass().getResourceAsStream("/evals/recruiter-golden-set.json")) {
      assertThat(fixtureStream).isNotNull();
      assertThat(goldenStream).isNotNull();
      candidates = loader.load(fixtureStream);
      goldenSet = new GoldenSetLoader(objectMapper).loadGoldenSet(goldenStream);
    }

    loader.validateCoverage(goldenSet, candidates);

    assertThat(candidates).hasSize(33);
  }

  @Test
  void shouldRejectEmptyOrMalformedFixtureCorpus() {
    assertInvalid("{}", "non-empty candidates array");
    assertInvalid("{", "Unable to parse candidate fixture corpus");
  }

  @Test
  void shouldRejectMissingIdentityAndProfileFields() {
    assertInvalid("{\"candidates\":[{}]}", "candidateId");
    assertInvalid("{\"candidates\":[{\"candidateId\":\"id\"}]}", "email");
    String missingSkills = validFixture().replace("\"skills\":\"Java, Spring\",", "");
    assertInvalid(missingSkills, "skills");
  }

  @Test
  void shouldRejectNonArrayFieldsAndNonStringEntries() {
    assertInvalid(
        validFixture()
            .replace(
                "\"certifications\":[\"Example certification\"]", "\"certifications\":\"bad\""),
        "certifications must be an array");
    assertInvalid(
        validFixture()
            .replace("\"certifications\":[\"Example certification\"]", "\"certifications\":[1]"),
        "entries must be strings");
    assertInvalid(
        validFixture()
            .replace(
                "\"experiences\":[{\"title\":\"Senior Engineer\",\"company\":\"Example Co\","
                    + "\"period\":\"2021-2025\",\"responsibilities\":\"Built services\","
                    + "\"achievements\":\"Improved reliability\"}]",
                "\"experiences\":{}"),
        "experiences must be an array");
  }

  @Test
  void shouldRejectInvalidExperienceFields() {
    assertInvalid(validFixture().replace("\"title\":\"Senior Engineer\",", ""), "title");
    assertInvalid(
        validFixture().replace("\"company\":\"Example Co\"", "\"company\":42"),
        "company must be a string");
  }

  @Test
  void shouldRejectProfilesWithoutEvidence() {
    String noEvidence =
        validFixture()
            .replace("\"skills\":\"Java, Spring\"", "\"skills\":\"\"")
            .replace("\"certifications\":[\"Example certification\"]", "\"certifications\":[]")
            .replace("\"title\":\"Senior Engineer\"", "\"title\":\"\"")
            .replace("\"responsibilities\":\"Built services\"", "\"responsibilities\":\"\"")
            .replace("\"achievements\":\"Improved reliability\"", "\"achievements\":\"\"");

    assertInvalid(noEvidence, "must contain candidate evidence");
  }

  @Test
  void shouldRejectDuplicateFixtureIdsAndEmails() {
    String fixture = validFixture();
    String candidate =
        fixture.substring(fixture.indexOf('{', fixture.indexOf('[')), fixture.lastIndexOf(']'));
    String duplicateEmail = fixture.substring(0, fixture.length() - 2) + "," + candidate + "]}";
    assertInvalid(duplicateEmail, "duplicates a fixture");

    String duplicateId =
        fixture.substring(0, fixture.length() - 2)
            + ","
            + candidate.replace("candidate@example.test", "other@example.test")
            + "]}";
    assertInvalid(duplicateId, "duplicates a fixture ID");
  }

  @Test
  void shouldValidateEveryGoldenCandidateHasFixture() {
    Candidate candidate = loader.load(stream(validFixture())).get("candidate@example.test");
    GoldenJobCase validCase =
        new GoldenJobCase(
            "JD-1",
            "Position",
            List.of(new ExpectedCandidate("candidate@example.test", "good match")));
    loader.validateCoverage(List.of(validCase), Map.of("candidate@example.test", candidate));

    GoldenJobCase missingCase =
        new GoldenJobCase(
            "JD-2",
            "Position",
            List.of(new ExpectedCandidate("missing@example.test", "good match")));
    assertThatThrownBy(() -> loader.validateCoverage(List.of(missingCase), Map.of()))
        .isInstanceOf(EvaluationDataValidationException.class)
        .hasMessageContaining("unresolved candidate fixture");
  }

  private void assertInvalid(String json, String message) {
    assertThatThrownBy(() -> loader.load(stream(json)))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining(message);
  }

  private static String validFixture() {
    return "{\"candidates\":[{\"candidateId\":\"eval-candidate-1\","
        + "\"email\":\"candidate@example.test\",\"fullname\":\"Example Candidate\","
        + "\"country\":\"Example Country\",\"city\":\"Example City\","
        + "\"position\":\"Backend Engineer\",\"skills\":\"Java, Spring\","
        + "\"allocation\":\"Full-time\",\"yearsOfExperience\":\"8 years\","
        + "\"certifications\":[\"Example certification\"],\"experiences\":[{"
        + "\"title\":\"Senior Engineer\",\"company\":\"Example Co\","
        + "\"period\":\"2021-2025\",\"responsibilities\":\"Built services\","
        + "\"achievements\":\"Improved reliability\"}]}]}";
  }

  private static ByteArrayInputStream stream(String value) {
    return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
  }
}

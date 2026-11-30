package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvaluationBenchmarkLoaderTest {

  private EvaluationBenchmarkLoader loader;

  @BeforeEach
  void setUp() {
    loader = new EvaluationBenchmarkLoader(new ObjectMapper());
  }

  @Test
  void load_returnsValidatedSyntheticBenchmark() {
    EvaluationBenchmark benchmark = loader.load("classpath:evaluation/candidate-matching-v1.json");

    assertEquals("1.1", benchmark.version());
    assertEquals(1, benchmark.cases().size());
    assertEquals(10, benchmark.cases().getFirst().candidates().size());
    assertEquals("candidate-a", benchmark.cases().getFirst().rankingPool().getFirst());
  }

  @Test
  void load_mapsCandidateAndPositionToMatchingDomainModels() {
    EvaluationCase evaluationCase =
        loader.load("classpath:evaluation/candidate-matching-v1.json").cases().getFirst();

    assertEquals(
        "evaluation-backend-senior-001",
        evaluationCase.position().toJobOffer(evaluationCase.caseId()).id());
    assertEquals(
        "candidate-a@evaluation.invalid",
        evaluationCase.candidates().getFirst().toCandidate().email());
  }

  @Test
  void load_rejectsMissingResourceWithSafeError() {
    EvaluationBenchmarkException exception =
        assertThrows(
            EvaluationBenchmarkException.class,
            () -> loader.load("classpath:missing-private-benchmark.json"));

    assertEquals("Evaluation benchmark could not be loaded", exception.getMessage());
  }

  @Test
  void validate_rejectsUnsupportedVersion() {
    EvaluationBenchmark benchmark = benchmark("2.0", List.of(validCase()));

    assertInvalid(benchmark, "Unsupported evaluation benchmark version");
  }

  @Test
  void validate_rejectsMissingVersion() {
    assertInvalid(
        benchmark(null, List.of(validCase())), "Unsupported evaluation benchmark version");
  }

  @Test
  void validate_rejectsInvalidScaleAndThreshold() {
    EvaluationBenchmark benchmark =
        new EvaluationBenchmark("1.0", new RelevanceScale(0, 3, 0), List.of(validCase()));

    assertInvalid(benchmark, "Evaluation benchmark relevance scale is invalid");
  }

  @Test
  void validate_rejectsEmptyCases() {
    assertInvalid(benchmark("1.0", List.of()), "Evaluation benchmark must contain cases");
  }

  @Test
  void validate_rejectsDuplicateCaseIds() {
    EvaluationCase valid = validCase();

    assertInvalid(
        benchmark("1.0", List.of(valid, valid)),
        "Evaluation benchmark contains an invalid or duplicate case ID");
  }

  @Test
  void validate_rejectsUnsupportedSplit() {
    EvaluationCase valid = validCase();
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            "validation",
            valid.position(),
            valid.candidates(),
            valid.rankingPool(),
            valid.relevance());

    assertInvalid(
        benchmark("1.0", List.of(invalid)), "Evaluation benchmark contains an invalid split");
  }

  @Test
  void validate_rejectsMissingSplit() {
    EvaluationCase valid = validCase();
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            null,
            valid.position(),
            valid.candidates(),
            valid.rankingPool(),
            valid.relevance());

    assertInvalid(
        benchmark("1.0", List.of(invalid)), "Evaluation benchmark contains an invalid split");
  }

  @Test
  void validate_rejectsMissingRequiredInputs() {
    EvaluationCase invalid =
        new EvaluationCase("case-a", "evaluation", null, List.of(), List.of(), Map.of());

    assertInvalid(
        benchmark("1.0", List.of(invalid)), "Evaluation benchmark case is missing required inputs");
  }

  @Test
  void validate_rejectsDuplicateCandidateIds() {
    EvaluationCase valid = validCase();
    CandidateFixture candidate = valid.candidates().getFirst();
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            valid.split(),
            valid.position(),
            List.of(candidate, candidate),
            valid.rankingPool(),
            Map.of("candidate-a", 3));

    assertInvalid(
        benchmark("1.0", List.of(invalid)),
        "Evaluation benchmark case contains an invalid or duplicate candidate ID");
  }

  @Test
  void validate_rejectsUnknownRankingPoolReference() {
    EvaluationCase valid = validCase();
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            valid.split(),
            valid.position(),
            valid.candidates(),
            List.of("candidate-unknown"),
            valid.relevance());

    assertInvalid(
        benchmark("1.0", List.of(invalid)),
        "Evaluation ranking pool references an unknown candidate ID");
  }

  @Test
  void validate_rejectsDuplicateRankingPoolReference() {
    EvaluationCase valid = validCase();
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            valid.split(),
            valid.position(),
            valid.candidates(),
            List.of("candidate-a", "candidate-a"),
            valid.relevance());

    assertInvalid(
        benchmark("1.0", List.of(invalid)),
        "Evaluation ranking pool contains a duplicate candidate ID");
  }

  @Test
  void validate_rejectsMissingOrUnknownRelevanceLabels() {
    EvaluationCase valid = validCase();
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            valid.split(),
            valid.position(),
            valid.candidates(),
            valid.rankingPool(),
            Map.of("candidate-unknown", 2));

    assertInvalid(
        benchmark("1.0", List.of(invalid)),
        "Evaluation benchmark relevance labels do not match candidate corpus");
  }

  @Test
  void validate_rejectsOutOfRangeRelevanceGrade() {
    EvaluationCase valid = validCase();
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            valid.split(),
            valid.position(),
            valid.candidates(),
            valid.rankingPool(),
            Map.of("candidate-a", 4));

    assertInvalid(
        benchmark("1.0", List.of(invalid)),
        "Evaluation benchmark contains an invalid relevance grade");
  }

  @Test
  void validate_rejectsWhitespacePaddedIdentifiers() {
    EvaluationCase valid = validCase();
    CandidateFixture candidate = candidate(" candidate-a ");
    EvaluationCase invalid =
        new EvaluationCase(
            valid.caseId(),
            valid.split(),
            valid.position(),
            List.of(candidate),
            List.of(" candidate-a "),
            Map.of(" candidate-a ", 3));

    assertInvalid(
        benchmark("1.0", List.of(invalid)),
        "Evaluation benchmark case contains an invalid or duplicate candidate ID");
  }

  @Test
  void validate_rejectsNullBenchmark() {
    EvaluationBenchmarkException exception =
        assertThrows(EvaluationBenchmarkException.class, () -> loader.validate(null));

    assertTrue(exception.getMessage().contains("version"));
  }

  private void assertInvalid(EvaluationBenchmark benchmark, String expectedMessage) {
    EvaluationBenchmarkException exception =
        assertThrows(EvaluationBenchmarkException.class, () -> loader.validate(benchmark));

    assertEquals(expectedMessage, exception.getMessage());
  }

  private EvaluationBenchmark benchmark(String version, List<EvaluationCase> cases) {
    return new EvaluationBenchmark(version, new RelevanceScale(0, 3, 1), cases);
  }

  private EvaluationCase validCase() {
    return new EvaluationCase(
        "case-a",
        "evaluation",
        new PositionFixture(
            "Engineer", "Example", "Build services", "Java", 3, "Remote", "Full-time"),
        List.of(candidate("candidate-a")),
        List.of("candidate-a"),
        Map.of("candidate-a", 3));
  }

  private CandidateFixture candidate(String id) {
    return new CandidateFixture(
        id,
        "Synthetic",
        "Exampleland",
        "City",
        "Engineer",
        "Java",
        "Full-time",
        "5 years",
        List.of());
  }
}

package net.wowdev.ai.resume.matcher.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class EvaluationBenchmarkLoader {

  private static final Set<String> SUPPORTED_VERSIONS = Set.of("1.0", "1.1");

  private final ObjectMapper objectMapper;

  public EvaluationBenchmarkLoader(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public EvaluationBenchmark load(String location) {
    try (InputStream input = open(location)) {
      EvaluationBenchmark benchmark = objectMapper.readValue(input, EvaluationBenchmark.class);
      validate(benchmark);
      return benchmark;
    } catch (EvaluationBenchmarkException exception) {
      throw exception;
    } catch (IOException | IllegalArgumentException exception) {
      throw new EvaluationBenchmarkException("Evaluation benchmark could not be loaded");
    }
  }

  public void validate(EvaluationBenchmark benchmark) {
    if (benchmark == null
        || benchmark.version() == null
        || !SUPPORTED_VERSIONS.contains(benchmark.version())) {
      throw invalid("Unsupported evaluation benchmark version");
    }
    validateScale(benchmark.relevanceScale());
    if (benchmark.cases().isEmpty()) {
      throw invalid("Evaluation benchmark must contain cases");
    }

    Set<String> caseIds = new HashSet<>();
    for (EvaluationCase evaluationCase : benchmark.cases()) {
      validateCase(evaluationCase, benchmark.relevanceScale(), caseIds);
    }
  }

  private InputStream open(String location) throws IOException {
    if (location == null || location.isBlank()) {
      throw invalid("Evaluation benchmark location is required");
    }
    if (location.startsWith("classpath:")) {
      String resource = location.substring("classpath:".length());
      if (resource.isBlank()) {
        throw invalid("Evaluation benchmark resource is required");
      }
      return new ClassPathResource(resource).getInputStream();
    }
    return Files.newInputStream(Path.of(location));
  }

  private void validateScale(RelevanceScale scale) {
    if (scale == null
        || scale.minimum() < 0
        || scale.maximum() <= scale.minimum()
        || scale.relevantThreshold() <= scale.minimum()
        || scale.relevantThreshold() > scale.maximum()) {
      throw invalid("Evaluation benchmark relevance scale is invalid");
    }
  }

  private void validateCase(
      EvaluationCase evaluationCase, RelevanceScale scale, Set<String> caseIds) {
    if (evaluationCase == null
        || !validId(evaluationCase.caseId())
        || !caseIds.add(evaluationCase.caseId())) {
      throw invalid("Evaluation benchmark contains an invalid or duplicate case ID");
    }
    if (!"development".equals(evaluationCase.split())
        && !"evaluation".equals(evaluationCase.split())) {
      throw invalid("Evaluation benchmark contains an invalid split");
    }
    if (evaluationCase.position() == null
        || evaluationCase.candidates().isEmpty()
        || evaluationCase.rankingPool().isEmpty()) {
      throw invalid("Evaluation benchmark case is missing required inputs");
    }

    Set<String> candidateIds = new HashSet<>();
    for (CandidateFixture candidate : evaluationCase.candidates()) {
      if (candidate == null
          || !validId(candidate.candidateId())
          || !candidateIds.add(candidate.candidateId())) {
        throw invalid("Evaluation benchmark case contains an invalid or duplicate candidate ID");
      }
    }
    Set<String> rankingIds = new HashSet<>();
    for (String candidateId : evaluationCase.rankingPool()) {
      if (!candidateIds.contains(candidateId)) {
        throw invalid("Evaluation ranking pool references an unknown candidate ID");
      }
      if (!rankingIds.add(candidateId)) {
        throw invalid("Evaluation ranking pool contains a duplicate candidate ID");
      }
    }
    if (!evaluationCase.relevance().keySet().equals(candidateIds)) {
      throw invalid("Evaluation benchmark relevance labels do not match candidate corpus");
    }
    for (Integer grade : evaluationCase.relevance().values()) {
      if (grade == null || grade < scale.minimum() || grade > scale.maximum()) {
        throw invalid("Evaluation benchmark contains an invalid relevance grade");
      }
    }
  }

  private boolean validId(String value) {
    return value != null && !value.isBlank() && value.equals(value.trim());
  }

  private EvaluationBenchmarkException invalid(String message) {
    return new EvaluationBenchmarkException(message);
  }
}

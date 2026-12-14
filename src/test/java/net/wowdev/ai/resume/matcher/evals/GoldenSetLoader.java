package net.wowdev.ai.resume.matcher.evals;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public final class GoldenSetLoader {

  private static final String DEFAULT_PATH = "evals/recruiter-golden-set.json";

  private final ObjectMapper objectMapper;

  public GoldenSetLoader(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public List<GoldenJobCase> loadGoldenSet() {
    return loadGoldenSet(DEFAULT_PATH);
  }

  public List<GoldenJobCase> loadGoldenSet(String classpathLocation) {
    try (InputStream inputStream = new ClassPathResource(classpathLocation).getInputStream()) {
      return loadGoldenSet(inputStream);
    } catch (IOException exception) {
      throw new UncheckedIOException("Unable to read golden dataset resource", exception);
    }
  }

  public List<GoldenJobCase> loadGoldenSet(InputStream inputStream) {
    JsonNode root = readTree(inputStream, "golden dataset");
    if (!root.isArray() || root.isEmpty()) {
      throw invalid("dataset must be a non-empty array");
    }

    Set<String> jobIds = new HashSet<>();
    for (int caseIndex = 0; caseIndex < root.size(); caseIndex++) {
      JsonNode job = root.get(caseIndex);
      String prefix = "cases[" + caseIndex + "]";
      requireObject(job, prefix);
      String jobId = requiredText(job, "jobId", prefix);
      requiredText(job, "jobDescription", prefix);
      if (!jobIds.add(jobId)) {
        throw invalid(prefix + ".jobId must be unique");
      }
      validateExpectedCandidates(job, prefix);
    }

    try {
      return objectMapper.readValue(root.traverse(objectMapper), new TypeReference<>() {});
    } catch (IOException exception) {
      throw new UncheckedIOException("Unable to map validated golden dataset", exception);
    }
  }

  private void validateExpectedCandidates(JsonNode job, String prefix) {
    JsonNode candidates = job.get("expectedCandidates");
    if (candidates == null || !candidates.isArray()) {
      throw invalid(prefix + ".expectedCandidates must be an array");
    }

    Set<String> candidateEmails = new HashSet<>();
    for (int index = 0; index < candidates.size(); index++) {
      JsonNode candidate = candidates.get(index);
      String candidatePrefix = prefix + ".expectedCandidates[" + index + "]";
      requireObject(candidate, candidatePrefix);
      String email = requiredText(candidate, "email", candidatePrefix);
      String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
      if (!candidateEmails.add(normalizedEmail)) {
        throw invalid(candidatePrefix + ".email duplicates a candidate in this case");
      }
      JsonNode score = candidate.get("relevanceScore");
      if (score == null || !score.isIntegralNumber() || !score.canConvertToInt()) {
        throw invalid(candidatePrefix + ".relevanceScore must be an integer");
      }
      if (score.intValue() < 0 || score.intValue() > 100) {
        throw invalid(candidatePrefix + ".relevanceScore must be between 0 and 100");
      }
    }
  }

  private JsonNode readTree(InputStream inputStream, String source) {
    try {
      JsonNode root = objectMapper.readTree(inputStream);
      if (root == null) {
        throw invalid(source + " is empty");
      }
      return root;
    } catch (IOException exception) {
      throw new UncheckedIOException("Unable to parse " + source, exception);
    }
  }

  private static void requireObject(JsonNode value, String path) {
    if (value == null || !value.isObject()) {
      throw invalid(path + " must be an object");
    }
  }

  private static String requiredText(JsonNode object, String field, String path) {
    JsonNode value = object.get(field);
    if (value == null || !value.isTextual() || value.textValue().isBlank()) {
      throw invalid(path + "." + field + " must be a non-empty string");
    }
    return value.textValue();
  }

  private static EvaluationDataValidationException invalid(String reason) {
    return new EvaluationDataValidationException("Invalid golden dataset: " + reason);
  }
}

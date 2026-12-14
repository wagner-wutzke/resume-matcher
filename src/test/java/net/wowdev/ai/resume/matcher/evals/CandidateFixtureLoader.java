package net.wowdev.ai.resume.matcher.evals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;
import org.springframework.stereotype.Component;

@Component
public final class CandidateFixtureLoader {

  private static final List<String> PROFILE_FIELDS =
      List.of(
          "fullname", "country", "city", "position", "skills", "allocation", "yearsOfExperience");
  private static final List<String> EXPERIENCE_FIELDS =
      List.of("title", "company", "period", "responsibilities", "achievements");

  private final ObjectMapper objectMapper;

  public CandidateFixtureLoader(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public Map<String, Candidate> load(InputStream inputStream) {
    JsonNode root = readTree(inputStream);
    JsonNode candidatesNode = root.get("candidates");
    if (!root.isObject()
        || candidatesNode == null
        || !candidatesNode.isArray()
        || candidatesNode.isEmpty()) {
      throw invalid("root must contain a non-empty candidates array");
    }

    Map<String, Candidate> candidatesByEmail = new HashMap<>();
    Set<String> candidateIds = new HashSet<>();
    for (int index = 0; index < candidatesNode.size(); index++) {
      JsonNode candidateNode = candidatesNode.get(index);
      String path = "candidates[" + index + "]";
      Candidate candidate = parseCandidate(candidateNode, path);
      String normalizedEmail = Candidate.normalizeEmail(candidate.email());
      if (candidatesByEmail.putIfAbsent(normalizedEmail, candidate) != null) {
        throw invalid(path + ".email duplicates a fixture join key");
      }
      if (!candidateIds.add(candidate.id())) {
        throw invalid(path + ".candidateId duplicates a fixture ID");
      }
    }
    return Map.copyOf(candidatesByEmail);
  }

  public void validateCoverage(
      List<GoldenJobCase> goldenSet, Map<String, Candidate> candidatesByEmail) {
    for (int caseIndex = 0; caseIndex < goldenSet.size(); caseIndex++) {
      GoldenJobCase jobCase = goldenSet.get(caseIndex);
      for (int candidateIndex = 0;
          candidateIndex < jobCase.expectedCandidates().size();
          candidateIndex++) {
        String email =
            Candidate.normalizeEmail(jobCase.expectedCandidates().get(candidateIndex).email());
        if (!candidatesByEmail.containsKey(email)) {
          throw invalid("golden case " + caseIndex + " has an unresolved candidate fixture");
        }
      }
    }
  }

  private Candidate parseCandidate(JsonNode node, String path) {
    if (!node.isObject()) {
      throw invalid(path + " must be an object");
    }
    String candidateId = requiredText(node, "candidateId", path);
    String email = requiredText(node, "email", path);
    List<String> profileValues = new ArrayList<>();
    for (String field : PROFILE_FIELDS) {
      profileValues.add(requiredTextAllowEmpty(node, field, path));
    }

    JsonNode certificationsNode = node.get("certifications");
    List<String> certifications = stringArray(certificationsNode, path + ".certifications");
    JsonNode experiencesNode = node.get("experiences");
    List<CandidateExperience> experiences = parseExperiences(experiencesNode, path);
    if (!hasEvidence(profileValues.get(4), certifications, experiences)) {
      throw invalid(path + " must contain candidate evidence");
    }

    return new Candidate(
        candidateId,
        email,
        profileValues.get(0),
        profileValues.get(1),
        profileValues.get(2),
        profileValues.get(3),
        profileValues.get(4),
        profileValues.get(5),
        profileValues.get(6),
        experiences,
        certifications);
  }

  private List<CandidateExperience> parseExperiences(JsonNode node, String path) {
    if (node == null || !node.isArray()) {
      throw invalid(path + ".experiences must be an array");
    }
    List<CandidateExperience> experiences = new ArrayList<>();
    for (int index = 0; index < node.size(); index++) {
      JsonNode experience = node.get(index);
      String experiencePath = path + ".experiences[" + index + "]";
      if (!experience.isObject()) {
        throw invalid(experiencePath + " must be an object");
      }
      experiences.add(
          new CandidateExperience(
              requiredTextAllowEmpty(experience, EXPERIENCE_FIELDS.get(0), experiencePath),
              requiredTextAllowEmpty(experience, EXPERIENCE_FIELDS.get(1), experiencePath),
              requiredTextAllowEmpty(experience, EXPERIENCE_FIELDS.get(2), experiencePath),
              requiredTextAllowEmpty(experience, EXPERIENCE_FIELDS.get(3), experiencePath),
              requiredTextAllowEmpty(experience, EXPERIENCE_FIELDS.get(4), experiencePath)));
    }
    return List.copyOf(experiences);
  }

  private List<String> stringArray(JsonNode node, String path) {
    if (node == null || !node.isArray()) {
      throw invalid(path + " must be an array");
    }
    List<String> values = new ArrayList<>();
    for (int index = 0; index < node.size(); index++) {
      JsonNode value = node.get(index);
      if (!value.isTextual()) {
        throw invalid(path + " entries must be strings");
      }
      values.add(value.textValue());
    }
    return List.copyOf(values);
  }

  private boolean hasEvidence(
      String skills, List<String> certifications, List<CandidateExperience> experiences) {
    return !skills.isBlank()
        || certifications.stream().anyMatch(value -> !value.isBlank())
        || experiences.stream()
            .anyMatch(
                experience ->
                    !experience.title().isBlank()
                        || !experience.responsibilities().isBlank()
                        || !experience.achievements().isBlank());
  }

  private JsonNode readTree(InputStream inputStream) {
    try {
      JsonNode root = objectMapper.readTree(inputStream);
      if (root == null) {
        throw invalid("fixture corpus is empty");
      }
      return root;
    } catch (IOException exception) {
      throw new UncheckedIOException("Unable to parse candidate fixture corpus", exception);
    }
  }

  private static String requiredText(JsonNode node, String field, String path) {
    String value = requiredTextAllowEmpty(node, field, path);
    if (value.isBlank()) {
      throw invalid(path + "." + field + " must be non-empty");
    }
    return value;
  }

  private static String requiredTextAllowEmpty(JsonNode node, String field, String path) {
    JsonNode value = node.get(field);
    if (value == null || !value.isTextual()) {
      throw invalid(path + "." + field + " must be a string");
    }
    return value.textValue();
  }

  private static EvaluationDataValidationException invalid(String reason) {
    return new EvaluationDataValidationException("Invalid candidate fixture corpus: " + reason);
  }
}

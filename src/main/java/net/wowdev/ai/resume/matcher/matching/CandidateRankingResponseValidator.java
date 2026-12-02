package net.wowdev.ai.resume.matcher.matching;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.springframework.stereotype.Component;

@Component
public class CandidateRankingResponseValidator {

  private static final String NO_EVIDENCE = "No evidence provided.";
  private static final Set<String> CRITERIA =
      Set.of("requiredSkills", "yearsOfExperience", "professionalExperience", "certifications");
  private static final Set<String> ITEM_FIELDS =
      Set.of(
          "candidateId", "weightedTotalScore", "matchPercentage", "rubricBreakdown", "explanation");
  private static final Set<String> CRITERION_FIELDS =
      Set.of("weight", "rawScore", "weightedScore", "citation");

  private final ObjectMapper objectMapper;
  private final RubricScoreCalculator scoreCalculator;

  public CandidateRankingResponseValidator(
      ObjectMapper objectMapper, RubricScoreCalculator scoreCalculator) {
    this.objectMapper = objectMapper;
    this.scoreCalculator = scoreCalculator;
  }

  public List<CandidateChunkRanking> validate(
      String response, List<Candidate> candidates, RubricWeights effectiveWeights) {
    Map<String, Integer> expectedRanks = expectedCandidateRanks(candidates);
    JsonNode root = parse(response);
    if (!root.isObject() || root.size() != 1 || !root.path("items").isArray()) {
      throw invalidResponse();
    }

    JsonNode items = root.path("items");
    if (items.size() != expectedRanks.size()) {
      throw invalidResponse();
    }

    List<CandidateChunkRanking> rankings = new ArrayList<>();
    Set<String> seenCandidateIds = new HashSet<>();
    for (JsonNode item : items) {
      rankings.add(parseItem(item, expectedRanks, seenCandidateIds, effectiveWeights));
    }
    if (!seenCandidateIds.equals(expectedRanks.keySet())) {
      throw invalidResponse();
    }
    return rankings.stream()
        .sorted((left, right) -> Integer.compare(left.rank(), right.rank()))
        .toList();
  }

  private Map<String, Integer> expectedCandidateRanks(List<Candidate> candidates) {
    Map<String, Integer> expectedRanks = new LinkedHashMap<>();
    for (int index = 0; index < candidates.size(); index++) {
      String candidateId = candidates.get(index).id();
      if (candidateId == null || candidateId.isBlank() || expectedRanks.containsKey(candidateId)) {
        throw invalidResponse();
      }
      expectedRanks.put(candidateId, index + 1);
    }
    return expectedRanks;
  }

  private JsonNode parse(String response) {
    if (response == null || response.isBlank()) {
      throw invalidResponse();
    }
    try {
      return objectMapper
          .reader()
          .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .readTree(response);
    } catch (JsonProcessingException exception) {
      throw invalidResponse();
    }
  }

  private CandidateChunkRanking parseItem(
      JsonNode item,
      Map<String, Integer> expectedRanks,
      Set<String> seenCandidateIds,
      RubricWeights effectiveWeights) {
    if (!hasExactFields(item, ITEM_FIELDS)
        || !item.path("candidateId").isTextual()
        || !item.path("weightedTotalScore").isNumber()
        || !item.path("matchPercentage").isIntegralNumber()
        || !item.path("matchPercentage").canConvertToInt()
        || !item.path("rubricBreakdown").isObject()
        || !item.path("explanation").isTextual()) {
      throw invalidResponse();
    }

    String candidateId = item.path("candidateId").asText();
    int matchPercentage = item.path("matchPercentage").intValue();
    String explanation = item.path("explanation").asText();
    if (!expectedRanks.containsKey(candidateId)
        || !seenCandidateIds.add(candidateId)
        || matchPercentage < 0
        || matchPercentage > 100
        || explanation.isBlank()) {
      throw invalidResponse();
    }

    CandidateRubricScore rubricScore =
        parseBreakdown(
            item.path("rubricBreakdown"), item.path("weightedTotalScore"), effectiveWeights);
    return new CandidateChunkRanking(
        candidateId, expectedRanks.get(candidateId), matchPercentage, explanation, rubricScore);
  }

  private CandidateRubricScore parseBreakdown(
      JsonNode breakdown, JsonNode modelTotal, RubricWeights effectiveWeights) {
    if (!hasExactFields(breakdown, CRITERIA)) {
      throw invalidResponse();
    }

    RubricEvidence evidence =
        new RubricEvidence(
            parseCriterion(breakdown.path("requiredSkills"), effectiveWeights.requiredSkills()),
            parseCriterion(
                breakdown.path("yearsOfExperience"), effectiveWeights.yearsOfExperience()),
            parseCriterion(
                breakdown.path("professionalExperience"),
                effectiveWeights.professionalExperience()),
            parseCriterion(breakdown.path("certifications"), effectiveWeights.certifications()));
    CandidateRubricScore calculated = scoreCalculator.calculate(effectiveWeights, evidence);
    if (modelTotal.decimalValue().compareTo(calculated.weightedTotalScore()) != 0) {
      throw invalidResponse();
    }
    verifyModelScores(breakdown, calculated.rubricBreakdown());
    return calculated;
  }

  private RubricCriterionEvidence parseCriterion(JsonNode criterion, BigDecimal effectiveWeight) {
    if (!hasExactFields(criterion, CRITERION_FIELDS)
        || !criterion.path("weight").isNumber()
        || !criterion.path("rawScore").isIntegralNumber()
        || !criterion.path("rawScore").canConvertToInt()
        || !criterion.path("weightedScore").isNumber()
        || !criterion.path("citation").isTextual()) {
      throw invalidResponse();
    }

    BigDecimal modelWeight = criterion.path("weight").decimalValue();
    int rawScore = criterion.path("rawScore").intValue();
    String citation = criterion.path("citation").asText();
    if (modelWeight.compareTo(effectiveWeight) != 0
        || rawScore < 0
        || rawScore > 5
        || citation.isBlank()
        || (rawScore == 0 && !NO_EVIDENCE.equals(citation))
        || (rawScore > 0 && NO_EVIDENCE.equals(citation))) {
      throw invalidResponse();
    }
    return new RubricCriterionEvidence(rawScore, citation);
  }

  private void verifyModelScores(JsonNode modelBreakdown, RubricBreakdown calculated) {
    verifyWeightedScore(
        modelBreakdown.path("requiredSkills"), calculated.requiredSkills().weightedScore());
    verifyWeightedScore(
        modelBreakdown.path("yearsOfExperience"), calculated.yearsOfExperience().weightedScore());
    verifyWeightedScore(
        modelBreakdown.path("professionalExperience"),
        calculated.professionalExperience().weightedScore());
    verifyWeightedScore(
        modelBreakdown.path("certifications"), calculated.certifications().weightedScore());
  }

  private void verifyWeightedScore(JsonNode criterion, BigDecimal calculated) {
    if (criterion.path("weightedScore").decimalValue().compareTo(calculated) != 0) {
      throw invalidResponse();
    }
  }

  private boolean hasExactFields(JsonNode node, Set<String> expectedFields) {
    if (!node.isObject() || node.size() != expectedFields.size()) {
      return false;
    }
    Set<String> actualFields = new HashSet<>();
    node.fieldNames().forEachRemaining(actualFields::add);
    return actualFields.equals(expectedFields);
  }

  private CandidateRankingResponseException invalidResponse() {
    return new CandidateRankingResponseException();
  }
}

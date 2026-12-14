package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RubricWeightsResolver {

  private static final BigDecimal TOTAL_WEIGHT = new BigDecimal("100");
  private static final Set<String> CRITERIA =
      Set.of("requiredSkills", "yearsOfExperience", "professionalExperience", "certifications");

  private final RubricWeights defaultWeights;

  public RubricWeightsResolver() {
    this("35", "15", "30", "20");
  }

  @Autowired
  public RubricWeightsResolver(
      @Value("${candidate.matching.rubric-weights.required-skills:35}") String requiredSkills,
      @Value("${candidate.matching.rubric-weights.years-of-experience:15}")
          String yearsOfExperience,
      @Value("${candidate.matching.rubric-weights.professional-experience:30}")
          String professionalExperience,
      @Value("${candidate.matching.rubric-weights.certifications:20}") String certifications) {
    this.defaultWeights =
        configuredDefaults(
            requiredSkills, yearsOfExperience, professionalExperience, certifications);
  }

  public RubricWeights resolve(CandidateMatchRequest request) {
    if (request == null || request.criterionWeights() == null) {
      return defaultWeights;
    }

    Map<String, BigDecimal> values = request.criterionWeights();
    if (!values.keySet().equals(CRITERIA)) {
      throw invalidWeights();
    }

    BigDecimal requiredSkills = requiredValue(values, "requiredSkills");
    BigDecimal yearsOfExperience = requiredValue(values, "yearsOfExperience");
    BigDecimal professionalExperience = requiredValue(values, "professionalExperience");
    BigDecimal certifications = requiredValue(values, "certifications");
    BigDecimal sum =
        requiredSkills.add(yearsOfExperience).add(professionalExperience).add(certifications);
    if (sum.compareTo(TOTAL_WEIGHT) != 0) {
      throw invalidWeights();
    }

    return new RubricWeights(
        requiredSkills, yearsOfExperience, professionalExperience, certifications);
  }

  private BigDecimal requiredValue(Map<String, BigDecimal> values, String criterion) {
    BigDecimal value = values.get(criterion);
    if (value == null || value.signum() < 0) {
      throw invalidWeights();
    }
    return value;
  }

  private RubricWeights configuredDefaults(
      String requiredSkills,
      String yearsOfExperience,
      String professionalExperience,
      String certifications) {
    try {
      RubricWeights weights =
          new RubricWeights(
              new BigDecimal(requiredSkills),
              new BigDecimal(yearsOfExperience),
              new BigDecimal(professionalExperience),
              new BigDecimal(certifications));
      if (weights.requiredSkills().signum() < 0
          || weights.yearsOfExperience().signum() < 0
          || weights.professionalExperience().signum() < 0
          || weights.certifications().signum() < 0
          || weights
                  .requiredSkills()
                  .add(weights.yearsOfExperience())
                  .add(weights.professionalExperience())
                  .add(weights.certifications())
                  .compareTo(TOTAL_WEIGHT)
              != 0) {
        throw new IllegalStateException(
            "Configured rubric weights must be non-negative and sum to 100");
      }
      return weights;
    } catch (NumberFormatException exception) {
      throw new IllegalStateException("Configured rubric weights must be valid numbers");
    }
  }

  private InvalidRubricWeightsException invalidWeights() {
    return new InvalidRubricWeightsException();
  }
}

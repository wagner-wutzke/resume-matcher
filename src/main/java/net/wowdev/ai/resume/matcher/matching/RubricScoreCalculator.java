package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

@Component
public class RubricScoreCalculator {

  private static final BigDecimal MAX_RAW_SCORE = new BigDecimal("5");
  private static final BigDecimal RAW_SCORE_DIVISOR = new BigDecimal("5");
  private static final int WEIGHTED_SCORE_SCALE = 1;

  public CandidateRubricScore calculate(RubricWeights weights, RubricEvidence evidence) {
    RubricBreakdown breakdown =
        new RubricBreakdown(
            calculateCriterion(weights.requiredSkills(), evidence.requiredSkills()),
            calculateCriterion(weights.yearsOfExperience(), evidence.yearsOfExperience()),
            calculateCriterion(weights.professionalExperience(), evidence.professionalExperience()),
            calculateCriterion(weights.certifications(), evidence.certifications()));
    BigDecimal weightedTotalScore =
        breakdown
            .requiredSkills()
            .weightedScore()
            .add(breakdown.yearsOfExperience().weightedScore())
            .add(breakdown.professionalExperience().weightedScore())
            .add(breakdown.certifications().weightedScore())
            .setScale(WEIGHTED_SCORE_SCALE, RoundingMode.HALF_UP);
    return new CandidateRubricScore(weightedTotalScore, breakdown);
  }

  private RubricCriterionScore calculateCriterion(
      BigDecimal weight, RubricCriterionEvidence evidence) {
    if (evidence == null || evidence.rawScore() < 0 || evidence.rawScore() > 5) {
      throw new IllegalArgumentException("Raw rubric score must be an integer from 0 through 5");
    }
    BigDecimal weightedScore =
        BigDecimal.valueOf(evidence.rawScore())
            .divide(RAW_SCORE_DIVISOR)
            .multiply(weight)
            .setScale(WEIGHTED_SCORE_SCALE, RoundingMode.HALF_UP);
    return new RubricCriterionScore(
        weight, evidence.rawScore(), weightedScore, evidence.citation());
  }
}

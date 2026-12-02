package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class RubricScoreCalculatorTest {

  private final RubricScoreCalculator calculator = new RubricScoreCalculator();

  @Test
  void shouldCalculateWeightedScoresAndTotalForEveryCriterion() {
    CandidateRubricScore result =
        calculator.calculate(
            defaultWeights(),
            new RubricEvidence(
                evidence(3, "Java skills"),
                evidence(2, "5 years experience"),
                evidence(4, "Built APIs"),
                evidence(1, "Listed certification")));

    assertThat(result.weightedTotalScore()).isEqualByComparingTo("57.0");
    assertThat(result.rubricBreakdown().requiredSkills().weightedScore())
        .isEqualByComparingTo("24.0");
    assertThat(result.rubricBreakdown().yearsOfExperience().weightedScore())
        .isEqualByComparingTo("6.0");
    assertThat(result.rubricBreakdown().professionalExperience().weightedScore())
        .isEqualByComparingTo("24.0");
    assertThat(result.rubricBreakdown().certifications().weightedScore())
        .isEqualByComparingTo("3.0");
  }

  @Test
  void shouldRoundCriterionScoresHalfUpBeforeSummingTotal() {
    RubricWeights weights =
        new RubricWeights(
            new BigDecimal("33.3"),
            new BigDecimal("33.3"),
            new BigDecimal("33.3"),
            new BigDecimal("0.1"));
    RubricEvidence evidence =
        new RubricEvidence(evidence(1, "a"), evidence(1, "b"), evidence(1, "c"), evidence(1, "d"));

    CandidateRubricScore result = calculator.calculate(weights, evidence);

    assertThat(result.rubricBreakdown().requiredSkills().weightedScore())
        .isEqualByComparingTo("6.7");
    assertThat(result.rubricBreakdown().certifications().weightedScore())
        .isEqualByComparingTo("0.0");
    assertThat(result.weightedTotalScore()).isEqualByComparingTo("20.1");
  }

  @Test
  void shouldRejectRawScoresOutsideZeroThroughFiveForEachCriterion() {
    List<RubricEvidence> invalidEvidence =
        List.of(
            new RubricEvidence(
                evidence(6, "a"), evidence(0, "b"), evidence(0, "c"), evidence(0, "d")),
            new RubricEvidence(
                evidence(0, "a"), evidence(-1, "b"), evidence(0, "c"), evidence(0, "d")),
            new RubricEvidence(
                evidence(0, "a"), evidence(0, "b"), evidence(6, "c"), evidence(0, "d")),
            new RubricEvidence(
                evidence(0, "a"), evidence(0, "b"), evidence(0, "c"), evidence(-1, "d")));

    for (RubricEvidence evidence : invalidEvidence) {
      assertThatThrownBy(() -> calculator.calculate(defaultWeights(), evidence))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Raw rubric score must be an integer from 0 through 5");
    }
  }

  private RubricWeights defaultWeights() {
    return new RubricWeights(
        new BigDecimal("40"), new BigDecimal("15"), new BigDecimal("30"), new BigDecimal("15"));
  }

  private RubricCriterionEvidence evidence(int rawScore, String citation) {
    return new RubricCriterionEvidence(rawScore, citation);
  }
}

package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchRequest;
import org.junit.jupiter.api.Test;

class RubricWeightsResolverTest {

  private final RubricWeightsResolver resolver = new RubricWeightsResolver();

  @Test
  void shouldUseDefaultWeightsWhenRequestOrWeightsAreOmitted() {
    assertThat(resolver.resolve(null)).isEqualTo(defaultWeights());
    assertThat(resolver.resolve(new CandidateMatchRequest(null))).isEqualTo(defaultWeights());
  }

  @Test
  void shouldUseConfiguredDefaultsWhenRequestWeightsAreOmitted() {
    RubricWeightsResolver configured = new RubricWeightsResolver("40", "10", "30", "20");

    assertThat(configured.resolve(null))
        .isEqualTo(
            new RubricWeights(
                new BigDecimal("40"),
                new BigDecimal("10"),
                new BigDecimal("30"),
                new BigDecimal("20")));
  }

  @Test
  void shouldUseValidCustomWeights() {
    RubricWeights weights =
        resolver.resolve(new CandidateMatchRequest(weights("35", "20", "25", "20")));

    assertThat(weights)
        .isEqualTo(
            new RubricWeights(
                new BigDecimal("35"),
                new BigDecimal("20"),
                new BigDecimal("25"),
                new BigDecimal("20")));
  }

  @Test
  void shouldRejectMissingCriterion() {
    Map<String, BigDecimal> values = weights("40", "15", "30", "15");
    values.remove("certifications");

    assertThatThrownBy(() -> resolver.resolve(new CandidateMatchRequest(values)))
        .isInstanceOf(InvalidRubricWeightsException.class);
  }

  @Test
  void shouldRejectUnknownCriterion() {
    Map<String, BigDecimal> values = weights("40", "15", "30", "15");
    values.put("domainExperience", BigDecimal.ZERO);

    assertThatThrownBy(() -> resolver.resolve(new CandidateMatchRequest(values)))
        .isInstanceOf(InvalidRubricWeightsException.class);
  }

  @Test
  void shouldRejectNegativeOrNullValues() {
    Map<String, BigDecimal> negative = weights("40", "15", "30", "15");
    negative.put("requiredSkills", new BigDecimal("-1"));
    Map<String, BigDecimal> nullValue = weights("40", "15", "30", "15");
    nullValue.put("requiredSkills", null);

    assertThatThrownBy(() -> resolver.resolve(new CandidateMatchRequest(negative)))
        .isInstanceOf(InvalidRubricWeightsException.class);
    assertThatThrownBy(() -> resolver.resolve(new CandidateMatchRequest(nullValue)))
        .isInstanceOf(InvalidRubricWeightsException.class);
  }

  @Test
  void shouldRejectWeightsThatDoNotSumToOneHundred() {
    Map<String, BigDecimal> values = weights("40", "15", "30", "14");

    assertThatThrownBy(() -> resolver.resolve(new CandidateMatchRequest(values)))
        .isInstanceOf(InvalidRubricWeightsException.class);
  }

  private RubricWeights defaultWeights() {
    return new RubricWeights(
        new BigDecimal("35"), new BigDecimal("15"), new BigDecimal("30"), new BigDecimal("20"));
  }

  private Map<String, BigDecimal> weights(
      String requiredSkills,
      String yearsOfExperience,
      String professionalExperience,
      String certifications) {
    Map<String, BigDecimal> weights = new LinkedHashMap<>();
    weights.put("requiredSkills", new BigDecimal(requiredSkills));
    weights.put("yearsOfExperience", new BigDecimal(yearsOfExperience));
    weights.put("professionalExperience", new BigDecimal(professionalExperience));
    weights.put("certifications", new BigDecimal(certifications));
    return weights;
  }
}

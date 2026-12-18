package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.BigInteger;
import org.junit.jupiter.api.Test;

class RequestCostCalculatorTest {

  @Test
  void usesDefaultsAndCalculatesSeparateCostsExactly() {
    CandidateMatchingPricing pricing = new CandidateMatchingPricing("0.10", "0.50");
    RequestCost cost =
        new RequestCostCalculator(pricing)
            .calculate(BigInteger.valueOf(2300), BigInteger.valueOf(480), 123L);

    assertThat(cost.durationMillis()).isEqualTo(123L);
    assertThat(cost.inputCostUsd()).isEqualByComparingTo(new BigDecimal("0.00023"));
    assertThat(cost.outputCostUsd()).isEqualByComparingTo(new BigDecimal("0.00024"));
    assertThat(cost.totalCostUsd()).isEqualByComparingTo(new BigDecimal("0.00047"));
  }

  @Test
  void marksTotalsAndCostsUnavailableWhenUsageIsMissing() {
    RequestCost cost =
        new RequestCostCalculator(new CandidateMatchingPricing("0.10", "0.50"))
            .calculate(BigInteger.valueOf(10), null, 5L);

    assertThat(cost.inputCostUsd()).isNull();
    assertThat(cost.totalCostUsd()).isNull();
  }

  @Test
  void rejectsNegativeOrMalformedPrices() {
    assertThatThrownBy(() -> new CandidateMatchingPricing("-1", "0.5"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("input-per-million-usd");
    assertThatThrownBy(() -> new CandidateMatchingPricing("x", "0.5"))
        .isInstanceOf(IllegalStateException.class);
  }
}

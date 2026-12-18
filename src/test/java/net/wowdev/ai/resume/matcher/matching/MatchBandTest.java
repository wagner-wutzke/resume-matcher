package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MatchBandTest {

  @Test
  void shouldClassifyFractionalTotalsAtInclusiveThresholds() {
    assertThat(MatchBand.fromWeightedTotal(new BigDecimal("50.99"))).isEqualTo(MatchBand.NO_MATCH);
    assertThat(MatchBand.fromWeightedTotal(new BigDecimal("51.00"))).isEqualTo(MatchBand.LOW_MATCH);
    assertThat(MatchBand.fromWeightedTotal(new BigDecimal("70.99"))).isEqualTo(MatchBand.LOW_MATCH);
    assertThat(MatchBand.fromWeightedTotal(new BigDecimal("71.00")))
        .isEqualTo(MatchBand.GOOD_MATCH);
    assertThat(MatchBand.fromWeightedTotal(new BigDecimal("85.99")))
        .isEqualTo(MatchBand.GOOD_MATCH);
    assertThat(MatchBand.fromWeightedTotal(new BigDecimal("86.00")))
        .isEqualTo(MatchBand.STRONG_MATCH);
  }

  @Test
  void shouldRejectInvalidTotalsAndLabels() {
    assertThatThrownBy(() -> MatchBand.fromWeightedTotal(null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MatchBand.fromWeightedTotal(new BigDecimal("100.01")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MatchBand.fromLabel("other"))
        .isInstanceOf(IllegalArgumentException.class);
    for (MatchBand band : MatchBand.values()) {
      assertThat(MatchBand.fromLabel(band.label())).isEqualTo(band);
    }
  }
}

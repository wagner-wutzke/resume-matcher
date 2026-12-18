package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CandidateMatchingPricing {

  private final BigDecimal inputPerMillionUsd;
  private final BigDecimal outputPerMillionUsd;

  public CandidateMatchingPricing(
      @Value("${candidate.matching.pricing.input-per-million-usd:0.10}") String input,
      @Value("${candidate.matching.pricing.output-per-million-usd:0.50}") String output) {
    this.inputPerMillionUsd = parse(input, "input-per-million-usd");
    this.outputPerMillionUsd = parse(output, "output-per-million-usd");
  }

  public BigDecimal getInputPerMillionUsd() {
    return inputPerMillionUsd;
  }

  public BigDecimal getOutputPerMillionUsd() {
    return outputPerMillionUsd;
  }

  private BigDecimal parse(String value, String property) {
    try {
      BigDecimal price = new BigDecimal(value.trim());
      if (price.signum() >= 0) {
        return price;
      }
    } catch (RuntimeException ignored) {
      // Report a safe property-specific configuration error.
    }
    throw new IllegalStateException(
        "candidate.matching.pricing." + property + " must be a non-negative decimal");
  }
}

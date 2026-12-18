package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;
import java.math.BigInteger;
import org.springframework.stereotype.Component;

@Component
public class RequestCostCalculator {

  private static final BigDecimal TOKENS_PER_MILLION = new BigDecimal("1000000");
  private final CandidateMatchingPricing pricing;

  public RequestCostCalculator(CandidateMatchingPricing pricing) {
    this.pricing = pricing;
  }

  public RequestCost calculate(
      BigInteger inputTokens, BigInteger outputTokens, Long durationMillis) {
    if (inputTokens == null || outputTokens == null) {
      return new RequestCost(inputTokens, outputTokens, durationMillis, null, null, null);
    }
    BigDecimal inputCost = cost(inputTokens, pricing.getInputPerMillionUsd());
    BigDecimal outputCost = cost(outputTokens, pricing.getOutputPerMillionUsd());
    return new RequestCost(
        inputTokens,
        outputTokens,
        durationMillis,
        inputCost,
        outputCost,
        inputCost.add(outputCost));
  }

  private BigDecimal cost(BigInteger tokens, BigDecimal pricePerMillion) {
    return new BigDecimal(tokens)
        .multiply(pricePerMillion)
        .divide(TOKENS_PER_MILLION)
        .stripTrailingZeros();
  }
}

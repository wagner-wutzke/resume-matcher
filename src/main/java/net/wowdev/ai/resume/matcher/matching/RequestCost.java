package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;
import java.math.BigInteger;

public record RequestCost(
    BigInteger inputTokens,
    BigInteger outputTokens,
    Long durationMillis,
    BigDecimal inputCostUsd,
    BigDecimal outputCostUsd,
    BigDecimal totalCostUsd) {}

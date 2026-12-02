package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;

public record RubricCriterionScore(
    BigDecimal weight, int rawScore, BigDecimal weightedScore, String citation) {}

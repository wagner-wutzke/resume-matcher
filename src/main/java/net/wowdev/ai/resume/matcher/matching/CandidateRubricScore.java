package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;

public record CandidateRubricScore(
    BigDecimal weightedTotalScore, RubricBreakdown rubricBreakdown) {}

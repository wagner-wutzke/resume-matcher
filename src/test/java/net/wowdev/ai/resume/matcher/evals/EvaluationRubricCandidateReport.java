package net.wowdev.ai.resume.matcher.evals;

import java.math.BigDecimal;
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;

public record EvaluationRubricCandidateReport(
    String candidateId, int rank, BigDecimal weightedTotalScore, RubricBreakdown rubricBreakdown) {}

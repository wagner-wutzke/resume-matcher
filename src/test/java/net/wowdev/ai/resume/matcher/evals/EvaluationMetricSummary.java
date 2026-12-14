package net.wowdev.ai.resume.matcher.evals;

public record EvaluationMetricSummary(
    Double value, int observationsIncluded, int failedCases, int notApplicableCases) {}

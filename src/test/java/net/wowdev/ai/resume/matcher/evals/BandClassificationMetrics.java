package net.wowdev.ai.resume.matcher.evals;

public record BandClassificationMetrics(
    EvaluationMetricValue precision,
    EvaluationMetricValue recall,
    EvaluationMetricValue f1,
    int truePositives,
    int predicted,
    int actual) {}

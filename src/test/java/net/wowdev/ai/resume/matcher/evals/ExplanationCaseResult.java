package net.wowdev.ai.resume.matcher.evals;

public record ExplanationCaseResult(
    String jobId,
    EvaluationStageStatus status,
    EvaluationMetricValue passRate,
    int explanationsEvaluated,
    int passed,
    int failed,
    String failureCategory) {}

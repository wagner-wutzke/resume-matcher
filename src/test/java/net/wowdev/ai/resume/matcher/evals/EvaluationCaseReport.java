package net.wowdev.ai.resume.matcher.evals;

public record EvaluationCaseReport(
    String jobId,
    EvaluationRunStatus status,
    EvaluationStageReport retrieval,
    EvaluationStageReport ranking,
    EvaluationStageReport matchScore,
    EvaluationStageReport explanation) {}

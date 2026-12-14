package net.wowdev.ai.resume.matcher.evals;

import java.time.Instant;

public record EvaluationRunMetadata(
    String runId,
    String datasetRevision,
    Instant startedAt,
    Instant endedAt,
    EvaluationProperties properties,
    String chatModelId,
    String evaluatorId,
    EvaluationMatchingConfiguration matchingConfiguration,
    String integrationMode) {}

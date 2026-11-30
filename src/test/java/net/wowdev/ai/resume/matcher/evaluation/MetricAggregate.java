package net.wowdev.ai.resume.matcher.evaluation;

public record MetricAggregate(
    MetricResult metric, int includedCaseCount, int notApplicableCaseCount) {}

package net.wowdev.ai.resume.matcher.matching;

import org.springframework.ai.chat.metadata.Usage;

public record LlmOperationMeasurement(long durationMillis, Usage usage) {}

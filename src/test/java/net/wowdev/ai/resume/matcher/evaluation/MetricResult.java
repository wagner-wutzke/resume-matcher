package net.wowdev.ai.resume.matcher.evaluation;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;

public record MetricResult(
    @JsonSerialize(using = FourDecimalSerializer.class) Double value,
    String status,
    String reason) {

  public static MetricResult available(double value) {
    return new MetricResult(value, "AVAILABLE", null);
  }

  public static MetricResult notApplicable(String reason) {
    return new MetricResult(null, "NOT_APPLICABLE", reason);
  }

  public boolean isAvailable() {
    return value != null && status.equals("AVAILABLE");
  }
}

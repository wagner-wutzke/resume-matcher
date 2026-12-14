package net.wowdev.ai.resume.matcher.evals;

public record EvaluationMetricValue(Double value, String reason) {

  public static EvaluationMetricValue applicable(double value) {
    return new EvaluationMetricValue(value, null);
  }

  public static EvaluationMetricValue notApplicable(String reason) {
    return new EvaluationMetricValue(null, reason);
  }

  public boolean isApplicable() {
    return value != null;
  }
}

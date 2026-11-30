package net.wowdev.ai.resume.matcher.evaluation;

public enum EvaluationMode {
  RETRIEVAL,
  RANKING,
  FULL;

  static EvaluationMode parse(String value) {
    try {
      return EvaluationMode.valueOf(value.trim().toUpperCase());
    } catch (RuntimeException exception) {
      throw new EvaluationConfigurationException(
          "evaluation.mode must be retrieval, ranking, or full");
    }
  }
}

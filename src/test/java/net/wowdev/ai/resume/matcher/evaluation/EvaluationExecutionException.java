package net.wowdev.ai.resume.matcher.evaluation;

public class EvaluationExecutionException extends RuntimeException {

  public EvaluationExecutionException(EvaluationRunStatus status) {
    super("Evaluation run finished with status " + status);
  }
}

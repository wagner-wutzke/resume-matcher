package net.wowdev.ai.resume.matcher.evaluation;

public class EvaluationReportException extends RuntimeException {

  public EvaluationReportException() {
    super("Evaluation report could not be written");
  }
}

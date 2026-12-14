package net.wowdev.ai.resume.matcher.evals;

public final class EvaluationReportWriteException extends RuntimeException {

  public EvaluationReportWriteException() {
    super("Evaluation report write failed");
  }

  public String failureCategory() {
    return "REPORT_WRITE_FAILED";
  }
}

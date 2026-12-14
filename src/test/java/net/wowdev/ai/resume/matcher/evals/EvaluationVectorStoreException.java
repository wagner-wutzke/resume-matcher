package net.wowdev.ai.resume.matcher.evals;

public final class EvaluationVectorStoreException extends RuntimeException {

  private final String failureCategory;

  public EvaluationVectorStoreException(String failureCategory) {
    super("Evaluation vector collection operation failed");
    this.failureCategory = failureCategory;
  }

  public String failureCategory() {
    return failureCategory;
  }
}

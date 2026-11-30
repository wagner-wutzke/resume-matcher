package net.wowdev.ai.resume.matcher.evaluation;

public class EvaluationCollectionException extends RuntimeException {

  private final String category;

  public EvaluationCollectionException(String category) {
    super(category);
    this.category = category;
  }

  public String category() {
    return category;
  }
}

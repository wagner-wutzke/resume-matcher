package net.wowdev.ai.resume.matcher.matching;

public record CandidateChunkRanking(
    String candidateId,
    int rank,
    String explanation,
    CandidateRubricScore rubricScore) {

  public CandidateChunkRanking(
      String candidateId, int rank, String explanation) {
    this(candidateId, rank, explanation, null);
  }
}

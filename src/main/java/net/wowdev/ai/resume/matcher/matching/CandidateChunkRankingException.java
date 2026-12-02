package net.wowdev.ai.resume.matcher.matching;

public class CandidateChunkRankingException extends RuntimeException {

  public CandidateChunkRankingException() {
    super("Candidate chunk ranking failed");
  }

  public CandidateChunkRankingException(Throwable cause) {
    super("Candidate chunk ranking failed", cause);
  }
}

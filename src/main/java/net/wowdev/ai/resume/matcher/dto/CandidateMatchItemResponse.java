package net.wowdev.ai.resume.matcher.dto;

import java.math.BigDecimal;
import net.wowdev.ai.resume.matcher.matching.CandidateRubricScore;
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;
import net.wowdev.ai.resume.matcher.model.Candidate;

public record CandidateMatchItemResponse(
    int rank,
    int matchPercentage,
    BigDecimal weightedTotalScore,
    RubricBreakdown rubricBreakdown,
    CandidateSummaryResponse candidate,
    String explanation) {

  public static CandidateMatchItemResponse from(
      int rank,
      int matchPercentage,
      CandidateRubricScore rubricScore,
      Candidate candidate,
      String explanation) {
    return new CandidateMatchItemResponse(
        rank,
        matchPercentage,
        rubricScore.weightedTotalScore(),
        rubricScore.rubricBreakdown(),
        CandidateSummaryResponse.from(candidate),
        explanation);
  }
}

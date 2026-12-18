package net.wowdev.ai.resume.matcher.dto;

import java.math.BigDecimal;
import net.wowdev.ai.resume.matcher.matching.CandidateRubricScore;
import net.wowdev.ai.resume.matcher.matching.MatchBand;
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;
import net.wowdev.ai.resume.matcher.model.Candidate;

public record CandidateMatchItemResponse(
    int rank,
    BigDecimal weightedTotalScore,
    String matchBand,
    RubricBreakdown rubricBreakdown,
    CandidateSummaryResponse candidate,
    String explanation) {

  public static CandidateMatchItemResponse from(
      int rank, CandidateRubricScore rubricScore, Candidate candidate, String explanation) {
    return new CandidateMatchItemResponse(
        rank,
        rubricScore.weightedTotalScore(),
        MatchBand.fromWeightedTotal(rubricScore.weightedTotalScore()).label(),
        rubricScore.rubricBreakdown(),
        CandidateSummaryResponse.from(candidate),
        explanation);
  }
}

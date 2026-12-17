package net.wowdev.ai.resume.matcher.dto;

import net.wowdev.ai.resume.matcher.model.Candidate;

public record CandidateSummaryResponse(
    String id,
    String fullname,
    String position,
    String country,
    String city,
    String yearsOfExperience) {

  public static CandidateSummaryResponse from(Candidate candidate) {
    if (candidate == null) {
      throw new IllegalArgumentException("Candidate is required to create a summary response");
    }
    return new CandidateSummaryResponse(
        candidate.id(),
        candidate.fullname(),
        candidate.position(),
        candidate.country(),
        candidate.city(),
        candidate.yearsOfExperience());
  }
}

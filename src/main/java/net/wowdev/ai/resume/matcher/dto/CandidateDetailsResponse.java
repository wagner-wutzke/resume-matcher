package net.wowdev.ai.resume.matcher.dto;

import java.util.List;
import net.wowdev.ai.resume.matcher.model.Candidate;

public record CandidateDetailsResponse(
    String id,
    String email,
    String fullname,
    String country,
    String city,
    String position,
    String skills,
    String allocation,
    String yearsOfExperience,
    List<CandidateExperienceResponse> experiences,
    List<String> certifications) {

  public CandidateDetailsResponse(
      String id,
      String email,
      String fullname,
      String country,
      String city,
      String position,
      String skills,
      String allocation,
      String yearsOfExperience,
      List<CandidateExperienceResponse> experiences) {
    this(
        id,
        email,
        fullname,
        country,
        city,
        position,
        skills,
        allocation,
        yearsOfExperience,
        experiences,
        List.of());
  }

  public CandidateDetailsResponse {
    experiences = experiences == null ? List.of() : List.copyOf(experiences);
    certifications = certifications == null ? List.of() : List.copyOf(certifications);
  }

  public static CandidateDetailsResponse from(Candidate candidate) {
    return new CandidateDetailsResponse(
        candidate.id(),
        candidate.email(),
        candidate.fullname(),
        candidate.country(),
        candidate.city(),
        candidate.position(),
        candidate.skills(),
        candidate.allocation(),
        candidate.yearsOfExperience(),
        candidate.experiences().stream().map(CandidateExperienceResponse::from).toList(),
        candidate.certifications());
  }
}

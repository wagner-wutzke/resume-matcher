package net.wowdev.ai.resume.matcher.evaluation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.wowdev.ai.resume.matcher.model.Candidate;
import net.wowdev.ai.resume.matcher.model.CandidateExperience;

public record CandidateFixture(
    String candidateId,
    String fullname,
    String country,
    String city,
    String position,
    String skills,
    String allocation,
    String yearsOfExperience,
    List<CandidateExperience> experiences) {

  public CandidateFixture {
    experiences =
        experiences == null
            ? List.of()
            : Collections.unmodifiableList(new ArrayList<>(experiences));
  }

  Candidate toCandidate() {
    return new Candidate(
        candidateId,
        candidateId + "@evaluation.invalid",
        fullname,
        country,
        city,
        position,
        skills,
        allocation,
        yearsOfExperience,
        experiences);
  }
}

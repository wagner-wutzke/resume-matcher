package net.wowdev.ai.resume.matcher.evaluation;

import net.wowdev.ai.resume.matcher.model.JobOffer;

public record PositionFixture(
    String jobTitle,
    String company,
    String jobDescription,
    String requiredQualifications,
    Integer yearsOfExperience,
    String location,
    String allocation) {

  JobOffer toJobOffer(String caseId) {
    return new JobOffer(
        "evaluation-" + caseId,
        "evaluation-" + caseId,
        value(company),
        value(jobTitle),
        value(jobDescription),
        value(requiredQualifications),
        yearsOfExperience,
        value(location),
        value(allocation));
  }

  private String value(String input) {
    return input == null ? "" : input;
  }
}

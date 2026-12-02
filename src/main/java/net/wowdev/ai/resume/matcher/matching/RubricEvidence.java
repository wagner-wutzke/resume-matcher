package net.wowdev.ai.resume.matcher.matching;

public record RubricEvidence(
    RubricCriterionEvidence requiredSkills,
    RubricCriterionEvidence yearsOfExperience,
    RubricCriterionEvidence professionalExperience,
    RubricCriterionEvidence certifications) {}

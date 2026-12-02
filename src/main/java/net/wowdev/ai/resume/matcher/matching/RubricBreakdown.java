package net.wowdev.ai.resume.matcher.matching;

public record RubricBreakdown(
    RubricCriterionScore requiredSkills,
    RubricCriterionScore yearsOfExperience,
    RubricCriterionScore professionalExperience,
    RubricCriterionScore certifications) {}

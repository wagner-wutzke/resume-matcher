package net.wowdev.ai.resume.matcher.matching;

import java.math.BigDecimal;

public record RubricWeights(
    BigDecimal requiredSkills,
    BigDecimal yearsOfExperience,
    BigDecimal professionalExperience,
    BigDecimal certifications) {}

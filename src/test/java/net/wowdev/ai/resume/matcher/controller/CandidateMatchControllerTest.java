package net.wowdev.ai.resume.matcher.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchItemResponse;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchResponse;
import net.wowdev.ai.resume.matcher.dto.CandidateSummaryResponse;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchService;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchingUnavailableException;
import net.wowdev.ai.resume.matcher.matching.InvalidRubricWeightsException;
import net.wowdev.ai.resume.matcher.matching.RubricBreakdown;
import net.wowdev.ai.resume.matcher.matching.RubricCriterionScore;
import net.wowdev.ai.resume.matcher.service.JobOfferNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class CandidateMatchControllerTest {

  private final CandidateMatchService service = mock(CandidateMatchService.class);
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(new CandidateMatchController(service))
            .setControllerAdvice(new CandidateMatchExceptionHandler())
            .build();
  }

  @Test
  void returnsRankedMatchesForPosition() throws Exception {
    when(service.findMatches("position-1", null))
        .thenReturn(
            new CandidateMatchResponse(
                "position-1",
                List.of(
                    new CandidateMatchItemResponse(
                        1,
                        new BigDecimal("85.0"),
                        "good match",
                        rubricBreakdown(),
                        new CandidateSummaryResponse(
                            "candidate-1",
                            "Jane Doe",
                            "Engineer",
                            "Brazil",
                            "São Paulo",
                            "5 years"),
                        "Evidence: Java experience. Gaps: none established."))));

    mockMvc
        .perform(post("/api/job-offers/position-1/matches"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.positionId").value("position-1"))
        .andExpect(jsonPath("$.items[0].rank").value(1))
        .andExpect(jsonPath("$.items[0].matchPercentage").doesNotExist())
        .andExpect(jsonPath("$.items[0].weightedTotalScore").value(85.0))
        .andExpect(jsonPath("$.items[0].rubricBreakdown.requiredSkills.weight").value(40))
        .andExpect(jsonPath("$.items[0].rubricBreakdown.requiredSkills.rawScore").value(5))
        .andExpect(jsonPath("$.items[0].rubricBreakdown.requiredSkills.weightedScore").value(40.0))
        .andExpect(
            jsonPath("$.items[0].rubricBreakdown.requiredSkills.citation").value("skills: Java"))
        .andExpect(jsonPath("$.items[0].candidate.id").value("candidate-1"))
        .andExpect(jsonPath("$.items[0].candidate.email").doesNotExist())
        .andExpect(jsonPath("$.items[0].rubricBreakdown.domainExperience").doesNotExist())
        .andExpect(jsonPath("$.items[0].candidate.fullname").value("Jane Doe"))
        .andExpect(
            jsonPath("$.items[0].explanation")
                .value("Evidence: Java experience. Gaps: none established."));

    verify(service).findMatches("position-1", null);
  }

  @Test
  void returnsEmptySuccessfulResult() throws Exception {
    when(service.findMatches("position-1", null))
        .thenReturn(new CandidateMatchResponse("position-1", List.of()));

    mockMvc
        .perform(post("/api/job-offers/position-1/matches"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray())
        .andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void returnsGenericNotFoundForMissingPosition() throws Exception {
    when(service.findMatches("missing", null))
        .thenThrow(new JobOfferNotFoundException("sensitive-id"));

    mockMvc
        .perform(post("/api/job-offers/missing/matches"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("JOB_OFFER_NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("The job offer was not found."));
  }

  @Test
  void returnsGenericUnavailableResponseWithoutDependencyDetails() throws Exception {
    when(service.findMatches("position-1", null))
        .thenThrow(new CandidateMatchingUnavailableException(new IllegalStateException("secret")));

    mockMvc
        .perform(post("/api/job-offers/position-1/matches"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("CANDIDATE_MATCHING_UNAVAILABLE"))
        .andExpect(jsonPath("$.message").value("Candidate matching is temporarily unavailable."));
  }

  @Test
  void acceptsCustomWeightsAndPassesThemToService() throws Exception {
    when(service.findMatches(eq("position-1"), org.mockito.ArgumentMatchers.any()))
        .thenReturn(new CandidateMatchResponse("position-1", List.of()));

    mockMvc
        .perform(
            post("/api/job-offers/position-1/matches")
                .contentType("application/json")
                .content(
                    "{\"criterionWeights\":{\"requiredSkills\":40,"
                        + "\"yearsOfExperience\":15,\"professionalExperience\":30,"
                        + "\"certifications\":15}}"))
        .andExpect(status().isOk());

    verify(service)
        .findMatches(
            eq("position-1"),
            org.mockito.ArgumentMatchers.argThat(
                request -> request.criterionWeights().size() == 4));
  }

  @Test
  void returnsGenericBadRequestForInvalidWeights() throws Exception {
    when(service.findMatches(eq("position-1"), org.mockito.ArgumentMatchers.any()))
        .thenThrow(new InvalidRubricWeightsException());

    mockMvc
        .perform(
            post("/api/job-offers/position-1/matches")
                .contentType("application/json")
                .content("{\"criterionWeights\":{\"requiredSkills\":-1}}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_RUBRIC_WEIGHTS"))
        .andExpect(jsonPath("$.message").value("The supplied rubric weights are invalid."));
  }

  private RubricBreakdown rubricBreakdown() {
    return new RubricBreakdown(
        criterion("40", 5, "40.0", "skills: Java"),
        criterion("15", 4, "12.0", "yearsOfExperience: 8 years and 0 months"),
        criterion("30", 4, "24.0", "experience: built APIs"),
        criterion("15", 3, "9.0", "certifications: AWS Developer"));
  }

  private RubricCriterionScore criterion(
      String weight, int rawScore, String weightedScore, String citation) {
    return new RubricCriterionScore(
        new BigDecimal(weight), rawScore, new BigDecimal(weightedScore), citation);
  }
}

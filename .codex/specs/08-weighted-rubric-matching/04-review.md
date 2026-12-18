# Review: 08 — Structured Weighted Rubric Matching

- **Review outcome:** APPROVED
- **Review date:** 2026-12-02
- **Scope:** Requirements, design, implementation, tests, privacy behavior, and recruiter UI.

## Spec compliance

The implementation follows the four criteria and default weights in BR01–BR02. Optional
request-scoped weights are validated before retrieval and passed into prompt generation and typed
ranking. Application-calculated rubric scores are rounded half-up to one decimal and used for final
global ordering. Feature 08 supersedes Feature 05's match-percentage field and cutoff; neither a
separate match percentage nor score-based candidate filtering is implemented.

Chunk responses use Spring AI `ChatClient` typed structured output and map into the ranking model
without a separate response validator. Semantic constraints such as candidate coverage, score
bounds, weight consistency, citation rules, and arithmetic are specified in the prompt. Invalid
structured responses or worker failures fail the complete request. Match responses include weighted
scores and breakdowns while preserving the existing response envelope. The Matching Candidates list
displays only the weighted-score band label and color; numeric totals, citations, and explanations
remain available in candidate match details and use text rendering.

## Acceptance criteria coverage

| Criteria  | Evidence                                                                                                                                                                               |
|-----------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| AC01–AC02 | `RubricWeightsResolverTest`, controller/service tests, and `CandidateMatchWorkflowTest` cover defaults, custom weights, validation, and propagation.                                   |
| AC03–AC04 | `CandidateMatchPromptBuilderTest` and `CandidateMatchRankerTest` cover criterion instructions, typed chunk ranking, and worker behavior.                                                |
| AC05      | `RubricScoreCalculatorTest` covers per-criterion calculation, half-up rounding, totals, and invalid raw scores.                                                                        |
| AC06–AC07 | `CandidateMatchAggregatorTest` covers global ordering, tie-breaks, and result limits.                                                                                                      |
| AC08–AC09 | `CandidateMatchRankerTest` and `CandidateMatchServiceTest` cover typed chunk responses and failure without partial results.                                                              |
| AC10      | `CandidateMatchResponseMappingTest` and `CandidateMatchControllerTest` cover the API envelope, rubric fields, and sensitive-field exclusions.                                          |
| AC11–AC12 | `src/test/js/app.test.mjs` covers safe rendering and existing empty/error flows; controller tests cover controlled invalid-weight and unavailable responses.                           |
| AC13      | `CandidateMatchingPropertiesTest` covers the default, valid boundary values, overrides, and invalid startup configuration.                                                             |

## Identified gaps

No implementation or acceptance-criteria gaps were found. The initial frontmatter status mismatch
was resolved during the match-band classifier update; requirements and task status are now both
**Completed**.

## Readability and complexity

Weight resolution, score calculation, response validation, aggregation, and presentation are
separated into focused components. No material readability or complexity concerns were found.

## Verification

- Clean Maven test suite (`mvn -q clean test`): 239 passed, 0 failed.
- Frontend suite (`node --test src/test/js/app.test.mjs`): 47 passed.
- `mvn -q spotless:check`: passed.
- `git diff --check`: passed.

## Review outcome

**APPROVED.** The implemented behavior and automated coverage satisfy Feature 08.

## Match-band list re-review (2026-12-17)

The recruiter list shows band labels only, with colors derived from the weighted total using the
specified score ranges. The numeric weighted total remains available in candidate match details.
The frontend suite passes with explicit tests for boundary scores 0, 50, 51, 70, 71, 85, 86, and
100; labels and colors match the specification, and the list text contains no numeric score or
percentage. Review outcome: **APPROVED**.

## Shared match-band classifier re-review (2026-12-18)

The API now returns the lowercase `matchBand` derived from the exact unrounded weighted total, and
the UI consumes that field for its label and color. `MatchBandTest` verifies fractional boundary
values and invalid totals; response mapping tests verify the serialized band. The focused API and
evaluation tests pass, with 100% line coverage for `MatchBand` and `CandidateMatchItemResponse`.
Spotless and `git diff --check` pass. The re-review is **APPROVED**; two broader application
integration checks need a running local MongoDB and are documented in the evaluation review.

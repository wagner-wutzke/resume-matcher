# Implementation Tasks: Structured Weighted Rubric Matching

- **Status:** [ ] Ready for Implementation | [ ] In Progress | [ ] Review | [x] Completed
- **Reference:** `01-requirements.md`, `02-design.md`

Implement one task per execution. Each task includes focused tests for its acceptance criteria.

## Phase 1: Matching Configuration and Request Weights

- [x] **Task 1.1 — Configure the minimum match percentage:** Add
  `candidate.matching.minimum-match-percentage` to `application.yaml` with default `60`; bind and
  validate integer values from 0 through 100 in `CandidateMatchingProperties`; make the aggregator
  use the property instead of a constant. Test defaults, valid boundary/override values, invalid
  values, and inclusive cutoff behavior (**AC07, AC13**).
- [x] **Task 1.2 — Add request-scoped rubric weights:** Add an optional match request DTO containing
  exactly the four criterion weights. Preserve empty-body clients. Implement immutable effective
  weight resolution using the configurable `application.yaml` defaults `35/15/30/20`; validate
  supplied keys, numeric values, and exact 100% sum without normalization. Test defaults, configured
  overrides, valid custom values, and malformed values
  (**AC01–AC02**).
- [x] **Task 1.3 — Accept and validate weights at the endpoint:** Extend the match controller and
  service to accept the optional body and resolve weights after position lookup but before
  retrieval. Return a scoped, controlled client error for invalid weights. Test empty body,
  accepted weights, invalid weights, and that invalid weights trigger no retrieval
  (**AC02, AC12**).

## Phase 2: Prompt, Rubric Validation, and Calculation

- [x] **Task 2.1 — Supply rubric context to the prompt:** Pass the selected effective weights and
  existing structured position/candidate fields into the prompt builder. Update
  `rank-candidates.st` to request exactly four independent criteria, evidence citations, score
  percentages, and the specified JSON schema without local rank. Test prompt serialization and
  privacy exclusions (**AC03–AC04, AC08**).
- [x] **Task 2.2 — Model rubric values and calculate authoritative scores:** Add typed rubric
  breakdown/result models and calculation logic for one-decimal half-up criterion scores and total.
  Test score bounds, rounding, and totals from each criterion (**AC05**).
- [x] **Task 2.3 — Deserialize structured chunk rubric responses:** Use Spring AI `ChatClient` with
  typed structured output for the required `items` response and map each item to the ranking model
  without a separate response validator. Exercise typed deserialization, parallel chunk ordering,
  worker cancellation, and failure without partial results (**AC03–AC05, AC08–AC09**).

## Phase 3: Global Ranking and API Contract

- [x] **Task 3.1 — Aggregate the global rubric ranking:** Replace normalized chunk-local ranks with
  weighted-total sorting and required tie-breaks, applying the configured percentage cutoff,
  assigning contiguous final ranks, and then applying `max-results`. Test cross-chunk ordering,
  tie-breaks, cutoff boundaries, retrieval/rank independence, and result limiting (**AC06–AC07**).
- [x] **Task 3.2 — Return the weighted evaluation:** Extend ranked result and response DTO mapping with
  `weightedTotalScore` and the four criterion breakdowns while preserving existing fields and
  response envelope. Test JSON serialization and that prohibited candidate/provider data is absent
  (**AC10**).

## Phase 4: Recruiter Presentation and Integration

- [x] **Task 4.1 — Display weighted scores and criterion evidence:** Update the matching results and
  candidate match-details views to show weighted total, match percentage, all criterion weights,
  raw scores, weighted scores, citations, and explanation. Use safe text rendering and preserve
  existing empty/error/navigation behavior. Add focused frontend tests (**AC11–AC12**).
- [x] **Task 4.2 — Verify end-to-end rubric matching behavior:** Add or update focused integration
  tests across request parsing, prompt inputs, chunk validation, aggregation, response mapping, and
  empty/error outcomes. Confirm acceptance criteria have test coverage and run the relevant Maven
  test suite (**AC01–AC13**).

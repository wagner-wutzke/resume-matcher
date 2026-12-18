# Implementation Tasks: Structured Weighted Rubric Matching

- **Status:** [ ] Ready for Implementation | [ ] In Progress | [ ] Review | [x] Completed
- **Reference:** `01-requirements.md`, `02-design.md`

Implement one task per execution. Each task includes focused tests for its acceptance criteria.

## Phase 1: Matching Configuration and Request Weights

- [x] **Task 1.1 — Configure the minimum match percentage (superseded):** The initial implementation
  added a cutoff; Task 1.5 removes it in favor of weighted-total-only scoring and display.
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
- [x] **Task 1.4 — Configure ranking sampling options:** Add validated temperature, top-p, and
  optional seed settings; apply them to each `rankChunk` model call and document defaults and
  bounds (**FR08**).
- [x] **Task 1.5 — Remove the separate match percentage:** Remove the model field, cutoff setting,
  response field, and details display. Use `weightedTotalScore` for ordering and derive the
  matching-list band label and color from it.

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
  weighted-total sorting and required tie-breaks, assigning contiguous final ranks, and then
  applying `max-results`. Test cross-chunk ordering, tie-breaks, retrieval/rank independence, and
  result limiting (**AC06–AC07**).
- [x] **Task 3.2 — Return the weighted evaluation:** Extend ranked result and response DTO mapping with
  `weightedTotalScore` and the four criterion breakdowns while preserving the other response fields and
  response envelope. Test JSON serialization and that prohibited candidate/provider data is absent
  (**AC10**).

## Phase 4: Recruiter Presentation and Integration

- [x] **Task 4.1 — Display match bands and rubric evidence:** Show only the weighted-score band label
  and its color in the matching candidates list; do not show its numeric score there. In candidate
  match details, show weighted total, all criterion weights, raw scores, weighted scores, citations,
  and explanation. Use safe text rendering and preserve existing empty/error/navigation behavior.
  Add focused frontend tests for score boundaries, labels, colors, and omission (**AC07, AC11–AC12**).
- [x] **Task 4.2 — Verify end-to-end rubric matching behavior:** Add or update focused integration
  tests across request parsing, prompt inputs, chunk validation, aggregation, response mapping, and
  empty/error outcomes. Confirm acceptance criteria have test coverage and run the relevant Maven
  test suite (**AC01–AC13**).

- [x] **Task 4.3 — Share the weighted-total band classifier:** Add the derived lowercase `matchBand`
  field to each API match item, calculate it from the unrounded weighted total using BR06, and have
  the browser use the returned value for its existing label/color presentation. Test fractional
  threshold boundaries, serialization, and invalid totals (**AC07, AC10–AC11**).

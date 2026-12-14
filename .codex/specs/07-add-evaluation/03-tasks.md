# Task List: Add Evaluation

- **Status:** [ ] Draft | [ ] Ready | [x] Active | [ ] Paused | [ ] Completed
- **Target Agent:** @engineer
- **Validation Agent:** @reviewer
- **References:** `01-requirements.md`, `02-design.md`

## Phase 1: Inputs and Metrics

- [x] **Task 1.1 — Validate golden labels and candidate fixtures:** Implement strict loading and
  validation for the current golden JSON and the documented `candidates` fixture schema. Reject
  missing fields, duplicate job/candidate/fixture IDs, invalid score ranges/types, missing evidence,
  and unresolved candidate joins before external calls. Add focused unit tests. Do not add
  historical labels or a committed candidate fixture corpus without user-provided or approved data
  (**FR01, AC01, BR05–BR06**).
- [x] **Task 1.2 — Implement Recall@20 and NDCG@5:** Add pure metric functions using the fixed
  relevant label categories, normalized gain, cutoffs, judged-candidate handling, not-applicable outcomes, and
  macro aggregation. Cover boundary cases with unit tests (**FR02–FR03, AC02–AC04, NFR02**).
- [x] **Task 1.3 — Validate evaluation settings and opt-in profile:** Add isolated evaluation
  settings, mode selection, resource-name guards, and Maven invocation configuration. Verify the
  default build does not run the live evaluation and the evaluation resources cannot target
  production (**FR06, AC08, NFR04**).

## Phase 2: Evaluation Stages

- [x] **Task 2.1 — Implement isolated retrieval evaluation:** Seed and query only the dedicated
  evaluation Qdrant collection using fixture candidates and the production semantic retriever.
  Map results internally to golden join keys, calculate Recall@20, and clean up the evaluation
  resource. Test hit/miss, empty relevant set, empty results, dependency failure, and cleanup
  (**FR02, AC02–AC03, BR07**).
- [x] **Task 2.2 — Implement ranking evaluation:** Pass the judged candidate pool, plus unjudged
  retrieved fixtures in full mode, through the production ranker and aggregator. Validate output
  before NDCG calculation and keep unjudged candidates out of the metric. Test ordering, malformed
  output, failure, and deterministic
  orchestration (**FR03, AC04**).
- [x] **Task 2.3 — Implement Spring AI explanation evaluation:** Evaluate each generated explanation
  with `RelevancyEvaluator` using the position as query and candidate evidence as supporting
  context. Aggregate native pass values separately. Test request construction, outcomes, and
  service failures without live model calls (**FR04, AC05–AC06, NFR05**).
- [x] **Task 2.4 — Implement numeric score accuracy and discrepancy diagnostics:** Compare returned
  scores to same-job golden scores, derive the four `matchingLabel` bands, calculate per-job and
  macro MAE/RMSE, and use Spring Evaluator outcomes as separate diagnostic counts. Exclude unjudged
  results and test invalid scores and evaluator failures (**FR04a, AC05a, BR04a–BR04c**).

## Phase 3: Reporting and End-to-End Verification

- [x] **Task 3.1 — Implement privacy-safe JSON reporting and run status:** Write configured JSON
  reports with metadata, aggregates, per-case stage status, not-applicable reasons, sanitized 
  failure
  categories, and correct completion status. Test write failures and prove report/log output omits
  emails, content, prompts, model responses, vectors, and credentials.
  Verify output path derivation, matching data, styling, escaping, and failures in either format
  (**FR05, AC07, BR08–BR09**).
- [x] **Task 3.2 — Extend privacy-safe reports for score accuracy:** Add aggregate/per-job MAE,
  RMSE, coverage counts, category summaries, and bounded evaluator diagnostic counts to matching
  JSON and HTML reports. Verify content privacy in both formats (**FR05, AC07**).
- [x] **Task 3.2a — Implement privacy-safe HTML reporting and run status:**
  report beside the configured JSON report, with the same report data presented in table format, an
  equivalent privacy boundary, escaped dynamic text, and simple professional CSS. The document
  must include General information, Recall@20, NDCG@5, Match Score Accuracy, and Generated
  Explanation Evaluation sections.
  Verify HTML independently omits representative private fixture values for candidate identity,
  position content, evidence, prompts, explanations, model/evaluator responses, vectors, and
  credentials.
- [x] **Task 3.3 — Integrate evaluation modes and cleanup:** Wire `retrieval`, `ranking`,
  `explanation`, and `all` modes; ensure full-mode ranking is conditional on retrieved judged
  candidates. Add a Failsafe integration-test entry point, and test stage independence, empty
  retrieval semantics, failure behavior, cleanup, and production isolation (**AC02–AC08,
  NFR04–NFR05**).
- [ ] **Task 3.4 — Verify requirements and record review:** Run focused evaluation tests, the
  standard build and formatting checks. Map each acceptance criterion to test evidence, record
  unresolved live-data/provider prerequisites in `04-review.md`, and update statuses only when
  criteria are met (**all ACs**).

## Execution Rule

Complete and verify one task before starting the next. Do not mark a task complete until its
implementation and corresponding tests satisfy the listed requirements. Live evaluation is not
considered verified until the user supplies or approves the isolated candidate fixture corpus and
all required golden candidate joins resolve to fixture records.

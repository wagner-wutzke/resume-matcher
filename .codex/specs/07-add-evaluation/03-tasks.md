# Task List: Add Evaluation

- **Status:** [ ] Draft | [ ] Ready | [ ] Active | [ ] Paused | [x] Completed
- **Target Agent:** @engineer
- **Validation Agent:** @reviewer
- **References:** `01-requirements.md`, `02-design.md`

## Phase 1: Inputs and Metrics

- [x] **Task 1.1 — Validate golden labels and candidate fixtures:** Implement strict loading and
  validation for the current golden JSON and the documented `candidates` fixture schema, including
  the bundled default corpus. Reject
  missing fields, duplicate job/candidate/fixture IDs, invalid label values/types, missing evidence,
  and unresolved candidate joins before external calls. Add focused unit tests. Do not add
  historical labels or a committed candidate fixture corpus without user-provided or approved data
  (**FR01, AC01, BR05–BR06**).
- [x] **Task 1.2 — Implement Recall@20 and NDCG@5:** Add pure metric functions using the fixed
  low/good/strong relevant bands, four ordinal relevance grades with exponential gain, cutoffs,
  judged-candidate handling, not-applicable outcomes, and macro aggregation. Cover boundary cases
  with unit tests (**FR02–FR03, AC02–AC04, NFR02**).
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
- [x] **Task 2.4 — Remove invalid score comparisons:** Removed score comparisons against recruiter
  relevance scores and the score discrepancy evaluator. Returned score bands are descriptive
  counts only.
  Accuracy metrics await criterion-level gold labels (**FR04a, AC05a**).

## Phase 3: Reporting and End-to-End Verification

- [x] **Task 3.1 — Implement privacy-safe JSON reporting and run status:** Write configured JSON
  reports with metadata, aggregates, per-case stage status, not-applicable reasons, sanitized
  failure
  categories, and correct completion status. Test write failures and prove report/log output omits
  emails, full profile content, prompts, model responses, vectors, and credentials; citation text
  is retained only in the rubric records as explicitly specified.
  Verify output path derivation, matching data, styling, escaping, and failures in either format
  (**FR05, AC07, BR08–BR09**).
- [x] **Task 3.2 — Remove invalid score accuracy reporting:** Removed score comparison evaluator
  outcomes from JSON/HTML; JSON and HTML include descriptive score-band counts and rubric details
  without treating the rubric outputs as accuracy metrics.
- [x] **Task 3.2a — Implement privacy-safe HTML reporting and run status:**
  report beside the configured JSON report, with the same report data presented in table format, an
  equivalent privacy boundary, escaped dynamic text, and simple professional CSS. The document
  must include General information, Recall@20, NDCG@5, descriptive Score Band Distribution, and
  Generated Explanation Evaluation sections.
  Verify HTML independently includes citations with escaping and omits candidate identity, position
  content, full profiles, prompts, explanations, model/evaluator responses, vectors, and credentials.
- [x] **Task 3.3 — Integrate evaluation modes and cleanup:** Wire `retrieval`, `ranking`,
  `explanation`, and `all` modes; ensure full-mode ranking is conditional on retrieved judged
  candidates. Explanation mode runs ranking as an upstream explanation generator but reports only
  explanation evaluation. Add a Failsafe integration-test entry point, and test mode selection,
  empty retrieval semantics, failure behavior, cleanup, and production isolation (**AC02–AC08,
  NFR04–NFR05**).
- [x] **Task 3.4 — Verify requirements and record review:** Ran focused evaluation tests, the
  standard build and formatting checks. Map each acceptance criterion to test evidence, record
  remaining evaluation limitations in `04-review.md`, and update statuses only when
  criteria are met (**all ACs**). The live evaluation profile completed successfully with the
  configured model and Qdrant services; fixture provenance remains a review limitation.

- [x] **Task 3.5 — Count every match band as retrieval-relevant:** Include low, good, and strong
  match labels in Recall@20 while leaving `no match` outside the relevant set. Keep the existing
  four-grade NDCG mapping. Test low-band hits, recall denominator, and the no-match-only case
  (**BR01–BR03, FR02–FR03, AC02–AC04**).

- [x] **Task 3.6 — Document explanation-mode dependency:** State that modes select reported metrics,
  while explanation mode runs ranking to produce explanations and omits ranking metrics from its
  report. Confirm the existing harness test verifies the ranker and evaluator calls and the absent
  NDCG result (**BR04, AC05**).

- [x] **Task 3.7 — Retain rubric details in evaluation reports:** Add per-candidate weighted totals,
  all four criterion values, and citations to the report model, with stable per-job opaque aliases.
  Render the same fields in JSON and escaped HTML; test citation inclusion, escaping, aliasing, and
  exclusion of candidate names, emails, and source IDs (**FR05, AC07, BR08, NFR01**).

- [x] **Task 3.8 — Store recruiter labels as explicit match bands:** Replace numeric
  `relevanceScore` fields in the golden-set schema with exact `relevanceBand` strings for the four
  supported labels. Validate them strictly, map them directly to grades 0–3 for NDCG and all but
  `no match` to retrieval relevance, migrate bundled labels according to the existing documented
  score-to-band boundaries, and update tests, specs, and README. Verify unknown/missing labels fail
  validation and every band maps to the intended retrieval/NDCG behavior (**FR01–FR03, BR01–BR05,
  AC01–AC04, AC09**).

- [x] **Task 3.9 — Improve HTML evaluation table layout:** Constrain the Evidence citation column
  to at most 25% of the Candidate Rubric Details table, assign explicit widths to every rubric
  column, and define widths for the Case results columns. Keep long values wrapped and preserve
  horizontal scrolling on narrow viewports. Add renderer tests for the table classes and column
  definitions (**AC07, NFR01**).

- [x] **Task 3.10 — Measure match-band accuracy per ranking case:** Add a shared weighted-total
  match-band classifier and expose its result to the matching UI, calculate exact band accuracy,
  coverage, unjudged/not-returned counts, four-by-four confusion matrix, per-band precision/recall/F1,
  and macro accuracy in ranking/all evaluation modes. Add threshold, metric, failure, mode, report,
  privacy, JSON, and HTML tests; update README and evaluation specs (**FR03a, AC04a, NFR02a**).

## Execution Rule

Complete and verify one task before starting the next. Do not mark a task complete until its
implementation and corresponding tests satisfy the listed requirements. Live evaluation is not
considered verified until the user supplies or approves the isolated candidate fixture corpus and
all required golden candidate joins resolve to fixture records.

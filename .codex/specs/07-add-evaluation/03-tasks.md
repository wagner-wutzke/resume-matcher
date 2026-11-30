# Task List: Add Evaluation

- **Status:** [ ] Draft | [ ] Ready | [ ] Active | [ ] Paused | [x] Completed
- **Target Agent:** @engineer
- **Validation Agent:** @reviewer
- **References:** `01-requirements.md`, `02-design.md`

## Phase 1: Benchmark, Configuration, and Metrics

- [x] **Task 1.1 — Define evaluation benchmark models and loader:** Add versioned benchmark DTOs,
  resource/file loading, and structural validation for IDs, references, splits, grades, and
  relevance threshold. Add a small synthetic benchmark and focused tests for valid and invalid
  inputs. Do not include real personal data (**FR01, AC07, NFR01**).
- [x] **Task 1.2 — Add evaluation settings and validation:** Define isolated evaluation mode, split,
  dataset, cutoffs, relevance threshold, report destination, and Qdrant collection settings with
  design defaults. Reject invalid values and prevent equality with the configured production
  collection. Test defaults, overrides, invalid values, and production setting isolation
  (**FR07, AC07, AC10**).
- [x] **Task 1.3 — Implement offline metric calculations:** Add independently testable Recall@K,
  graded NDCG@K, Precision@K, macro aggregation, and not-applicable outcomes as defined in the
  design. Ensure metrics depend on IDs, rank order, and labels only, never match percentages.
  Cover cutoffs, short/empty result lists, zero ideal DCG, and no relevant corpus candidates
  (**BR03–BR06, FR03–FR05, AC02–AC06, NFR03**).

## Phase 2: Evaluation Runner and Reporting

- [x] **Task 2.1 — Implement ranking-only evaluation:** Select benchmark cases by split and send
  each fixed ranking pool through the existing ranker and aggregator. Produce NDCG@K and
  Precision@K from human labels, record safe per-case failures, and continue independent cases.
  Unit-test orchestration with deterministic adapters and prove percentage independence
  (**FR02, FR04, FR07, AC01, AC03, AC05, AC08**).
- [ ] **Task 2.2 — Implement safe evaluation reports:** Serialize run metadata, aggregate and
  per-case metrics, not-applicable reasons, bounded error categories, and run status to the
  configured JSON file. Verify report output failure behavior and assert no candidate/position
  content, prompt, model response, vector, or credentials are included (**FR06, BR09–BR11, AC08–AC09**).
- [x] **Task 2.3 — Add opt-in Maven evaluation profile:** Add a dedicated profile that runs live
  evaluation only when explicitly invoked, and prove the default Maven lifecycle does not run
  it or require its external services. Provide required external settings and ensure the
  evaluation Qdrant collection cannot equal the production collection (**FR02, FR07–FR08, AC01,
  AC07, AC10**).

## Phase 3: Retrieval and Full-Pipeline Evaluation

- [x] **Task 3.1 — Implement isolated Qdrant benchmark retrieval:** Prepare the selected synthetic
  corpus in the dedicated evaluation collection, execute the production semantic retriever,
  map results to benchmark-local IDs, calculate Recall@K, and clean up only the evaluation
  collection in all outcomes. Add tests for isolation, empty retrieval, failure, cleanup, and
  retrieval cutoff (**FR03, BR03, BR08, AC02, AC06, AC10**).
- [x] **Task 3.2 — Implement full-pipeline evaluation:** Compose isolated retrieval with the
  production ranker and aggregator. Report retrieval and conditional ranking measures separately;
  do not rank missed candidates or treat empty retrieval as failure. Add deterministic integration
  tests for candidate flow, conditional ideal ranking, and independent stage failures
  (**FR05, AC04, AC08, NFR04**).

## Phase 4: Acceptance Verification and Review

- [x] **Task 4.1 — Verify requirements and quality:** Map every acceptance criterion to automated
  tests, run the standard test/build/format checks, and verify the opt-in Maven invocation and
  privacy boundaries. Resolve any failures (**all ACs, NFR01–NFR06**).
- [x] **Task 4.2 — Reviewer report and completion status:** Record spec compliance, acceptance
  criteria coverage, gaps, and improvement suggestions in `04-review.md`. Update task and feature
  statuses only after the review finds no unresolved gaps (**all ACs**).

## Execution Rule

Complete and verify one task before starting the next. Do not mark a task complete until its
implementation and corresponding tests satisfy the listed requirements.

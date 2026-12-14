# Review Report: Add Evaluation

- **Review status:** APPROVED; live evaluation completed
- **Reviewer:** @reviewer
- **Date:** 2026-12-14
- **References:** `01-requirements.md`, `02-design.md`, `03-tasks.md`

## Spec Compliance

The evaluation harness and adapters are test-scoped. Maven Failsafe wiring is limited to the
opt-in `evaluation` profile. Deterministic tests cover isolated Qdrant orchestration, fixture-backed
candidate data, guarded resource names, and privacy-safe reports. The Failsafe entry point validates
the dataset and fixture joins before starting Spring, so invalid inputs do not initialize MongoDB,
Qdrant, or the chat model. Its eventual live context disables prompt, completion, vector response,
tool-content, and provider-error observations. The production ranking prompt, pool cap, and seed
have been restored to their pre-evaluation values. Semantic retrieval logging now records only that
the search started, not its query content.

The user approved the 11 fixture records and supplied the missing fixture update. The fixture file
has the documented `candidates` root key, 11 records, non-empty unique `candidateId` values, and
unique fixture join keys. All 15 golden labels resolve to fixture records, including the two
previously unresolved references. The golden file has no duplicate candidate labels. The user
approved the fixture data for evaluation; the resulting report contains no candidate emails or
profile content.

## Acceptance Criteria Coverage

| Criterion | Coverage | Evidence |
|-----------|----------|----------|
| AC01      | Validation tests pass; all golden labels resolve to the approved fixture corpus. | `GoldenSetLoaderTest`, `CandidateFixtureLoaderTest`, `EvaluationHarnessTest`, live profile preflight |
| AC02      | Unit covered. | `EvaluationMetricCalculatorTest`, `RetrievalEvaluationRunnerTest` |
| AC03      | Unit covered. | `EvaluationMetricCalculatorTest`, `RetrievalEvaluationRunnerTest` |
| AC04      | Unit covered, including conditional pools and empty retrieval. | `EvaluationMetricCalculatorTest`, `RankingEvaluationRunnerTest`, `EvaluationHarnessTest` |
| AC05      | Unit covered. | `ExplanationEvaluationRunnerTest` |
| AC06      | Unit covered. | `ExplanationEvaluationRunnerTest`, `EvaluationHarnessTest` |
| AC07      | Unit covered. | `EvaluationReportWriterTest`, `EvaluationHarnessTest` |
| AC08      | Default build and isolation checks pass; opt-in full evaluation completed with all three cases passing. | `SpaApplicationTest`, `CandidateMatchingEvaluationIT`, `EvaluationVectorStoreManagerTest`, `mvn -Pevaluation verify` |
| AC09      | Documented. | JSON schema example in `01-requirements.md` |

## Verification

Verified 2026-12-14 after fixture update:

- `mvn -Dtest='*Evaluation*Test,*GoldenSetLoaderTest,*CandidateFixtureLoaderTest,CandidateMatchLoggingTest' test` — passed; 75 tests, zero failures or errors.
- `mvn -Dtest='EvaluationPropertiesTest,EvaluationReportWriterTest' test` — passed; 13 tests, zero failures or errors.
- `mvn verify` — passed; 304 tests, zero failures or errors.
- `mvn spotless:check` — passed repository-wide after formatting affected Java files.
- Input audit — the golden dataset has 3 cases and 15 labels, with no duplicate labels; all 11
  fixtures have unique join keys and candidate IDs, and all 15 labels resolve.
- `mvn -Pevaluation verify` — passed; all 304 Surefire tests and the Failsafe evaluation test
  passed. The live run completed all 3 cases with 0 failed and 0 not-applicable cases. Aggregate
  metrics: Recall@20 1.0 (3 observations), NDCG@5 0.9948 (3 observations), and explanation pass
  rate 1.0 (15 observations). The report is at `target/evaluation/evaluation-report.json`.
- The temporary Qdrant collection lifecycle completed without a cleanup failure. The run logged
  the client compatibility warning for Java client 1.18.0 and server 1.20.2; despite that warning,
  collection setup, retrieval, and cleanup succeeded. Align the versions in a future maintenance
  change to remove the warning.
- The generated report includes aggregate values, case IDs, statuses, and stage counts; it omits
  candidate emails and profile content.

## Resolved Review Findings

1. The evaluation does not use MongoDB; the design now describes in-memory fixture resolution and guards only the temporary Qdrant collection.
2. Case status now fails when any selected stage fails; otherwise completed and not-applicable stages count as a completed case. A run-level cleanup failure overrides the run status to `FAILED`.
3. Stale duplicate-label statements were removed from the requirements/design. The current golden file has no duplicate labels.
4. Out-of-scope production ranking changes were reverted. Semantic-query content was removed from the production log statement.
5. An opt-in run found `EvaluationResourceLoader` missing from Spring wiring; it is now a
   test-scoped component. Preflight was moved before Spring startup, and report destinations are
   now checked without creating or truncating files.
6. Updated fixture joins now resolve all 15 golden labels. The full opt-in run completed retrieval,
   ranking, explanation evaluation, and temporary collection cleanup with no failed cases.

## Improvement Suggestion

Align the Qdrant Java client and server versions to remove the compatibility warning. The current
live evaluation completed successfully with the existing versions, including collection cleanup.

## Reviewer Decision

**APPROVED.** All acceptance criteria have test evidence, the default build and formatting checks
pass, all golden labels resolve, and the live evaluation completed successfully. The Qdrant version
warning is recorded as a non-blocking maintenance suggestion.

# Review Report: Add Evaluation

- **Review status:** Needs follow-up; feature is not complete
- **Reviewer:** @reviewer
- **Date:** 2026-11-29
- **References:** `01-requirements.md`, `02-design.md`, `03-tasks.md`

## Spec Compliance

The implementation covers the benchmark loader and validation, isolated evaluation settings,
Recall@K/NDCG@K/Precision@K calculation, macro aggregation, ranking-only/retrieval/full runners,
privacy-safe JSON output, and opt-in Maven profile. The full-pipeline case report now labels its
ranking population as `RETRIEVED_CANDIDATE_POOL`; ranking-only cases label it
`FIXED_BENCHMARK_POOL`. This makes the conditional ranking scope explicit as required by AC04.

No evaluation components load unless `evaluation.profile.active=true`. Retrieval setup uses the
evaluation collection and guards against its name matching the configured production collection.

## Acceptance Criteria Coverage

| Criterion | Coverage                                  | Evidence                                                                                                        |
|-----------|-------------------------------------------|-----------------------------------------------------------------------------------------------------------------|
| AC01      | Implemented; live invocation not verified | `EvaluationExecutorTest`, `EvaluationPropertiesTest`, `CandidateMatchingEvaluationIT`                           |
| AC02      | Implemented                               | `EvaluationMetricCalculatorTest`, `RetrievalEvaluationRunnerTest`                                               |
| AC03      | Implemented                               | `EvaluationMetricCalculatorTest`, `RankingEvaluationRunnerTest`                                                 |
| AC04      | Implemented                               | `FullPipelineEvaluationRunnerTest`; per-case report includes ranking population                                 |
| AC05      | Implemented                               | `EvaluationMetricCalculatorTest`, `RankingEvaluationRunnerTest`                                                 |
| AC06      | Implemented                               | `EvaluationMetricCalculatorTest`, `RetrievalEvaluationRunnerTest`                                               |
| AC07      | Implemented                               | `EvaluationBenchmarkLoaderTest`, `EvaluationPropertiesTest`, `EvaluationExecutorTest`                           |
| AC08      | Implemented                               | `EvaluationExecutorTest`, `FullPipelineEvaluationRunnerTest`, `EvaluationReportFactoryTest`                     |
| AC09      | Implemented in unit coverage              | `EvaluationReportWriterTest`                                                                                    |
| AC10      | Partially verified                        | Conditional components and default Maven lifecycle configuration; complete default build has unrelated failures |

## Verification

- `mvn spotless:check` — passed.
- Focused evaluation tests — 74 passed, 0 failures/errors. The repository's
  `ObservabilityConfigurationFilterTest` has a pre-existing compile error because its referenced
  `ObservabilityConfiguration` class is absent, so that single file was temporarily excluded for
  this run and restored immediately afterward.
- Default `mvn verify` — not clean: 291 tests ran, with 7 failures and 4 errors in existing dotenv,
  Mongo configuration, observability, OTLP, SPA, and logging tests. Evaluation tests passed within
  the same run. These failures are outside the evaluation package and are not changed here.
- `mvn -Pevaluation verify` — not run because the live profile requires valid model-provider
  credentials and a reachable configured Qdrant service. The deterministic tests do not verify the
  live provider integration.

## Gaps and Follow-up

1. Run the live evaluation profile in an environment with provider credentials and an isolated,
   reachable Qdrant service; confirm it writes a report with `COMPLETED` status and cleans up the
   evaluation collection.
2. Resolve the pre-existing default-build failures, then rerun the full standard build to verify
   AC10 and repository-wide quality gates without excluding files or tests.

## Reviewer Decision

The evaluation-specific unit tests and formatting checks pass, and the identified report-scope gap
was corrected. The feature remains **In Implementation** because the live integration and clean
repository-wide build are not verified. Do not mark Phase 4 or the feature complete until follow-up
verification succeeds.

# Review Report: Add Evaluation

- **Review status:** IMPLEMENTED; full verification blocked by unrelated existing test failure
- **Reviewer:** @reviewer
- **Date:** 2026-12-14
- **References:** `01-requirements.md`, `02-design.md`, `03-tasks.md`

## Changes Reviewed

Numeric match-score evaluation now compares returned weighted scores against same-job golden
`relevanceScore` values. MAE and RMSE are calculated per job and macro-averaged. Unjudged returned
candidates are reported in coverage counts and excluded from numeric and nDCG metrics. The returned
score derives `matchingLabel` using inclusive bands: 0–50 `no match`, 51–70 `low match`, 71–85
`good match`, and 86–100 `strong match`.

Spring `Evaluator` is used for a separate score discrepancy judgment in ranking/explanation modes.
Its pass, flag, and failure counts are reported without candidate identifiers or free-form feedback.
The existing explanation relevancy evaluation remains independent. The golden JSON was not changed;
all labels are derived from the existing numeric `relevanceScore` field.

## Verification

- `mvn -q -Dtest='*Evaluation*Test,*GoldenSetLoaderTest,*CandidateFixtureLoaderTest' test` — passed.
- `mvn -q spotless:check` — passed.
- `git diff --check` — passed.
- `mvn -q verify` — blocked by `SpaApplicationTest.exposesHealthAndProbeGroupsWithoutExposingDiagnosticEndpoints`, which expected HTTP 404 and received 200. This test is outside the evaluation changes.
- The live `evaluation` profile was not run for this change; score-evaluator behavior has deterministic unit coverage, but the additional live model call and report values remain unverified.

## Remaining Work

- Add tests asserting score-evaluator failures do not affect ranking status and score metrics remain available.
- Add report assertions for explicit per-case RMSE presentation and score-point rounding.
- Re-run full `mvn verify` after the unrelated actuator test failure is resolved.
- Run the opt-in evaluation profile to verify the score evaluator against the configured provider and isolated Qdrant setup.

## Review Decision

Implementation is present, but feature review remains **pending** until remaining work and full
verification are complete.

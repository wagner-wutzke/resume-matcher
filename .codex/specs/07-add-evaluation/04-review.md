# Review Report: Add Evaluation

- **Review status:** IMPLEMENTED; automated verification passed
- **Date:** 2026-12-17
- **References:** `01-requirements.md`, `02-design.md`, `03-tasks.md`

## Changes Reviewed

NDCG maps the four recruiter relevance bands to ordinal grades 0–3 and uses gain `2^grade - 1`.
The runner no longer computes MAE/RMSE against recruiter overall relevance or calls a score
comparison evaluator. Those metrics and evaluator results were removed from the JSON report model
and HTML report. Reports show weighted-score band counts only as descriptive per-case distributions.

Recruiter relevance labels remain the reference for retrieval and ranking. Rubric score accuracy is
not reported until human raw-score judgments exist for all four criteria.

## Verification

- Focused evaluation tests and loaders: `./mvnw -q -Dtest='*Evaluation*Test,*GoldenSetLoaderTest,*CandidateFixtureLoaderTest' test` — passed.
- Full project lifecycle: `./mvnw -q verify` — passed.
- Formatting: `./mvnw -q spotless:check` — passed.
- Diff whitespace validation: `git diff --check` — passed.
- The full verification run emitted OTLP export warnings because no collector was listening; the
  integration tests and Maven lifecycle still passed.
- The live `evaluation` profile was not run. It requires configured model credentials, reachable
  Qdrant, and resolved approved fixture joins.

## Acceptance Coverage

- **AC01–AC03:** Existing loader, fixture, and retrieval tests validate data and Recall@20 behavior.
- **AC04:** Metric tests cover ordinal-grade nDCG, ideal ordering, lower ordering, and cutoff behavior.
- **AC05–AC06:** Explanation evaluator tests cover input construction and bounded outcomes.
- **AC05a:** Ranking/report tests assert score-band summaries only; no score error or discrepancy
  evaluator is produced from overall relevance labels.
- **AC07–AC08:** Report and evaluation harness tests cover privacy, statuses, output, and isolation.

## Remaining Limitations

The live model/Qdrant evaluation has not been run. Criterion-level gold labels are not present, so
rubric numeric accuracy is intentionally not measured.

# Review Report: Add Evaluation

- **Review status:** APPROVED; automated verification passed
- **Date:** 2026-12-17
- **References:** `01-requirements.md`, `02-design.md`, `03-tasks.md`

## Changes Reviewed

NDCG maps the four recruiter relevance bands to ordinal grades 0–3 and uses gain `2^grade - 1`.
The runner does not compare rubric totals against recruiter overall relevance or call a score
comparison evaluator. Score comparison results are absent from the JSON report model and HTML
report. Reports include per-candidate rubric details and weighted-score band counts as descriptive
per-case distributions; neither is treated as an accuracy metric.

Recruiter relevance labels remain the reference for retrieval and ranking. Rubric score accuracy is
not reported until human raw-score judgments exist for all four criteria.

## Verification

- Full unit suite: `./mvnw -q test` — passed (323 tests).
- Evaluation profile: `./mvnw -q -Pevaluation -Dit.test=CandidateMatchingEvaluationIT verify` — passed (one live integration test).
- Formatting: `./mvnw -q spotless:check` — passed.
- Diff whitespace validation: `git diff --check` — passed.

## Acceptance Coverage

- **AC01–AC03:** Existing loader, fixture, and retrieval tests validate data and Recall@20 behavior.
- **AC04:** Metric tests cover ordinal-grade nDCG, ideal ordering, lower ordering, and cutoff behavior.
- **AC05–AC06:** Explanation evaluator tests cover input construction and bounded outcomes.
- **AC05a:** Ranking/report tests assert descriptive score-band summaries and rubric details; no
  score comparison evaluator is produced from overall relevance labels.
- **AC07–AC08:** Report and evaluation harness tests cover privacy, statuses, output, and isolation.

## Remaining Limitations

The bundled 33-record fixture corpus resolves all 50 expected-candidate references in the six-case
golden set, and the latest live evaluation completed. Results describe this benchmark and do not
establish broader model performance. Criterion-level rubric labels are not present, so numeric
rubric accuracy is intentionally not measured.

## Explanation Mode Clarification (2026-12-17)

Evaluation modes select the metrics included in a report; they do not promise fully isolated
computations. Explanation mode invokes ranking because the ranker creates the explanations under
evaluation. It reports the explanation metric and leaves Recall@20 and NDCG@5 unreported. The
existing `EvaluationHarnessTest.shouldRunExplanationModeThroughRankingAndEvaluator` verifies this
dependency and output behavior. This documentation clarification does not change runtime behavior.

## Retrieval Relevance Update (2026-12-17)

Recall treats `low match`, `good match`, and `strong match` as relevant; `no match` remains
non-relevant. `EvaluationMetricCalculatorTest` and `RetrievalEvaluationRunnerTest` verify low-band
recall and the no-match-only not-applicable case. The four ordinal NDCG grades and exponential gains
remain unchanged. The harness evaluator metadata now identifies only `RelevancyEvaluator`.

## Rubric Report Details (2026-12-17)

JSON and HTML reports now include each successfully ranked candidate's weighted total and all four
criterion weights, raw scores, weighted scores, and citation text. Source candidate IDs are mapped to
deterministic per-job aliases; names and emails remain excluded. HTML citation text is escaped.
`EvaluationReportWriterTest` verifies serialized rubric values, citation rendering and escaping, and
identity exclusion. Focused report/harness tests and the full Maven test suite passed at that
review; Spotless and `git diff --check` passed. Citation text may contain personal data, so report
files must be treated as sensitive artifacts.

## Bundled Fixture Validation (2026-12-17)

The loader regression test parses the default fixture corpus and validates golden joins. The corpus
has 33 records covering 50 expected-candidate references across six golden cases.

## Recruiter Band Labels (2026-12-17)

Replaced numeric `relevanceScore` labels with recruiter-assigned `relevanceBand` strings. The loader
accepts only the four exact band values; retrieval treats every band except `no match` as relevant,
and NDCG maps the four strings directly to grades 0–3. Focused loader, metric, retrieval, ranking,
harness, and report tests pass. The default fixture count assertion now matches its 33 records, and
all golden joins resolve. Full unit tests and the live evaluation profile pass; Spotless and
`git diff --check` pass.

## HTML Evaluation Table Layout (2026-12-17)

Candidate Rubric Details now uses explicit fixed column widths, with Evidence citation limited to
25% of the table. Case results tables also define widths for each column. Long values wrap inside
cells, and the existing scroll container handles narrow viewports. `EvaluationHtmlReportRendererTest`
checks both table classes and the column definitions; `EvaluationReportWriterTest` continues to
verify complete citation text and HTML escaping. Focused renderer/report tests, Spotless, and
`git diff --check` passed.

## Match-Band Accuracy Review (2026-12-18)

- **Spec compliance:** APPROVED. A shared production `MatchBand` classifier applies the UI
  thresholds to unrounded weighted totals. The API returns that band and the browser uses it for the
  existing label/color display. Ranking/all evaluation compares returned bands with same-job
  recruiter labels; explanation-only mode omits this ranking metric.
- **Acceptance coverage:** `MatchBandTest` covers fractional thresholds and invalid values.
  `EvaluationMetricCalculatorTest` covers all 16 confusion-matrix cells and N/A behavior.
  `RankingEvaluationRunnerTest` covers exact agreement, disagreement, unjudged returns, missed
  labels, not-applicable cases, failure handling, and macro aggregation. Harness, JSON writer, and
  HTML renderer tests cover mode selection, summaries, privacy, and report content.
- **Readability/privacy:** No candidate identifiers are added to the accuracy report. The matrix
  aggregates by band, while candidate-level rubric details retain the existing opaque aliases.
- **Verification:** Focused evaluation and API tests pass. The broader test run passes 322 tests
  when excluding `SpaApplicationTest` and `OtlpExportIntegrationTest`. Those two checks require a
  healthy local MongoDB and returned 503 because MongoDB is not running. JaCoCo line coverage is
  100% for both changed production classes, `MatchBand` and `CandidateMatchItemResponse`;
  `spotless:check` and `git diff --check` pass.
- **Review outcome:** APPROVED. No implementation gaps found. The two environment-dependent
  integration checks remain unverified in this environment.

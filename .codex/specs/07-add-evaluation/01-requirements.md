# Feature Specification: 07 — Add Evaluation

- **Status:** [ ] Draft | [ ] Approved for Design | [ ] In Implementation | [x] Completed
- **Author/Agent:** @architect
- **Date:** 2026-11-29

## 1. Objective

Provide repeatable evaluations of candidate retrieval, LLM candidate ranking, and generated match
explanations. Use the existing recruiter golden dataset as the source of relevance labels. Do not
claim numeric rubric accuracy until criterion-level human labels are available.

## 2. Context

Candidate matching retrieves candidates for a job position, ranks the candidate pool, and returns
an explanation with each ranked candidate. The existing
`src/test/resources/evals/recruiter-golden-set.json` contains job cases with a `jobId`,
`jobDescription`, and `expectedCandidates`; each expected candidate has an `email` identifier and a
recruiter-assigned `relevanceBand` of `no match`, `low match`, `good match`, or `strong match`.
Retrieval relevance and graded ranking relevance are derived directly from these bands.

The current dataset is the starting point for retrieval and ranking evaluation. Its entries must
be validated before metrics are calculated. A candidate identifier must not occur more than once
in a job case; duplicate or conflicting labels must fail validation rather than be resolved
arbitrarily.

The feature evaluates explanations using Spring AI's evaluation support. Evaluator output is
diagnostic only and must not replace human relevance labels.

## 3. Scope

### In Scope

- Evaluate semantic candidate retrieval using Recall@20, reusing the existing evaluation where
  practical and correcting its metric or validation behavior where needed.
- Evaluate the LLM's ordered candidate ranking using NDCG@5 and the golden-set relevance bands.
- Evaluate returned match-band predictions against recruiter-assigned bands per job case, including
  exact accuracy, label coverage, per-band precision/recall/F1, and a four-by-four confusion matrix.
- Include returned per-candidate weighted totals, all four criterion values, and evidence citations
  in JSON and HTML reports; returned match-band counts remain descriptive distributions. Do not
  compare rubric scores with recruiter overall relevance labels.
- Evaluate generated candidate-match explanations with a Spring AI `Evaluator` using the position,
  candidate evidence available to matching, and generated explanation as evaluation context.
- Validate golden-set structure and labels before using a case in an evaluation.
- Produce understandable evaluation results that identify the dataset/case, metric, cutoff or
  evaluator outcome, and failures without exposing candidate details in logs or reports.
- Document the JSON format required when requesting additional golden datasets from the user.

### Out of Scope

- Changing production retrieval, ranking, explanation generation, matching behavior, or API
  responses solely to improve evaluation scores.
- Training or fine-tuning models, automatically changing prompts, or automatically changing
  relevance labels based on evaluation output.
- Treating an LLM evaluator's judgment as the human relevance label for Recall@20 or NDCG@5.
- Treating recruiter-assigned relevance bands as numeric targets for the weighted rubric total.
- Production evaluation endpoints, dashboards, alerts, or collection of end-user feedback.
- Adding new historical examples or inventing relevance labels without data supplied or confirmed
  by the user.

## 4. Business Rules

- **BR01 — Human labels are authoritative for retrieval and ranking.** The supplied
  `relevanceBand` is the recruiter-assigned reference label. Retrieval considers every band except
  `no match` (`low match`, `good match`, and `strong match`) relevant. There is no configurable
  relevance threshold.
- **BR02 — Retrieval is measured independently.** Recall@20 is the count of retrieved candidates
  labeled relevant divided by the count of relevant candidates in that case. A case with no
  relevant labeled candidates has an undefined recall and must be marked not applicable, not
  assigned a fabricated score.
- **BR03 — Ranking uses graded labels.** Map bands directly to ordinal grades: `no match` = 0,
  `low match` = 1, `good match` = 2, and `strong match` = 3. NDCG@5 gain is
  `2^grade - 1`, discounted by `log2(rank + 1)` for one-based ranks. Only judged
  candidates participate in DCG and ideal DCG; candidates without a label are unjudged, not
  non-relevant.
- **BR04 — Explanation quality is a separately reported evaluator result.** A Spring AI `Evaluator`
  judges the generated explanation against the corresponding position and candidate evidence.
  Explanation mode invokes ranking as an upstream step because the ranker generates the explanation;
  it reports explanation quality without calculating or reporting ranking metrics. The chosen
  evaluator, its input fields, output interpretation, and any pass threshold must be explicit in
  the design and visible in the results. This judgment does not change the human relevance labels
  or ranking metric.
- **BR04a — Relevance and rubric scales are distinct.** Recruiter `relevanceBand` is used for
  retrieval, ordinal ranking evaluation, and categorical match-band accuracy. It is not a reference
  value for the weighted rubric total.
- **BR04b — Rubric accuracy requires criterion labels.** Report numeric rubric accuracy only when the
  gold set contains human raw-score judgments for all four criteria using the same 0–5 rubric.
- **BR04c — Match-band accuracy compares equivalent labels.** Convert each returned weighted total
  to the same four match bands shown in the matching UI, and compare that predicted band with the
  recruiter-assigned `relevanceBand` for the same job and candidate. Use returned candidates with a
  recruiter label as the exact-accuracy denominator. Report unjudged returned candidates and
  recruiter-labeled candidates not returned separately; never treat a missing result as `no match`.
- **BR05 — Unique identifiers and labels.** Each job case has a non-empty unique `jobId`; each
  candidate identifier is unique within its case and has exactly one allowed `relevanceBand` value.
  Invalid or conflicting labels fail validation for that case and are
  not resolved by choosing one value arbitrarily.
- **BR06 — Dataset additions require user data.** When more historical examples are needed, request
  them from the user and provide the expected JSON schema/template before incorporating them. Do
  not manufacture candidate records, identifiers, or human relevance labels.
- **BR07 — Evaluation does not alter production behavior.** Evaluation is opt-in and must not
  change production matching settings, data, API behavior, or normal application startup.
- **BR08 — Privacy.** Rubric reports include the weighted total, criterion scores, and citation text
  requested for inspection. Identify candidates only with per-job opaque aliases; exclude emails,
  names, fixture IDs, full profile evidence, generated explanations, prompts, and raw evaluator/model
  responses. Citation text can itself contain personal data, so report files must be treated as
  sensitive evaluation artifacts.
- **BR09 — Failures remain visible.** Distinguish a valid empty retrieval from a retrieval failure,
  invalid benchmark data, ranking failure, evaluator failure, and report/output failure. Failed or
  not-applicable results must not be counted as successful zero scores.

## 5. Functional Requirements

### FR01 — Load and validate the golden dataset

Load the initial JSON dataset from the existing test resource. Validate the JSON shape, required
fields, non-empty job and candidate identifiers, unique job IDs, unique candidate identifiers per
job, and exact allowed `relevanceBand` values before calculating a metric. Identify invalid
cases clearly and do not silently discard them or choose between conflicting duplicate labels.

The expected shape for any additional dataset is:

```json
[
  {
    "jobId": "JD-EXAMPLE-001",
    "jobDescription": "Position description used for evaluation",
    "expectedCandidates": [
      {
        "email": "candidate@example.test",
        "relevanceBand": "good match"
      }
    ]
  }
]
```

The example is illustrative only. Additional historical records and recruiter-assigned bands must
be provided or confirmed by the user.

### FR02 — Evaluate retrieval Recall@20

For each valid job case, retrieve at most 20 candidates using the candidate retrieval path and
compare candidate identifiers with the labeled candidates. A candidate is relevant when its
  human-assigned `relevanceBand` is not `no match`. Report per-case Recall@20 and the macro mean
across applicable successful cases, giving each case equal weight. Include the relevant-candidate
denominator and number retrieved. Preserve the existing evaluation where it is correct, but ensure empty relevant
sets and invalid data are handled as required by this specification.

### FR03 — Evaluate LLM ranking NDCG@5

For each valid case with a usable judged candidate pool, invoke the same ranking and aggregation
behavior used by candidate matching and compare the returned order with human relevance labels.
Map labels to grades 0, 1, 2, and 3 for no match, low match, good match, and strong match; use gain
`2^grade - 1` and divide by `log2(rank + 1)` for one-based ranks up to five. Calculate ideal DCG
from judged candidates sorted by descending grade, also truncated at five. Exclude unjudged candidates from
both lists and report their count. Report per-case NDCG@5 and the macro mean over applicable,
successful cases. If ideal DCG is zero, mark NDCG not applicable. Ranking evaluation must not
treat a ranking failure or malformed output as an empty ranking with a valid score.

### FR03a — Evaluate returned match-band accuracy

For each successfully completed ranking case, classify every returned candidate's weighted total
using the shared production match-band thresholds, and compare that band with the recruiter label
for the same candidate and job. Report exact-match accuracy over returned candidates with labels,
the count of exact matches, the number of labeled returned candidates, label coverage over all
recruiter-labeled candidates, the number of unjudged returned candidates, and the number of labeled
candidates not returned. Include a confusion matrix whose rows are recruiter bands and columns are
agent bands, in the fixed order no/low/good/strong. Include per-band precision, recall, and F1;
precision is not applicable when there are no predictions for a band, recall when there are no
actual labels, and F1 when there are no actual labels or predictions. Aggregate exact accuracy as a
macro-average of successful cases with at least one labeled returned candidate. A ranking failure
or a case with no labeled returned candidates has no accuracy score. Match-band accuracy is
reported only in ranking and all modes; explanation mode does not report ranking metrics.

### FR04 — Evaluate generated explanations

For each evaluated ranked candidate, pass the generated explanation and the corresponding position
and candidate evidence to a Spring AI `Evaluator`. Record the evaluator outcome and aggregate result
separately from retrieval and NDCG. Do not expose the explanation, evidence, prompt, or raw model
response in the report. The design specifies the Spring AI evaluator implementation, result
interpretation, threshold if applicable, and whether the evaluator requires a separate model call.

### FR04a — Keep rubric score validation distinct from accuracy

The evaluation may validate score structure and deterministic weighted-score arithmetic. It must
not compare raw numeric rubric totals against recruiter `relevanceBand` or claim numeric rubric
accuracy without criterion-level human labels. The categorical comparison required by FR03a first
maps each total to its user-facing match band and is reported separately.

### FR05 — Report results and failures

Provide per-case and aggregate results for each requested evaluation. Identify metric names and
cutoffs, the fixed relevant categories, applicable case counts, not-applicable cases, and
failed cases with safe failure categories. A failed stage must not be included as a zero-valued
success in an aggregate. Write both the configured JSON report and a privacy-safe HTML report with
the same report data. Store the HTML file beside the JSON file, using the same filename stem and
the `.html` extension. Report invocation and output behavior are defined in `02-design.md`.
For completed ranking cases, include one rubric record per returned candidate with a per-job opaque
candidate alias, final rank, weighted total, and each of the four criteria's weight, raw score,
weighted score, and citation text. Omit rubric records for failed ranking cases.

### FR06 — Keep evaluation isolated

Evaluation must be explicitly invoked and use isolated evaluation configuration. It must not run
during ordinary application startup or normal matching requests, and must not create, update, or
delete production candidate, position, or vector records. Failure of an evaluation must not impair
normal application startup or matching.

## 6. Non-Functional Requirements

- **NFR01 — Privacy:** Reports and logs contain no candidate names, emails, original candidate IDs,
  position content, full candidate profiles, generated explanations, prompts, raw model/evaluator
  responses, or credentials. Rubric citation text is included as requested and report files are
  sensitive artifacts; candidate identity in rubric details uses only per-job opaque aliases.
- **NFR02 — Metric correctness:** Recall and NDCG follow the definitions and label semantics in
  this specification. Undefined metrics are explicitly not applicable.
- **NFR02a — Band metric correctness:** Predicted bands use the same fractional weighted-total
  thresholds as the user-facing matching UI. Accuracy and confusion-matrix denominators exclude
  unjudged returned candidates and do not infer labels for candidates not returned.
- **NFR03 — Reproducibility:** Results identify the dataset revision, evaluation mode, metric
  cutoffs, fixed relevant categories, evaluator identity, and model identifiers when available. Do not
  imply deterministic LLM results when the provider does not guarantee them.
- **NFR04 — Failure isolation:** Evaluation is opt-in; its external dependencies and failures do
  not affect production behavior.
- **NFR05 — Testability:** Dataset validation and metric calculations can be tested without live
  model or vector-store services. Evaluator orchestration and failure handling are independently
  testable with a deterministic evaluator adapter.

## 7. Acceptance Criteria

### AC01 — Dataset structure and recruiter band labels are validated

- **Given** a valid dataset using the documented JSON shape
- **When** it is loaded
- **Then** each job case and candidate relevance label is available to the evaluation
- **And given** a missing required field, duplicate job ID, duplicate candidate identifier, or
  missing, malformed, or unsupported band
- **When** the dataset is validated
- **Then** the invalid data is reported as a validation failure and no ambiguous metric is
  calculated.

### AC02 — Retrieval quality is measured at 20

- **Given** a valid case with one or more candidates labeled `low match`, `good match`, or
  `strong match`
- **When** retrieval evaluation completes
- **Then** Recall@20 is the fraction of those candidates found in the retrieved set, capped at 20
- **And** the result includes relevant and retrieved counts.

### AC03 — Empty relevant set has no fabricated recall

- **Given** a valid case with no candidates labeled `low match`, `good match`, or `strong match`
- **When** retrieval evaluation completes
- **Then** Recall@20 is marked not applicable and is excluded from the aggregate mean.

### AC04 — Ranking quality is measured at five

- **Given** a valid case with judged candidates and a valid ordered ranking
- **When** ranking evaluation completes
- **Then** NDCG@5 is calculated from the returned order and ordinal grades using gain `2^grade - 1`
- **And** the aggregate includes only applicable successful cases.

### AC04a — Match-band accuracy and confusion are reported per ranking case

- **Given** a successfully ranked job case with recruiter labels and returned candidates
- **When** ranking evaluation completes
- **Then** exact match-band accuracy uses only returned candidates that have recruiter labels
- **And** the report contains a four-by-four confusion matrix with recruiter bands as rows and
  agent bands as columns, plus per-band precision, recall, and F1
- **And** labeled-candidate coverage, unjudged returned candidates, and labeled candidates not
  returned are reported separately
- **And** ranking/all mode reports the macro-average exact accuracy over applicable cases
- **And** a ranking failure or no labeled returned candidates produces no fabricated accuracy
  value, and explanation mode does not report this ranking metric.

### AC05 — Explanation evaluator is applied separately

- **Given** a matching result containing candidate explanations
- **When** explanation evaluation runs
- **Then** each explanation is evaluated by the configured Spring AI `Evaluator` against its
  matching position and candidate evidence
- **And** evaluator results are reported separately from Recall@20 and NDCG@5.

### AC05a — Recruiter relevance bands are not rubric score targets

- **Given** a golden set containing recruiter-assigned relevance bands only
- **When** the report is generated
- **Then** no numeric discrepancy metric or score-comparison evaluator is reported for weighted
  rubric totals
- **And** any match-band accuracy is reported as a separate categorical metric, not as numeric
  rubric accuracy
- **And** the report clearly states that criterion-level human judgments are required for rubric accuracy.

### AC06 — Evaluator failures do not masquerade as poor explanations

- **Given** the evaluator service fails or returns an unusable result
- **When** explanation evaluation runs
- **Then** the affected evaluation is marked failed with a safe category
- **And** no quality score is fabricated or included in the successful aggregate.

### AC07 — Privacy-safe results are produced

- **Given** evaluation uses job descriptions, candidate identifiers, evidence, and explanations
- **When** its logs and report are produced
- **Then** they include only opaque case identifiers, metrics, bounded outcomes, and safe failure
  categories
- **And** both report formats include each returned candidate's weighted total and four criterion
  weight, raw score, weighted score, and citation text when ranking completed.
- **And** candidate rubric rows use per-job opaque aliases and exclude candidate names, emails,
  original candidate IDs, full profile evidence, prompts, explanations, raw model/evaluator output,
  vectors, and credentials; citation text is the sole candidate-evidence content included.
- **And** citation text is escaped in HTML and appears consistently in JSON and HTML reports.
- **And** the HTML rubric table limits the Evidence citation column to no more than 25% of table
  width and assigns explicit widths to the other columns so citation text cannot crowd out scores.
- **And** each HTML Case results table assigns explicit widths to its result columns and keeps
  long values wrapped within cells; narrow viewports may scroll the table horizontally.
- **And** both the JSON and HTML reports contain the same report data.
- **And** the HTML report is stored beside the JSON report with the same filename stem and the
  `.html` extension, and uses a simple professional CSS presentation.

### AC08 — Evaluation is opt-in and isolated

- **Given** evaluation is not explicitly invoked
- **When** the application starts and handles a normal matching request
- **Then** evaluation does not run and production behavior is unchanged
- **And given** an evaluation run fails
- **Then** ordinary application startup and matching remain available.

### AC09 — Additional data format is available

- **Given** the user is asked to provide another historical golden dataset
- **When** the request is made
- **Then** it includes the expected JSON format shown in FR01 and requests the associated
  recruiter-assigned bands from the four allowed values.

## 8. Error Cases

- Dataset is missing, unreadable, malformed JSON, or has an unsupported shape: fail validation
  before external evaluation calls.
- A case is missing a required field, repeats a job/candidate identifier, or contains an invalid
  relevance band: mark validation failure; do not resolve ambiguous labels arbitrarily.
- Retrieval service is unavailable: mark retrieval failed, not as a successful empty result.
- No candidates have a relevant category (`low match`, `good match`, or `strong match`): mark
  Recall@20 not applicable.
- Ranking fails, returns malformed/duplicate candidate order, or cannot be matched to judged labels:
  mark ranking failed or not applicable according to the documented case, and do not report a
  fabricated NDCG score.
- Explanation generation or Spring AI evaluation fails: mark the affected explanation evaluation
  failed; do not treat the failure as a low evaluator score.
- Some cases or stages fail while others succeed: preserve all outcomes, calculate aggregates
  from successful applicable results only, and mark the run as partial when the design provides
  run-level status.
- A ranking result has no valid rubric breakdown: mark that candidate rubric record unavailable and
  do not serialize null or malformed criterion values as valid scores.
- Evaluation output cannot be written or emitted: return a non-successful evaluation outcome and
  do not log sensitive inputs while describing the failure. A failure writing either report format
  is a report-output failure.

## 9. Assumptions for Design

- Candidate retrieval, ranking, aggregation, and explanation generation should reuse the
  production matching components where practical, while evaluation remains isolated from production
  data and side effects.
- The supplied `relevanceBand` values are recruiter-assigned labels. Retrieval relevance includes
  every band except `no match`; NDCG grades are derived directly from the four bands.
  The design must select and document
  a mathematically safe gain for NDCG over this scale.
- The current JSON's `email` field is an identifier used to associate expected candidates with
  retrieved/ranked candidates. It must not be emitted in logs or evaluation reports. A future
  benchmark format may replace personal identifiers with opaque IDs, subject to an explicit design
  update and data mapping.
- Spring AI provides the evaluator mechanism; the exact evaluator class, evaluator prompt/context,
  result threshold or interpretation, and model configuration are design decisions that must
  preserve the separation between evaluator judgment and human relevance labels.
- The invocation mechanism, report schema and destination, case failure policy, model configuration,
  and precise aggregate presentation are defined in `02-design.md` and must remain consistent with
  these requirements.

## 10. Implementation Notes

- The evaluation harness and its adapters are test-scoped code. The `evaluation` Maven profile
  invokes them through `CandidateMatchingEvaluationIT`; normal application startup does not
  create or run the harness.
- Live evaluation requires a user-provided or user-approved `evaluation.candidate-fixtures`
  corpus that resolves every golden candidate join. The bundled fixture currently contains 33
  records and resolves all 50 expected-candidate references across six case records. The live
  profile has completed against this supplied corpus.
- The current golden set has no duplicate candidate labels. Strict validation continues to reject
  any future duplicate or conflicting labels rather than selecting a score arbitrarily.

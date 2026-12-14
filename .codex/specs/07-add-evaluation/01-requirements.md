# Feature Specification: 07 — Add Evaluation

- **Status:** [ ] Draft | [ ] Approved for Design | [x] In Implementation | [ ] Completed
- **Author/Agent:** @architect
- **Date:** 2026-11-29

## 1. Objective

Provide repeatable evaluations of candidate retrieval, LLM candidate ranking, numeric match-score
accuracy, and generated match explanations. Use the existing recruiter golden dataset as the initial
source of reference relevance scores. Report each evaluation independently so retrieval misses,
ranking quality, score accuracy, and explanation quality remain distinguishable.

## 2. Context

Candidate matching retrieves candidates for a job position, ranks the candidate pool, and returns
an explanation with each ranked candidate. The existing
`src/test/resources/evals/recruiter-golden-set.json` contains job cases with a `jobId`,
`jobDescription`, and `expectedCandidates`; each expected candidate has an `email` identifier and
integer `relevanceScore` from 0 to 100. Retrieval relevance is derived from the fixed
`matchingLabel` categories and measured with Recall@20.

The current dataset is the starting point for retrieval and ranking evaluation. Its entries must
be validated before metrics are calculated. A candidate identifier must not occur more than once
in a job case; duplicate or conflicting labels must fail validation rather than be resolved
arbitrarily.

The feature also evaluates explanations and score-to-label discrepancies returned by the matching
flow using Spring AI's evaluation support. Evaluator output is diagnostic only; it must not replace
numeric reference scores or be presented as ground truth.

## 3. Scope

### In Scope

- Evaluate semantic candidate retrieval using Recall@20, reusing the existing evaluation where
  practical and correcting its metric or validation behavior where needed.
- Evaluate the LLM's ordered candidate ranking using NDCG@5 and the golden-set relevance scores.
- Evaluate returned numeric weighted match scores against the same job/candidate `relevanceScore`
  with MAE and RMSE on the 0–100 scale.
- Derive categorical `matchingLabel` values from existing numeric scores: 0–50 `no match`, 51–70
  `low match`, 71–85 `good match`, and 86–100 `strong match`.
- Evaluate generated candidate-match explanations with a Spring AI `Evaluator` using the position,
  candidate evidence available to matching, and generated explanation as evaluation context.
- Use a score-focused Spring AI evaluator to flag numeric score discrepancies for human review;
  keep its diagnostic outcome separate from the reproducible metrics.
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
- Treating score-focused evaluator output as an authoritative label or numeric metric.
- Production evaluation endpoints, dashboards, alerts, or collection of end-user feedback.
- Adding new historical examples or inventing relevance labels without data supplied or confirmed
  by the user.

## 4. Business Rules

- **BR01 — Human labels are authoritative for retrieval and ranking.** The supplied
  `relevanceScore` is the reference label. Retrieval considers `good match` and `strong match`
  relevant using the four fixed `matchingLabel` bands. There is no configurable relevance threshold.
- **BR02 — Retrieval is measured independently.** Recall@20 is the count of retrieved candidates
  labeled relevant divided by the count of relevant candidates in that case. A case with no
  relevant labeled candidates has an undefined recall and must be marked not applicable, not
  assigned a fabricated score.
- **BR03 — Ranking uses graded labels.** NDCG@5 evaluates the order returned by the matching ranker
  against the case's human relevance scores. The ranking cutoff is five. Gain is
  `2^(relevanceScore / 100) - 1`, discounted by `log2(rank + 1)` for one-based ranks. Only judged
  candidates participate in DCG and ideal DCG; candidates without a label are unjudged, not
  non-relevant.
- **BR04 — Explanation quality is a separate evaluator result.** A Spring AI `Evaluator` judges the
  generated explanation against the corresponding position and candidate evidence. The chosen
  evaluator, its input fields, output interpretation, and any pass threshold must be explicit in
  the design and visible in the results. This judgment does not change the human relevance labels
  or ranking metric.
- **BR04a — Numeric score comparison uses the existing reference score.** Compare each returned
  weighted score to the same job case's labeled candidate score, only when that candidate has a
  label for that job. Report MAE and RMSE in score points (0–100); do not call these metrics
  precision.
- **BR04b — Matching labels are deterministic categories.** Derive `matchingLabel` from the
  returned weighted match score: 0–50 `no match`, 51–70 `low match`, 71–85 `good match`,
  86–100 `strong match`.
  Boundaries are inclusive. The category does not replace the numeric score.
- **BR04c — Score evaluator is diagnostic.** A Spring AI evaluator may flag cases where returned
  score and reference score appear inconsistent. Do not persist/report free-form feedback or
  candidate-level evaluator details; summarize bounded outcomes only.
- **BR05 — Unique identifiers and labels.** Each job case has a non-empty unique `jobId`; each
  candidate identifier is unique within its case and has exactly one integer relevance score in
  the supported 0–100 range. Invalid or conflicting labels fail validation for that case and are
  not resolved by choosing one value arbitrarily.
- **BR06 — Dataset additions require user data.** When more historical examples are needed, request
  them from the user and provide the expected JSON schema/template before incorporating them. Do
  not manufacture candidate records, identifiers, or human relevance scores.
- **BR07 — Evaluation does not alter production behavior.** Evaluation is opt-in and must not
  change production matching settings, data, API behavior, or normal application startup.
- **BR08 — Privacy.** Do not include job descriptions, candidate emails or other personal data,
  candidate evidence, generated explanations, prompts, or raw evaluator/model responses in
  evaluation logs or reports. Use opaque case identifiers and aggregate or bounded results.
- **BR09 — Failures remain visible.** Distinguish a valid empty retrieval from a retrieval failure,
  invalid benchmark data, ranking failure, evaluator failure, and report/output failure. Failed or
  not-applicable results must not be counted as successful zero scores.

## 5. Functional Requirements

### FR01 — Load and validate the golden dataset

Load the initial JSON dataset from the existing test resource. Validate the JSON shape, required
fields, non-empty job and candidate identifiers, unique job IDs, unique candidate identifiers per
job, and integer relevance scores in the 0–100 range before calculating a metric. Identify invalid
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
        "relevanceScore": 75
      }
    ]
  }
]
```

The example is illustrative only. Additional historical records and their relevance scores must be
provided or confirmed by the user.

### FR02 — Evaluate retrieval Recall@20

For each valid job case, retrieve at most 20 candidates using the candidate retrieval path and
compare candidate identifiers with the labeled candidates. A candidate is relevant when its
derived `matchingLabel` is `good match` or `strong match`. Report per-case Recall@20 and the macro mean across applicable
successful cases, giving each case equal weight. Include the relevant-candidate denominator and
number retrieved. Preserve the existing evaluation where it is correct, but ensure empty relevant
sets and invalid data are handled as required by this specification.

### FR03 — Evaluate LLM ranking NDCG@5

For each valid case with a usable judged candidate pool, invoke the same ranking and aggregation
behavior used by candidate matching and compare the returned order with the case's human relevance
labels. Calculate gain as `2^(relevanceScore / 100) - 1` and DCG as the sum of gain divided by
`log2(rank + 1)` for one-based ranks up to five. Calculate ideal DCG from the case's judged
candidates sorted by descending score, also truncated at five. Exclude unjudged candidates from
both lists and report their count. Report per-case NDCG@5 and the macro mean over applicable,
successful cases. If ideal DCG is zero, mark NDCG not applicable. Ranking evaluation must not
treat a ranking failure or malformed output as an empty ranking with a valid score.

### FR04 — Evaluate generated explanations

For each evaluated ranked candidate, pass the generated explanation and the corresponding position
and candidate evidence to a Spring AI `Evaluator`. Record the evaluator outcome and aggregate result
separately from retrieval and NDCG. Do not expose the explanation, evidence, prompt, or raw model
response in the report. The design specifies the Spring AI evaluator implementation, result
interpretation, threshold if applicable, and whether the evaluator requires a separate model call.

### FR04a — Evaluate numeric match-score accuracy

For each returned candidate with a `relevanceScore` under the same job case, compare the returned
`weightedTotalScore` (0–100) with the reference score. Calculate per-job MAE and RMSE and macro
averages across applicable jobs. Report labeled, compared, and unjudged returned candidate counts.
Unlabeled candidates are excluded and must not be treated as zero. A job with no comparable
candidates is not applicable. Derive `matchingLabel` from the returned score using BR04b. A score-focused Spring AI
evaluator receives job context, candidate evidence, returned score, reference score, and derived
label, then returns a bounded discrepancy flag. Its free-form feedback is private and is neither
persisted nor reported.

### FR05 — Report results and failures

Provide per-case and aggregate results for each requested evaluation. Identify metric names and
cutoffs, the fixed relevant categories, applicable case counts, not-applicable cases, and
failed cases with safe failure categories. A failed stage must not be included as a zero-valued
success in an aggregate. Write both the configured JSON report and a privacy-safe HTML report with
the same report data. Store the HTML file beside the JSON file, using the same filename stem and
the `.html` extension. Report invocation and output behavior are defined in `02-design.md`.

### FR06 — Keep evaluation isolated

Evaluation must be explicitly invoked and use isolated evaluation configuration. It must not run
during ordinary application startup or normal matching requests, and must not create, update, or
delete production candidate, position, or vector records. Failure of an evaluation must not impair
normal application startup or matching.

## 6. Non-Functional Requirements

- **NFR01 — Privacy:** Reports and logs contain no candidate personal data, position content,
  candidate evidence, generated explanation, prompt, raw model/evaluator response, or credentials.
- **NFR02 — Metric correctness:** Recall and NDCG follow the definitions and label semantics in
  this specification. Undefined metrics are explicitly not applicable.
- **NFR03 — Reproducibility:** Results identify the dataset revision, evaluation mode, metric
  cutoffs, fixed relevant categories, evaluator identity, and model identifiers when available. Do not
  imply deterministic LLM results when the provider does not guarantee them.
- **NFR04 — Failure isolation:** Evaluation is opt-in; its external dependencies and failures do
  not affect production behavior.
- **NFR05 — Testability:** Dataset validation and metric calculations can be tested without live
  model or vector-store services. Evaluator orchestration and failure handling are independently
  testable with a deterministic evaluator adapter.

## 7. Acceptance Criteria

### AC01 — Dataset structure and duplicate labels are validated

- **Given** a valid dataset using the documented JSON shape
- **When** it is loaded
- **Then** each job case and candidate relevance label is available to the evaluation
- **And given** a missing required field, duplicate job ID, duplicate candidate identifier, or
  out-of-range/non-integer score
- **When** the dataset is validated
- **Then** the invalid data is reported as a validation failure and no ambiguous metric is
  calculated.

### AC02 — Retrieval quality is measured at 20

- **Given** a valid case with one or more candidates labeled `good match` or `strong match`
- **When** retrieval evaluation completes
- **Then** Recall@20 is the fraction of those candidates found in the retrieved set, capped at 20
- **And** the result includes relevant and retrieved counts.

### AC03 — Empty relevant set has no fabricated recall

- **Given** a valid case with no candidates labeled `good match` or `strong match`
- **When** retrieval evaluation completes
- **Then** Recall@20 is marked not applicable and is excluded from the aggregate mean.

### AC04 — Ranking quality is measured at five

- **Given** a valid case with judged candidates and a valid ordered ranking
- **When** ranking evaluation completes
- **Then** NDCG@5 is calculated from the returned order and human relevance scores using the
  documented safe gain calculation
- **And** the aggregate includes only applicable successful cases.

### AC05 — Explanation evaluator is applied separately

- **Given** a matching result containing candidate explanations
- **When** explanation evaluation runs
- **Then** each explanation is evaluated by the configured Spring AI `Evaluator` against its
  matching position and candidate evidence
- **And** evaluator results are reported separately from Recall@20 and NDCG@5.

### AC05a — Numeric scores and categories are evaluated against golden values

- **Given** a returned candidate with a golden `relevanceScore` for the same job
- **When** score evaluation completes
- **Then** absolute and squared errors contribute to per-job MAE/RMSE and aggregate macro means
- **And** returned candidates without a same-job label are counted as unjudged and excluded
- **And** `matchingLabel` uses the four inclusive ranges specified by BR04b
- **And** evaluator discrepancy outcomes are summarized separately from numeric metrics.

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
- **And** both report formats independently exclude personal data, position content, candidate
  evidence, prompts, explanations, raw model/evaluator output, vectors, and credentials.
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
  human-assigned relevance scores.

## 8. Error Cases

- Dataset is missing, unreadable, malformed JSON, or has an unsupported shape: fail validation
  before external evaluation calls.
- A case is missing a required field, repeats a job/candidate identifier, or contains an invalid
  relevance score: mark validation failure; do not resolve ambiguous labels arbitrarily.
- Retrieval service is unavailable: mark retrieval failed, not as a successful empty result.
- No candidates have a relevant category (`good match` or `strong match`): mark Recall@20 not applicable.
- Ranking fails, returns malformed/duplicate candidate order, or cannot be matched to judged labels:
  mark ranking failed or not applicable according to the documented case, and do not report a
  fabricated NDCG score.
- Explanation generation or Spring AI evaluation fails: mark the affected explanation evaluation
  failed; do not treat the failure as a low evaluator score.
- A returned score is missing, non-finite, or outside 0–100: fail numeric score comparison for the
  affected case without clamping. Score-evaluator failure does not invalidate computed MAE/RMSE.
- Some cases or stages fail while others succeed: preserve all outcomes, calculate aggregates
  from successful applicable results only, and mark the run as partial when the design provides
  run-level status.
- Evaluation output cannot be written or emitted: return a non-successful evaluation outcome and
  do not log sensitive inputs while describing the failure. A failure writing either report format
  is a report-output failure.

## 9. Assumptions for Design

- Candidate retrieval, ranking, aggregation, and explanation generation should reuse the
  production matching components where practical, while evaluation remains isolated from production
  data and side effects.
- The supplied `relevanceScore` values are human-assigned labels. Scores from 0 to 100 are ordered
  grades; retrieval relevance is derived from `matchingLabel` categories `good match` and
  `strong match`. The design must select and document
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
  corpus that resolves every golden candidate join. The current workspace contains 11 fixture
  records, but two golden candidate references are unresolved and fixture approval is unconfirmed.
- The current golden set has no duplicate candidate labels. Strict validation continues to reject
  any future duplicate or conflicting labels rather than selecting a score arbitrarily.

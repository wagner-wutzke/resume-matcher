# Feature Specification: 07 — Add Evaluation

- **Status:** [ ] Draft | [ ] Approved for Design | [x] In Implementation | [ ] Completed
- **Author/Agent:** @architect
- **Date:** 2026-11-29

## 1. Objective

Add an offline evaluation for the existing candidate matching pipeline using a small, versioned,
human-labeled benchmark. Report retrieval quality separately from ranking quality so changes to
semantic search, prompts, models, chunking, or aggregation can be compared against known examples.
Evaluation measures recommendation quality; successful execution and the model's match percentage
are not quality measures.

## 2. Context

Feature 05 retrieves a bounded candidate pool from Qdrant, resolves candidates from MongoDB, asks
the configured LLM to rank candidates in chunks, aggregates those chunk rankings, and returns up to
the configured result limit. Feature 06 provides operational metrics, logs, and traces, but these
signals do not measure whether retrieved or ranked candidates are relevant.

Evaluation must answer two separate questions:

1. Did semantic retrieval return candidates judged relevant to the position?
2. Given a candidate pool, did ranking put the more relevant candidates near the top?

The benchmark must use human-assigned relevance labels rather than the LLM's match percentages or
an LLM judge. Candidate and position information is sensitive. Benchmark fixtures and evaluation
reports must not disclose real candidate personal data, resume text, prompts, or raw model output.

## 3. Scope

### In Scope

- Maintain a small, versioned benchmark of position/candidate examples with human-assigned graded
  relevance labels.
- Run a repeatable offline evaluation of candidate retrieval and candidate ranking.
- Report retrieval and ranking measures separately, with aggregate and per-case results.
- Exercise the same retrieval, ranking, and aggregation behavior used by normal matching requests,
  with a way to evaluate ranking against a known candidate pool independently of retrieval.
- Record run metadata needed to interpret and compare results, including benchmark version and
  relevant model and matching configuration.
- Produce a local report suitable for comparing evaluation runs without exposing sensitive
  candidate or position content.

### Out of Scope

- Changing production matching behavior, ranking rules, retrieval behavior, or API responses.
- Online evaluation, user feedback collection, human-edited rankings, or automatic benchmark
  updates.
- Training, fine-tuning, or automatically calibrating a model or its match percentages.
- Using an LLM as the relevance-labeling authority or as an LLM-as-judge evaluator.
- Adding user-facing evaluation screens, production dashboards, alerts, or telemetry business
  metrics.
- Evaluating resume extraction or candidate profile correctness as a separate task.
- Using real candidate personal data in committed benchmark files or reports.

## 4. Business Rules

- **BR01 — Human relevance labels:** Each benchmark position/candidate pair has a human-assigned
  non-negative graded relevance label. The label represents suitability for that position, with
  higher values meaning more relevant and zero meaning not relevant. Labels are independent of
  model output, match percentage, and retrieval result.
- **BR02 — Benchmark isolation:** The benchmark is versioned and stable for comparisons. Changing
  examples or labels creates a new benchmark version or an explicitly recorded revision. Do not
  tune a prompt or model using the same cases and report the resulting scores as an unbiased test
  result; cases used for tuning must be identified as development data.
- **BR03 — Retrieval evaluation:** Retrieval quality is measured against the labeled relevant
  candidates available in the benchmark corpus, at the configured retrieval cutoff. Report the
  number of relevant candidates present in the corpus so recall has a defined denominator. A
  candidate absent from the corpus is not counted as a retrieval miss.
- **BR04 — Ranking evaluation:** Ranking quality is measured against human relevance labels for
  the candidate pool supplied to ranking. Ranking-only evaluation uses a fixed benchmark pool so
  retrieval variation does not affect the ranking score. Full-pipeline evaluation reports
  retrieval and ranking scores separately and does not hide retrieval misses in ranking metrics.
- **BR05 — Measures:** Report Recall@K for retrieval, and NDCG@K for ranked results. Also report
  Precision@K for ranked results when the benchmark's relevance threshold for a relevant candidate
  is defined. The report identifies K and that threshold. Do not combine the measures into an
  unlabeled single score.
- **BR06 — Match percentage:** The production `matchPercentage` is an uncalibrated display estimate
  and is not a probability or relevance label. It must not affect retrieval or ranking evaluation
  metrics. Percentage calibration is not evaluated by this feature.
- **BR07 — Execution path:** Evaluation exercises production retrieval, ranking, and aggregation
  behavior. A ranking-only run may bypass retrieval by supplying the fixed candidate pool from the
  benchmark. Any test doubles or deterministic fixtures used to isolate a component must be
  identified in the report and must not be presented as a live model or Qdrant result.
- **BR08 — No production side effects:** Evaluation is explicitly invoked and does not run on
  application startup or normal match requests. It must not create, update, or delete production
  positions, candidate records, or vector records.
- **BR09 — Run identity:** Every report identifies the benchmark version, run time, evaluation
  mode, retrieval cutoff, ranking cutoff, relevant matching configuration, and configured model
  identifier when available. Missing metadata is reported as unavailable, not guessed.
- **BR10 — Privacy:** Benchmark files and reports contain no real candidate name, email, location,
  resume text, position text, prompt, raw model response, or vector data. Refer to examples using
  benchmark-local opaque IDs. Evaluation logs contain only safe run identifiers, stage names,
  bounded outcomes, and sanitized errors.
- **BR11 — Failure semantics:** A failed benchmark case or stage is marked failed and included in
  the report. Do not silently omit failed cases or count a failed run as a successful empty result.
  A report distinguishes completed, partially completed, and failed runs.

## 5. Functional Requirements

### FR01 — Define the benchmark format

Provide a versioned benchmark containing benchmark-local case IDs, position inputs, candidate
inputs, a candidate corpus for retrieval cases, a fixed candidate pool for ranking cases, and
human-assigned relevance labels. The format must identify the relevance scale and the threshold
used to count a candidate as relevant for Precision@K. Benchmark cases may be marked as development
or evaluation cases so prompt/model tuning cases can be separated from held-out cases. Validate
benchmark structure before execution and report invalid cases clearly.

### FR02 — Run evaluation explicitly

Provide an explicit offline invocation for evaluation. It must support retrieval evaluation,
ranking-only evaluation, and full-pipeline evaluation. It must not start automatically with the
application or be exposed as a production HTTP endpoint. The invocation and external dependencies
required for each mode are defined in `02-design.md`.

### FR03 — Evaluate retrieval

For each retrieval case, run the configured semantic retrieval against the benchmark candidate
corpus for its position and compare retrieved candidate IDs with the human-labeled relevant IDs.
Report Recall@K per case and in aggregate, where K is the retrieval cutoff used for that run.
Report the relevant-candidate denominator and retrieved count. If no labeled relevant candidate is
present in a case's corpus, mark Recall@K as not applicable for that case; do not assign a
fabricated score.

### FR04 — Evaluate ranking

For each ranking case, rank the fixed benchmark candidate pool using the configured ranking and
aggregation path, then compare the returned order with graded human relevance labels. Report
NDCG@K per case and in aggregate. Report Precision@K when the configured relevance threshold makes
it applicable. Report invalid or incomplete ranking responses as case failures, not as low-quality
rankings or empty results. The ranking cutoff K is identified in the report.

### FR05 — Evaluate the full pipeline

For each full-pipeline case, retrieve candidates and rank the retrieved pool. Report retrieval
Recall@K and ranking metrics as separate results. Ranking metrics for full-pipeline cases must
state that they are conditional on the candidates returned by retrieval. Do not claim ranking
quality for relevant candidates that retrieval did not supply to the ranker.

### FR06 — Produce a report

Produce an aggregate summary and per-case results for the requested mode. Include benchmark
version, evaluation mode, run status, run time, cutoffs, relevance threshold, model identifier when
available, matching configuration, completed/failed case counts, and applicable metric values.
Represent non-applicable metrics explicitly. Reports must not include candidate or position
content, prompt text, raw model responses, or vector values. Output format and destination are
defined in `02-design.md`.

### FR07 — Isolate evaluation configuration

Allow evaluation-specific benchmark and cutoff settings without changing production matching
defaults. Validate required settings before running. A missing or invalid benchmark, cutoff, or
relevance threshold must produce a clear evaluation error and a non-successful run status. Exact
configuration keys and defaults are defined in `02-design.md`.

### FR08 — Preserve production behavior

Running or configuring evaluation must not change production matching API responses, matching
configuration, candidate or position data, or startup behavior when evaluation is not invoked.
Evaluation failures must not prevent normal application features from starting or serving requests.

## 6. Non-Functional Requirements

- **NFR01 — Privacy:** Only opaque benchmark-local IDs and aggregate metrics may appear in reports
  and evaluation logs. Do not commit real candidate or position data.
- **NFR02 — Reproducibility:** A run records its benchmark revision, mode, cutoffs, model
  identifier,
  and relevant matching configuration so scores can be compared meaningfully. Model-generated
  rankings may vary between runs; the report must not imply deterministic output where the provider
  does not guarantee it.
- **NFR03 — Metric correctness:** Metric calculations must follow the benchmark relevance scale and
  declared cutoffs. Undefined metrics are marked not applicable rather than treated as zero or
  perfect.
- **NFR04 — Failure isolation:** Evaluation is opt-in and failures do not impair production
  matching or application startup.
- **NFR05 — Testability:** Benchmark validation, Recall@K, NDCG@K, Precision@K, metric aggregation,
  run status, and privacy-safe reporting are independently testable without live external services.
- **NFR06 — Bounded execution:** Evaluation processes only the configured benchmark and candidate
  corpus, applies explicit cutoffs, and reports incomplete runs rather than silently truncating
  cases.

## 7. Acceptance Criteria

### AC01 — Valid benchmark is evaluated

- **Given** a valid versioned benchmark with positions, candidate inputs, and relevance labels
- **When** evaluation is invoked in a supported mode
- **Then** the selected cases are evaluated using that mode's retrieval and/or ranking path
- **And** the report identifies the benchmark version, mode, cutoffs, model identifier when
  available, and matching configuration.

### AC02 — Retrieval metric reflects relevant candidates found

- **Given** a retrieval case with labeled relevant candidates present in its corpus
- **When** retrieval returns candidate IDs up to cutoff K
- **Then** Recall@K equals the fraction of corpus relevant candidates present in the retrieved set
- **And** the report includes the relevant-candidate denominator and retrieved count.

### AC03 — Ranking metric reflects relevance order

- **Given** a ranking case with a fixed candidate pool and graded relevance labels
- **When** the ranker returns an ordered candidate list
- **Then** the report includes NDCG@K calculated from that order and the case labels
- **And** Precision@K is included when the benchmark defines a relevant threshold.

### AC04 — Retrieval and ranking are reported separately

- **Given** evaluation is run in full-pipeline mode
- **When** retrieval and ranking complete
- **Then** retrieval Recall@K and conditional ranking metrics are reported separately
- **And** the report does not imply that ranking assessed candidates omitted by retrieval.

### AC05 — Match percentage is not treated as relevance

- **Given** ranking results contain match percentages
- **When** evaluation metrics are calculated
- **Then** retrieval and ranking metrics use only candidate IDs, returned rank order, and human
  relevance labels
- **And** changing a match percentage without changing the order does not change those metrics.

### AC06 — Empty relevant set is explicit

- **Given** a retrieval case has no labeled relevant candidate in its corpus
- **When** retrieval evaluation runs
- **Then** Recall@K is reported as not applicable for that case
- **And** the case is not assigned a fabricated zero or perfect recall score.

### AC07 — Invalid benchmark/configuration fails clearly

- **Given** the benchmark structure or required evaluation settings are invalid
- **When** evaluation is invoked
- **Then** evaluation returns a clear error and non-successful run status
- **And** no benchmark case is silently skipped as if successfully evaluated.

### AC08 — Case failures are visible

- **Given** retrieval or ranking fails for one or more cases
- **When** the run report is produced
- **Then** failed cases and their safe failure category are identified
- **And** aggregate metrics identify the number of cases included and excluded due to failure
- **And** the run is marked partial or failed according to completion status.

### AC09 — Privacy is preserved

- **Given** evaluation uses candidate and position content
- **When** reports and logs are produced
- **Then** they contain no real personal data, resume text, prompts, raw model responses, or vectors
- **And** cases are identified only by opaque benchmark-local IDs.

### AC10 — Evaluation does not alter production behavior

- **Given** evaluation is not explicitly invoked
- **When** the application starts and serves matching requests
- **Then** no evaluation is run and existing matching behavior and defaults remain unchanged.
- **Given** evaluation is invoked and fails
- **Then** the failure does not disable normal matching or other application features.

## 8. Error Cases

- Benchmark file is missing, unreadable, malformed, or has an unsupported version: fail before
  evaluation with a clear safe error.
- A benchmark case has duplicate IDs, unknown candidate references, invalid labels, or missing
  required inputs: report the invalid case and fail validation; do not silently exclude it.
- Required evaluation configuration is missing or invalid: fail the evaluation invocation without
  affecting application startup or normal matching.
- Qdrant or candidate storage is unavailable in retrieval/full-pipeline mode: mark affected cases
  failed with a sanitized stage category; do not report them as empty-success retrievals.
- LLM ranking fails or returns invalid/incomplete output: mark the affected case failed and do not
  calculate ranking metrics from partial output.
- No relevant candidate is present in a retrieval case's corpus: mark recall not applicable and
  retain the case outcome in the report.
- Some cases fail while others complete: report the completed metrics, failed case count, and a
  partial run status; do not hide the failures.
- Report output cannot be written: return a clear non-successful evaluation result without
  exposing benchmark content in logs.

## 9. Assumptions for Design

- Feature 05's retrieval, candidate resolution, chunk ranking, response validation, and aggregation
  define the production behavior evaluation should exercise.
- Benchmark relevance labels are produced or reviewed by qualified humans and are supplied with the
  benchmark; this feature does not define a labeling workflow.
- Benchmark examples use synthetic or otherwise non-identifying candidate and position data. The
  detailed mechanism for providing the fixed ranking pool and retrieval corpus is decided in
  `02-design.md`.
- `02-design.md` defines the invocation mechanism, benchmark schema, configuration keys/defaults,
  report format/destination, and precise metric aggregation policy.
- Evaluation is a developer/operator workflow and is not exposed to end users or as a production
  API.

# Technical Design: Add Evaluation

- **Status:** [ ] Draft | [x] Approved for Implementation
- **Author/Agent:** @architect
- **Reference Spec:** `01-requirements.md`

## 1. Architecture

Implement evaluation as an explicitly invoked Maven integration-test workflow. It is not part of
application startup and is not exposed as a production HTTP endpoint. The workflow loads and
validates the golden set and the isolated candidate fixture corpus, runs selected evaluation
stages, calculates offline metrics, writes matching privacy-safe JSON and HTML reports, and cleans
up any temporary resources it owns.

Use the production matching components where applicable:

- `CandidateSemanticRetriever` for retrieval.
- `CandidateMatchRanker` and `CandidateMatchAggregator` for ranking and explanation generation.
- Spring AI `RelevancyEvaluator` for evaluating generated explanations.

Evaluation data is isolated from production. Retrieval uses a dedicated Qdrant evaluation
collection. Candidate details are loaded from a dedicated evaluation fixture corpus and resolved
through an evaluation-only candidate repository or test adapter. The live evaluation profile must
not read or mutate production MongoDB candidate/position collections or the production Qdrant
collection. Evaluation stages resolve candidate records from the in-memory fixture map and do not
call MongoDB repositories. `CandidateMatchingEvaluationIT` disables resume ingestion so the
application runner does not create indexes or read/write candidate data. The temporary Qdrant
collection name is configured separately and refused if it matches the production collection
name. Cleanup may delete only the collection created for the evaluation run.

The current golden file supplies job cases, expected candidate identifiers, and human relevance
labels, but does not contain candidate profile evidence. A fixture corpus is therefore a required,
separate input for retrieval, ranking, and explanation evaluation. It must contain evaluation-safe
candidate profiles keyed to the expected candidate identifiers. If that corpus is unavailable or
does not resolve a label needed by the selected stage, preflight fails before model or vector
service calls. Do not substitute production candidate data or fabricate candidate evidence.

The configured chat model performs candidate ranking. The `RelevancyEvaluator` uses the configured
Spring AI `ChatClient.Builder`; by default it uses the same configured chat model and provider as
ranking. The run records the configured model identifier when available. Evaluation output from
deterministic adapters is clearly identified and is not represented as a live model result.

## 2. Invocation and Configuration

Run the live evaluation explicitly:

```text
mvn -Pevaluation verify
```

Normal `./mvnw verify` does not run live evaluation and does not require evaluation-only model
credentials or Qdrant. The `evaluation` Maven profile requires a reachable isolated Qdrant service,
configured chat model access for ranking/explanation evaluation, and a valid evaluation candidate
fixture corpus. Retrieval-only mode does not call the chat model; ranking-only and explanation
mode do not call Qdrant. Explanation mode still invokes the ranker to produce explanations, but only
the explanation metric is calculated and reported in that mode.

The profile runs `CandidateMatchingEvaluationIT` through Maven Failsafe. Before creating the Spring
application context, the integration test validates settings, report destination, both input files,
and all fixture joins. Invalid preflight input therefore does not initialize MongoDB, Qdrant, or a
chat client. With valid inputs, it constructs the test-scoped `EvaluationHarness`, disables resume
ingestion, and disables content-bearing observations for the live evaluation context.
`evaluation.mode` is passed to Failsafe as a system property; other `evaluation.*` overrides are
read from JVM system properties. Normal Surefire runs do not select the `*IT` class.

Evaluation settings use a dedicated `evaluation.*` namespace and do not override or mutate
`candidate.matching.*` production settings.

| Property                         | Default                                     | Meaning                                               |
|----------------------------------|---------------------------------------------|-------------------------------------------------------|
| `evaluation.dataset`             | `classpath:evals/recruiter-golden-set.json` | Existing golden-set resource or local file            |
| `evaluation.candidate-fixtures`  | `classpath:evals/candidate-fixtures.json`   | Isolated candidate profiles for evaluation            |
| `evaluation.mode`                | `all`                                       | `retrieval`, `ranking`, `explanation`, or `all`       |
| `evaluation.retrieval-k`         | `20`                                        | Retrieval cutoff                                      |
| `evaluation.ranking-k`           | `5`                                         | NDCG cutoff                                           |
| `evaluation.report`              | `target/evaluation/evaluation-report.json`  | JSON report output path; HTML is derived beside it    |
| `evaluation.qdrant-collection`   | `candidate-matching-evaluation`             | Dedicated temporary evaluation collection             |

Mode, cutoffs, both report destinations, and resource names are validated before
dependencies are called.
Cutoffs are positive integers. The evaluation collection name must not equal the production collection name. The
configured JSON report location and its derived HTML sibling must be writable before the run begins
where this can be checked without creating or truncating either report. Derive the HTML path by
replacing the JSON path's final extension with `.html`, preserving its parent directory and
filename stem.

## 3. Input Data

### Golden relevance set

Use the current array-shaped golden JSON. Its records have the following form:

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

`jobId` is the report-safe case identifier. The `email` value is used only as a join key between
the current golden file and evaluation fixtures; it must not appear in report fields or logs.
`relevanceBand` is a recruiter-assigned label and must be exactly one of the four supported band
strings. New golden data follows the schema in `01-requirements.md` and must be supplied or confirmed
by the user with its human-assigned bands.

### Candidate fixture corpus

Store the corpus as a JSON object with a `candidates` array. Each record maps the golden set's
candidate `email` join key to an opaque `candidateId` and contains the structured profile fields
consumed by `CandidateMatchPromptBuilder` and `CandidateEmbeddingDocumentBuilder`:

```json
{
  "candidates": [
    {
      "candidateId": "eval-candidate-001",
      "email": "candidate@example.test",
      "fullname": "Example Candidate",
      "country": "Example Country",
      "city": "Example City",
      "position": "Backend Engineer",
      "skills": "Java, Spring, PostgreSQL",
      "allocation": "Full-time",
      "yearsOfExperience": "8 years",
      "certifications": ["Example Certification"],
      "experiences": [
        {
          "title": "Senior Engineer",
          "company": "Example Company",
          "period": "2021–2025",
          "responsibilities": "Designed backend services.",
          "achievements": "Improved service reliability."
        }
      ]
    }
  ]
}
```

Required fields and validation rules:

- `candidateId`: non-empty opaque string, unique in the corpus; maps to the production model's
  `Candidate.id` field and must not contain a person's name or email.
- `email`: non-empty string, unique after trim and lowercase normalization; used only to join the
  fixture to `expectedCandidates[].email`. It is not emitted in reports or logs.
- `fullname`, `country`, `city`, `position`, `skills`, `allocation`, and `yearsOfExperience`:
  strings. Each key must be present; an unavailable value is an empty string. The profile must
  contain evidence in at least one of `skills`, `certifications`, or an experience's
  `title`/`responsibilities`/`achievements` fields.
- `certifications`: array of strings; required and may be empty.
- `experiences`: array of objects; required and may be empty. Each experience object contains
  `title`, `company`, `period`, `responsibilities`, and `achievements` as strings. Use an empty
  string for an unavailable value.

Fixtures are test-only data, stored separately from the golden labels so relevance judgments remain
independent of candidate content. All profile values and join-key emails must be synthetic; do not
copy real resumes or candidate records. Each selected golden candidate used for ranking or
explanation evaluation must resolve to exactly one fixture. Retrieval evaluation uses all fixture
records as its candidate corpus, loaded into the dedicated evaluation collection through the
existing embedding document builder. The report includes fixture coverage counts and rubric
details keyed by per-job aliases, never fixture identifiers or full profile content.

The evaluation profile does not import production candidate documents or resume files. A missing
fixture, duplicate fixture key, invalid field type, missing required field, or unresolved required
golden identifier is a preflight validation failure.

## 4. Evaluation Flow

1. Validate settings, paths, and resource names, then load the golden JSON and candidate fixture
   corpus. Validate shape, required values, unique job
   IDs, unique candidate labels within a job, exact allowed `relevanceBand` values, fixture key
   uniqueness, and required fixture coverage. Reject the run before starting Spring or making
   external calls if validation fails. Check both report paths for a writable existing target or
   nearest existing parent directory without creating or truncating files.
2. Select all valid job cases; this version does not define train/test splits.
3. Create run metadata: run ID, start time in UTC, dataset revision or checksum, selected mode,
   metric settings, model identifiers, matching chunk/pool/result settings, evaluator identifier,
   and adapter/live integration mode.
4. For retrieval or all mode, create the dedicated evaluation Qdrant collection, index the fixture
   corpus, and invoke the production semantic retriever for each job description. Map vector
   metadata to fixture join keys internally and cap unique results at 20.
5. For ranking, explanation, or all mode, resolve candidates from the evaluation fixture corpus
   and send them through the production ranker and aggregator. Ranking-only mode uses the judged
   pool. In all mode, rank retrieved candidates that resolve to fixtures, including unjudged
   candidates. Do not rank retrieval misses or treat unjudged candidates as non-relevant.
6. Calculate Recall@20 and NDCG@5 from identifier matches and recruiter bands mapped directly to
   the four ordinal grades. For each generated
   candidate explanation, construct a Spring AI `EvaluationRequest` for `RelevancyEvaluator`:
   position description as `userText`, the explanation as `responseContent`, and one supporting
   `Document` containing candidate position, skills, location, allocation, experience, years of
   experience, and certifications. Omit candidate ID, email, and full name from evaluator context.
   The evaluator checks whether the explanation is in line with the position and candidate evidence.
   Its boolean pass and score are recorded separately from the human-label metrics.
7. Validate score structure and deterministic weighted-score arithmetic independently. Do not
   compare raw numeric weighted totals with recruiter `relevanceBand`, and do not invoke a score
   discrepancy evaluator. The current labels represent overall relevance, not the four rubric
   criteria. The categorical band comparison in the next step is a separate measure.
8. In ranking and all modes, compare every returned candidate's production `MatchBand` prediction
   with the recruiter label joined by normalized candidate email within the same job case. The
   production classifier uses the unrounded weighted total and the same thresholds as the matching
   response/UI. Calculate exact accuracy over returned candidates with labels; calculate coverage
   against all recruiter-labeled candidates; count unjudged returned and labeled-not-returned
   candidates separately. Populate a fixed 4x4 confusion matrix (recruiter band rows, agent band
   columns) and per-band precision, recall, and F1. A zero denominator for a per-band statistic is
   represented as null/N/A. Do not calculate accuracy in explanation-only mode.
9. Continue independent cases after a case-level failure where the shared service remains usable.
   Record success, not-applicable, or a bounded failure category for every stage. Calculate
   aggregates only from successful applicable results.
10. Write the report and clean up the isolated Qdrant collection in `finally` cleanup. Cleanup
   failure changes the run status to failed and is represented by a sanitized category.

Retrieval-only mode does not call the ranker or evaluator. Ranking-only mode does not call Qdrant.
Modes select reported metrics, not fully isolated computations. Explanation mode runs ranking to
obtain explanations but reports only explanation evaluation and does not calculate retrieval
Recall@20 or NDCG@5.
For `all` mode, ranking metrics are conditional on candidates retrieved from the
evaluation collection and resolved to fixtures. Unjudged results may be ranked and reported as
coverage, but are excluded from NDCG and match-band accuracy. A successful empty retrieval has
Recall@20 of zero when its denominator is non-zero and ranking/explanation metrics are not
applicable; a retrieval error is a failure.

## 5. Metric and Evaluator Definitions

- **Recall@20:** relevant retrieved candidates divided by all candidates whose derived
  `relevanceBand` is not `no match` in that job's golden labels. Thus low, good, and strong matches
  are relevant. Use unique candidate identifiers
  and cap retrieval results at 20. A zero denominator is not applicable.
- **NDCG@5:** for one-based rank `i`, gain is `2^grade - 1`, with grades 0/1/2/3 for no/low/good/strong match and discounted gain
  is `gain / log2(i + 1)`. DCG uses returned candidates that have human labels, up to five. Ideal
  DCG sorts the judged candidates available to that ranking stage by descending score and truncates
  at five. Unjudged candidates are excluded and their count is reported. If ideal DCG is zero,
  NDCG is not applicable. The ranking-only ideal pool is the fixed judged pool; the full-mode ideal
  pool is the judged candidates actually supplied to the ranker.
- **Match-band accuracy:** classify the unrounded weighted total with the shared production
  thresholds (`no match` below 51, `low match` from 51 to below 71, `good match` from 71 to below
  86, and `strong match` from 86 onward). Exact accuracy is equal recruiter/agent band pairs
  divided by returned candidates with recruiter labels. Coverage is labeled returned candidates
  divided by all recruiter-labeled candidates in the job case. Report unjudged returned candidates
  and labeled candidates not returned as separate counts. The confusion matrix includes all four
  bands, including zero-count rows and columns. Per-band precision is true positives divided by
  predictions in that column; recall is true positives divided by actual labels in that row; F1 is
  `2 * true positives / (predictions + actual labels)`. A class with neither predictions nor actual
  labels has N/A metrics; classes with examples but no correct predictions have zero recall/F1 as
  applicable. Case accuracy is null/N/A when its denominator is zero. Aggregate
  accuracy is the macro-average over applicable successful ranking cases, not weighted by candidate
  count.
- **Explanation evaluation:** use Spring AI's `RelevancyEvaluator` and its native boolean result.
  The query (`userText`) is the position description, supporting context is the matching candidate
  profile evidence (position, skills, location, allocation, experience, years of experience, and
  certifications; omit ID, email, and full name), and the response is the generated explanation.
  `pass=true` / score `1` means the evaluator answered YES; `pass=false` / score `0` means NO or a
  response other than YES. A null/unusable response or thrown evaluator call is a failure, not a
  failed-quality score. The explanation pass rate is the mean of successful candidate-level pass
  values, with successful and failed evaluation counts reported. Evaluator feedback is not
  included in reports.
- **Rubric score accuracy:** not calculated from the current golden set. Recruiter overall relevance
  labels are not criterion-level rubric references. Add human raw-score labels for all four criteria
  before evaluating rubric accuracy.
- **Aggregate:** macro-average per-case Recall@20, NDCG@5, and match-band exact accuracy across
  successful applicable cases. Match-band accuracy is reported only when ranking is selected.
  Explanation pass rate averages successful candidate-level outcomes. Include each denominator and
  failed/not-applicable counts. Do not combine these measures into a single score.

## 6. Report Format and Privacy

Write the JSON report to `evaluation.report` and an HTML report beside it with the same filename
stem and `.html` extension. Render both from the same `EvaluationReport` data so the HTML presents
the same metadata, settings, aggregate values, per-case outcomes, and final status as the JSON.
Report retrieval/ranking/explanation and match-band accuracy metrics are rounded to four decimal
places in the range 0–1. Include the accuracy denominator and counts, coverage, fixed confusion
matrix, and per-band precision/recall/F1 in JSON and HTML from the same report model.
Do not report rubric accuracy until criterion-level human reference labels are available. For every
successfully ranked candidate, include the weighted total and all four criteria with weight, raw
score, weighted score, and citation text. Generate aliases such as `candidate-001` independently
within each job case by sorting candidate IDs before assigning the aliases; do not serialize source
candidate IDs, names, or emails. Include the same rubric records in JSON and HTML. Citation text is
the requested evidence content and may contain personal data, so generated reports are sensitive
artifacts. Escape citation text in HTML. Represent not-applicable values as JSON `null` with a
reason and as a clearly labeled not-applicable value in HTML. Per-case results use only `jobId`,
counts, numeric scores, stage statuses, and sanitized failure categories, plus the explicitly
requested rubric records. Candidate-level evaluator outcomes are summarized by counts, never keyed
by candidate email or identifier.

The HTML document is self-contained and uses semantic headings, tables, and embedded CSS for a
simple professional presentation. Escape every dynamic text value before inserting it into HTML.
Use fixed-layout column definitions for Candidate Rubric Details and each Case results table.
Reserve at most 25% of the rubric table width for Evidence citation and distribute the remaining
width among the identifier, rank, total, criterion, weight, and score columns. Assign explicit
widths to case-result columns so status, score, reason, failure category, and counts remain legible.
Wrap long cell content and retain horizontal scrolling for tables on narrow viewports.
Do not include scripts, external resources, candidate emails or source IDs, fixture data, job
descriptions, full candidate profiles, explanations, prompts, raw model/evaluator responses,
exception messages, vector values, or credentials. Citation text is included only in rubric records.

Verify the privacy boundary separately for each serialized format. Report-writer tests must assert
that HTML output, as well as JSON output, includes the requested criterion citations and omits
candidate names, emails, source IDs, position content, full profile evidence, prompts, explanations,
model/evaluator responses, vectors, and credentials. Verify HTML escaping for citation text. A
JSON-only serialization assertion does not verify the HTML report.

Include dataset revision/checksum, run ID, UTC start/end time, mode, retrieval/ranking cutoffs,
fixed relevant categories, model identifiers when available, evaluator identity, matching configuration,
fixture coverage counts, rubric records, and whether integrations were live or deterministic
adapters. Do not include job descriptions, candidate emails, source candidate IDs, fixture data,
full candidate profiles, explanations, prompts, raw model/evaluator responses, exception messages,
vector values, or credentials. Rubric citation text is the only candidate evidence retained and
makes the reports sensitive artifacts. Logs include only run ID, stage, opaque job ID, bounded
outcome, and sanitized error category.

If all selected cases fail, mark the run `FAILED`. If at least one case completes and at least one
fails, mark it `PARTIAL`. If every case completes, including cases with not-applicable metrics,
mark it `COMPLETED`. A failure writing either report format makes the invocation unsuccessful and
is reported as `REPORT_WRITE_FAILED` without raw exception details. A cleanup failure marks the run
`FAILED`, even if metrics completed, and must be recorded if the report can still be written.

A case is `FAILED` if any selected stage for that case has status `FAILED`. Otherwise, it is
`COMPLETED` when each selected stage is either `COMPLETED` or `NOT_APPLICABLE`; unselected stages
do not affect case status. Thus, a case with retrieval completed but ranking failed is failed, and
a case with successful empty retrieval plus not-applicable ranking/explanation is completed. Run
status counts these case outcomes; a run-level cleanup failure overrides the aggregate to
`FAILED`.

## 7. Failure Handling and Isolation

- Invalid dataset, fixture corpus, mode, configuration, or missing fixture coverage fails
  preflight before creating a collection or calling a model.
- Qdrant unavailability or retrieval errors produce retrieval failures, not successful empty
  retrievals.
- Ranking errors, malformed outputs, duplicate candidate IDs, or incomplete ranker output produce
  ranking failures; calculate no NDCG from them.
- An unavailable evaluator or invalid evaluator response produces an explanation-stage failure;
  it does not lower the explanation pass rate.
- A case failure does not prevent independent cases from running where shared dependencies remain
  available.
- Do not log provider exception text or any raw benchmark/model inputs. Use bounded categories such
  as `DATASET_INVALID`, `FIXTURE_MISSING`, `RETRIEVAL_UNAVAILABLE`, `RANKING_FAILED`,
  `EVALUATOR_FAILED`, `REPORT_WRITE_FAILED`, and `CLEANUP_FAILED`.
- Never read or mutate production MongoDB or Qdrant resources. Never create, update, or delete
  production candidate, position, or vector records. Refuse a configured evaluation resource name
  that matches the production name.
- Evaluation is opt-in. Normal application startup, health checks, matching endpoints, and
  production metrics do not depend on evaluation configuration or services.

## 8. Verification Mapping

| Requirement     | Design verification                                                                                                                                                               |
|-----------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| FR01, AC01      | `GoldenSetLoaderTest`, `CandidateFixtureLoaderTest`, and `EvaluationHarnessTest` cover structure, joins, and rejection before vector-store invocation. |
| FR02, AC02–AC03 | `EvaluationMetricCalculatorTest` and `RetrievalEvaluationRunnerTest` cover fixed relevant categories, Recall@20, empty relevant sets, and macro aggregation. |
| FR03, AC04      | `EvaluationMetricCalculatorTest`, `RankingEvaluationRunnerTest`, and `EvaluationHarnessTest` cover graded gain, cutoff, judged candidates, conditional pools, and empty retrieval. |
| FR03a, AC04a    | Match-band classifier, ranking runner, report factory, and HTML/JSON report tests cover thresholds, joins, coverage, matrix cells, per-band metrics, exclusions, and aggregates. |
| FR04, FR04a, AC05–AC06 | Explanation and report tests cover evaluator request construction, score-band summaries, outcome aggregation, and unusable or failed evaluator responses. |
| FR05, AC07      | `EvaluationReportWriterTest` and `EvaluationHarnessTest` cover matching JSON/HTML rubric records, opaque per-case aliases, citation inclusion/escaping, identity exclusion, sibling paths, statuses, and report failures. |
| FR06, AC08      | `CandidateMatchingEvaluationIT`, the `evaluation` Failsafe profile, and `EvaluationVectorStoreManagerTest` cover opt-in execution and collection isolation. |
| BR06, AC09      | The golden-set schema example in `01-requirements.md` documents the requested future-data shape. |

## 9. Design Boundaries

- Do not modify production matching behavior, prompts, endpoints, or response contracts to improve
  evaluation scores.
- Do not use production candidate or position data or production vector collections as the
  evaluation corpus.
- Do not use Spring AI evaluator output as the human relevance label or as a substitute for
  Recall@20/NDCG@5.
- Do not include identifying data in reports or logs. Raw evidence may appear only as rubric
  citation text in reports, under per-job opaque aliases; citation-bearing report artifacts are
  sensitive. Keep emails out of evaluation output and logs, and use synthetic checked-in fixtures.
- Do not run a live benchmark in the default Maven lifecycle.
- Do not add historical golden records or candidate fixtures without user-provided or user-approved
  data.

## 10. Implementation Boundaries and Current Prerequisites

- Evaluation implementation classes and deterministic unit tests are in
  `src/test/java/net/wowdev/ai/resume/matcher/evals`; they are not packaged in the production
  artifact. `CandidateMatchingEvaluationIT` is selected only by the Failsafe `evaluation` profile.
- The report writer creates parent directories and writes both formats through temporary files
  before replacing their destinations. Its exceptions expose only the bounded report-write
  category. The HTML path is derived from the configured JSON report path.
- A live run requires an approved fixture corpus that resolves every required golden candidate
  join. The bundled corpus currently has 33 fixture records and resolves all 50 expected-candidate
  references across six case records. Corpus provenance/approval remains unconfirmed for a live
  evaluation.
- Deterministic tests verify stage orchestration and failure behavior. The current live profile run
  completed with the configured model and Qdrant services against the supplied fixture corpus.
  Results describe only this six-case benchmark and do not establish broader model performance.

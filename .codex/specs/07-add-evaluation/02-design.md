# Technical Design: Add Evaluation

- **Status:** [ ] Draft | [x] Approved for Implementation
- **Author/Agent:** @architect
- **Reference Spec:** `01-requirements.md`

## 1. Architecture

Implement evaluation as an explicit Maven-driven integration-test workflow, not as part of normal
application startup or a production HTTP endpoint. The evaluation harness loads a versioned,
synthetic benchmark from test resources, validates it, invokes the existing matching components,
calculates offline metrics, and writes a privacy-safe JSON report under `target/evaluation/`.

Reuse the production `CandidateSemanticRetriever`, `CandidateMatchRanker`,
`CandidateMatchAggregator`, `CandidateMatchPromptBuilder`, and response validation path where
applicable. Ranking-only cases pass their fixed candidate pools directly through the ranker and
aggregator. Retrieval/full-pipeline cases use a dedicated evaluation Qdrant collection populated
from the synthetic benchmark corpus; this collection is isolated from the configured production
collection and is removed after the run. Candidate objects for evaluation are held in benchmark
fixtures and resolved by benchmark-local IDs; evaluation does not read, create, update, or delete
production MongoDB candidates or positions.

The configured chat model is used for ranking cases. Retrieval cases use the configured embedding
model and Qdrant vector store. A run records the actual model identifiers and matching settings
used. A local deterministic test adapter may be used to verify metric calculation and failure
handling, but its report identifies the adapter and does not claim to be a live model/Qdrant run.

## 2. Invocation and Configuration

Run the integration suite explicitly with a Maven profile:

```text
./mvnw -Pevaluation verify
```

The `evaluation` profile runs the evaluation harness and requires the configured chat/embedding
provider credentials and a reachable Qdrant service for live evaluation. Normal `./mvnw verify`
does not execute the live benchmark and must not require evaluation credentials or Qdrant. The
evaluation profile accepts these system properties, which override the defaults:

| Property                         |                                           Default | Meaning                                         |
|----------------------------------|--------------------------------------------------:|-------------------------------------------------|
| `evaluation.dataset`             | `classpath:evaluation/candidate-matching-v1.json` | Benchmark resource or local file                |
| `evaluation.mode`                |                                            `full` | `retrieval`, `ranking`, or `full`               |
| `evaluation.split`               |                                      `evaluation` | `development` or held-out `evaluation` cases    |
| `evaluation.retrieval-k`         |                                              `20` | Maximum unique candidates returned by retrieval |
| `evaluation.ranking-k`           |                                              `10` | Result cutoff for ranking metrics               |
| `evaluation.relevance-threshold` |                                               `1` | Minimum grade counted relevant for Precision@K  |
| `evaluation.report`              |        `target/evaluation/evaluation-report.json` | Report output file                              |

Cutoffs and threshold must be positive integers. The benchmark path, selected mode, split, and
report path must be valid. Settings are isolated from `candidate.matching.*`; production defaults
are not changed by evaluation configuration.

The evaluation profile supplies a dedicated Qdrant collection name (default
`candidate-matching-evaluation`) and refuses to run if that name equals the configured production
collection. It deletes and recreates only this evaluation collection, inserts the synthetic corpus
for retrieval/full runs, and removes the collection in cleanup. The profile must use a reachable
Qdrant test service and must never point its cleanup operation at the production collection.

## 3. Benchmark Format

Use a versioned JSON document with a manifest and cases. The initial dataset is small and entirely
synthetic. IDs are opaque and local to the benchmark. Each case contains a position, a candidate
corpus, a fixed ranking pool, relevance grades for all corpus candidates, and a split designation.
Candidate objects use only the structured fields needed by the existing ranker; they contain no
email, real name, resume source text, or production identifier. The corpus and ranking pool refer
to the same candidate objects by benchmark-local ID.

Illustrative shape:

```json
{
  "version": "1.0",
  "relevanceScale": {
    "minimum": 0,
    "maximum": 3,
    "relevantThreshold": 1
  },
  "cases": [
    {
      "caseId": "backend-senior-001",
      "split": "evaluation",
      "position": {
        "jobTitle": "Backend Engineer",
        "requiredQualifications": "..."
      },
      "candidates": [
        {
          "candidateId": "candidate-a",
          "skills": "...",
          "experiences": []
        }
      ],
      "rankingPool": [
        "candidate-a"
      ],
      "relevance": {
        "candidate-a": 3
      }
    }
  ]
}
```

The format validator checks supported version, unique case and candidate IDs, valid split names,
non-empty ranking pools, references to existing corpus candidates, a relevance grade for every
candidate in the corpus, integer grades within the declared scale, and a positive relevant
threshold within that scale. Invalid benchmark structure fails before external services are
called. A candidate may be outside a case's ranking pool while remaining in its retrieval corpus.

## 4. Evaluation Flow

1. Load the selected dataset and validate the whole document before creating external resources.
2. Select only cases in the configured split and validate that at least one case is selected.
3. Capture a run start time, unique run ID, benchmark version, mode, split, cutoffs, threshold,
   model identifiers, and matching configuration.
4. For retrieval/full modes, initialize the isolated Qdrant evaluation collection from the
   selected cases' synthetic corpus and run the production semantic retriever for each position.
   Map vector metadata back to benchmark candidate IDs and cap the result at retrieval K.
5. For ranking mode, pass the case's fixed `rankingPool` candidates to the production ranker. For
   full mode, pass only retrieved candidates that resolve to the benchmark corpus into the
   production ranker. A retrieval miss is not added to the ranker's input.
6. Run the existing chunk ranker and aggregator. Evaluate the resulting ordered candidate IDs;
   calculate all metrics from candidate IDs, returned order, and human relevance labels.
7. Record case-level metrics or a sanitized failure category, then calculate aggregate metrics
   from successful applicable cases only. Include applicable, failed, and not-applicable case
   counts so exclusions are visible.
8. Write the report, then remove the isolated evaluation collection in a `finally` cleanup path.
   If cleanup fails, mark the run failed and report a safe cleanup error category.

Retrieval-only mode does not call the LLM. Ranking-only mode does not call Qdrant. Full mode reports
both stages independently. Ranking metrics in full mode are explicitly conditional on the retrieved
pool. If retrieval returns no candidates, record a successful empty retrieval and not-applicable
ranking metrics; distinguish that from a retrieval failure.

## 5. Metric Definitions and Aggregation

- **Recall@K:** for a case, count of retrieved candidates with grade greater than zero divided by
  the count of grade-greater-than-zero candidates in that case's corpus. The retrieved list is
  capped at retrieval K. If the denominator is zero, the metric is not applicable.
- **NDCG@K:** use the graded relevance values of the returned ranking up to ranking K. Compute DCG
  as `sum((2^grade - 1) / log2(rank + 1))` for one-based ranks; compute ideal DCG from all
  candidates available to ranking, sorted by descending grade, truncated at K. If ideal DCG is
  zero, the metric is not applicable.
- **Precision@K:** among the first K ranked results, count grades greater than or equal to the
  declared relevance threshold and divide by K. If fewer than K candidates are available, divide
  by the number returned (zero returned candidates makes the metric not applicable).
- **Aggregate:** report macro averages, giving each successful applicable case equal weight.
  Report the number of cases included beside each aggregate. Do not combine metrics into a single
  score and do not treat failed or not-applicable cases as zero.

For full-pipeline NDCG, the ideal ranking is calculated only from candidates actually supplied to
the ranker. This makes the ranking score conditional and keeps retrieval quality separately
visible. Also report counts of benchmark-relevant candidates present in the corpus, retrieved,
and supplied to ranking where applicable.

## 6. Report Format and Privacy

Write one JSON report containing run metadata, aggregate metrics, per-case records, failed case
categories, and a final status of `COMPLETED`, `PARTIAL`, or `FAILED`. Each case record uses only
its opaque `caseId` and numeric counts/scores or a bounded failure category. Report metrics as
numbers from 0 to 1 with a documented precision of four decimal places; use JSON `null` and a
status/reason field for not-applicable metrics.

The report includes benchmark version, run ID, UTC start/end timestamps, mode, split, run status,
selected case counts, cutoffs, relevance threshold, model identifiers where available, chunk size,
pool cap, max-results setting, and whether live Qdrant/model integrations or deterministic
adapters were used. Do not include raw inputs, candidate IDs, position/candidate values, emails,
prompts, model responses, exception messages, vector data, or credentials. Logs use the run ID,
stage, bounded outcome, opaque case ID, and sanitized error category only.

If every selected case fails, mark the run `FAILED`. If at least one completes and at least one
fails, mark it `PARTIAL`. If all selected cases complete, including cases with explicitly
not-applicable metrics, mark it `COMPLETED`. A report write failure is a non-successful invocation.

## 7. Failure Handling and Boundaries

- Validate the entire benchmark and evaluation settings before contacting Qdrant or the model.
- A failure in a case does not prevent remaining independent cases from running; record the case
  failure and continue where the external resource remains usable.
- A service-wide dependency failure may cause subsequent cases using that dependency to fail; keep
  each case outcome visible and finish the report when possible.
- Do not calculate a ranking metric from missing, malformed, duplicate, or partial ranker output.
- Do not log exception messages from provider calls because they may contain user or request data;
  report a bounded category such as `RETRIEVAL_UNAVAILABLE`, `RANKING_FAILED`, or
  `REPORT_WRITE_FAILED`.
- Cleanup only the dedicated evaluation Qdrant collection. Never create, update, or delete
  production candidate, position, or vector records.
- Evaluation is opt-in. Normal application startup, health checks, matching endpoints, and
  production metrics do not depend on evaluation settings or services.

## 8. Verification Mapping

| Requirement      | Design verification                                                                                                                          |
|------------------|----------------------------------------------------------------------------------------------------------------------------------------------|
| FR01, AC07       | Unit tests validate version, IDs, references, split, labels, grades, and thresholds; malformed benchmark fails before dependency invocation. |
| FR02, AC01, AC10 | Maven profile/invocation tests verify evaluation is opt-in and does not run during normal startup or matching.                               |
| FR03, AC02, AC06 | Metric tests cover Recall@K, corpus denominator, empty relevant set, and cutoff behavior.                                                    |
| FR04, AC03, AC05 | Metric tests cover graded NDCG@K, Precision@K threshold, and rank ordering from human labels.                              |
| FR05, AC04       | Full-flow tests verify retrieval and conditional ranking results are reported separately.                                                    |
| FR06, AC08, AC09 | Report tests verify metadata, aggregate and per-case outputs, statuses, safe failure categories, and absence of sensitive values.            |
| FR07, AC07       | Configuration tests verify defaults, overrides, validation, and isolation from production matching properties.                               |
| FR08, AC10       | Startup and service tests verify failures are isolated and evaluation has no production data mutations.                                      |

## 9. Design Boundaries

- Do not add a production evaluation endpoint, startup runner, UI, dashboard, or custom telemetry.
- Do not change the matching prompt, retrieval semantics, ranking algorithm, aggregation rules,
  production response contract, or match-percentage meaning as part of evaluation.
- Do not use production candidate or job-offer records in the benchmark or evaluation environment.
- Do not include real personal data, content-bearing IDs, model input/output, or vectors in the
  checked-in benchmark, logs, or reports.
- Do not run live evaluation as part of the default Maven test lifecycle.

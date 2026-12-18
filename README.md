# Resume Matcher

Resume Matcher helps recruiters find candidates whose resumes fit an open position. It addresses
the practical problem of searching a growing set of resumes and comparing candidates against a
position without manually opening every file. It provides a searchable candidate catalogue, job
offer management, and an evidence-oriented ranked shortlist.

## How it works

The application watches a local folder for PDF resumes. It extracts text, cleans it, uses an LLM to
structure candidate details, validates the result, stores candidate records in MongoDB, and creates
embeddings in Qdrant. When a recruiter requests matches, the application builds a semantic search
query from the position title, job description, and required qualifications, embeds that query,
retrieves semantically related candidate records, and asks an LLM to rank candidates using the
supplied profile and position evidence. Matching is performed in chunks, and results are returned
through the Open Positions UI.

The weighted rubric total determines result order and the match band shown in the candidate list.
The list shows only the band label, not the numeric score. Candidate match details show the
weighted total and rubric evidence. The score is an evidence-based aid for review, not a hiring
decision.

## Technologies

- Java 21 and Spring Boot 4.2
- Spring AI 2.1 for OpenAI chat and embeddings, PDF document reading, and Qdrant integration
- MongoDB for candidate and job-offer records
- Qdrant for candidate vector storage and semantic retrieval
- A static JavaScript UI served by Spring Boot, with Bootstrap styling
- Spring Boot Actuator, Micrometer Prometheus metrics, and OpenTelemetry export
- Maven Wrapper for builds and tests

## What it does not do

- It does not make hiring decisions or guarantee that extracted or model-generated information is
  factually complete. Recruiters should review the source resume and evidence.
- It does not make hiring decisions or treat the weighted rubric score as a probability.
- It does not OCR scanned PDFs; resumes need machine-readable text.
- It does not source resumes or automatically import job offers. Resumes are supplied through the
  configured folder, and job offers are managed in the application.
- It does not provide authentication, authorization, or a multi-tenant security boundary.
- It does not provision or operate MongoDB, Qdrant, Grafana, Prometheus, or an OpenTelemetry
  Collector for a deployment.

## Architectural design

The Spring Boot application is the agent harness: it receives match requests, loads the selected
position, coordinates semantic retrieval and candidate resolution, sends bounded candidate chunks
to the ranking model, and assembles the response. The model provides evidence-grounded rankings;
the harness owns retrieval, request flow, validation, and result assembly. Resume ingestion runs as
a
separate pipeline and prepares candidate records and embeddings for matching.

![Resume Matcher architecture, including the matching agent harness, resume ingestion pipeline, data stores, and observability flow](docs/architecture.svg)

The diagram shows the main application components and their external dependencies. MongoDB and
Qdrant store different parts of the candidate data: profile records live in MongoDB, while vectors
support semantic retrieval in Qdrant. Observability export is separate from the match request path.

## Main architecture components

The application is organized around the request and ingestion flows shown above. Spring-managed
controllers handle HTTP boundaries, services coordinate use cases, and repository and integration
components isolate persistence and external systems.

| Component | Responsibilities | Main implementation characteristics |
|-----------|------------------|--------------------------------------|
| **Web UI and REST API** | Let recruiters browse candidates and job offers, manage positions, and request candidate matches. | A static JavaScript UI is served by Spring Boot. REST controllers expose focused endpoints and map requests and responses through DTOs; controller advice converts expected failures into API error responses. |
| **Job-offer and candidate services** | Validate and manage job offers, and provide candidate details and paginated summaries. | Services hold use-case logic while repository interfaces separate it from MongoDB. Candidate summary queries project only the fields needed by the list view and use stable sorting and pagination. |
| **Candidate matching** | Find a candidate pool for a position, rank candidates, and return an ordered shortlist with scores, criterion evidence, and explanations. | `CandidateMatchService` coordinates the stages. `CandidateSemanticRetriever` abstracts retrieval; `CandidatePoolResolver` resolves normalized emails from MongoDB and applies a configured pool cap. `CandidateMatchRanker` sends bounded chunks to Spring AI `ChatClient` using structured output, and `CandidateMatchAggregator` merges and deterministically orders the results. `RubricWeightsResolver` validates request weights or supplies configured defaults. |
| **Resume ingestion** | Turn incoming PDFs into validated candidate profiles and searchable vectors. | A startup scan and `WatchService`-based directory watcher feed a deduplicating queue. A readiness gate waits for completed file writes; extraction, cleanup, LLM structuring, validation, and experience calculation run as explicit stages. The pipeline logs stage outcomes without logging resume contents. |
| **Persistence and vector search** | Store candidate and job-offer records, and support semantic candidate retrieval. | MongoDB is accessed through repository abstractions and Spring Data `MongoTemplate`. Qdrant stores vectors generated from structured candidate fields. `CandidateStoreCoordinator` snapshots the prior state and attempts rollback when updating MongoDB and Qdrant cannot complete in sequence, since the stores do not share a transaction. |
| **Configuration and observability** | Configure model, storage, ingestion, and matching behavior; provide operational signals. | Spring Boot configuration binds settings from YAML and environment variables. Actuator and Micrometer expose metrics, OpenTelemetry exports traces and logs, and an observation filter removes configured high-cardinality AI and vector-search attributes to reduce sensitive data exposure. |

The main online matching path is synchronous: the API request loads its position, retrieves candidate
emails, resolves candidate records, ranks the bounded pool in chunks, then assembles the response.
Resume ingestion is a separate background flow started by the application and can be disabled with
`RESUME_INGESTION_ENABLED`. Offline evaluation lives in the test sources and is described in the
[Evals](#evals) chapter.

Each successful matching response includes request information for that search. The Open Positions
UI presents it in a collapsible **Request Information** section beside the collapsible
**Matching Candidates** results section. Request Information starts collapsed; matching results
start expanded. It shows RAG and LLM input/output token usage and aggregate operation durations in a
14px monospaced table. RAG token usage is shown as unavailable when the embedding provider supplies
no usage metadata; values are not estimated from query text. A separate table shows estimated LLM
input, output, and total costs in USD. Token totals are not reported. When a successful search finds
no candidates, the existing “No matching candidates found.” modal is shown, the candidate list stays
hidden, and the completed Request Information remains available to expand.

## Rubric Weighted Rankings

The ranking approach evaluates each candidate against four independent criteria: required skills,
years of experience, professional experience, and certifications. Each criterion gets an integer
raw score from 0 to 5, plus an evidence citation. Effective weights are percentages that sum to 100.
Defaults are configurable in `application.yaml` (35/15/30/20); a match request can supply a
complete custom weight set. Missing evidence is treated as unknown and receives a zero rubric
score.

For each criterion, the prompt defines the weighted score as `(rawScore / 5) * weight`, rounded to
one decimal using half-up rounding. The weighted total is the sum of the four rounded criterion
scores. It determines candidate order and the match band label and background color in the
Matching Candidates list. The list shows only the label: `no match` for 0–50 in red, `low match`
for 51–70 in orange, `good match` for 71–85 in yellow, and `strong match` for 86–100 in green.
The numeric weighted total remains available in candidate match details.

### Example

Suppose a candidate receives these raw scores with the default weights:

| Criterion               |  Weight | Raw score | Weighted score |
|-------------------------|--------:|----------:|---------------:|
| Required skills         |      35 |       4/5 |           28.0 |
| Years of experience     |      15 |       3/5 |            9.0 |
| Professional experience |      30 |       5/5 |           30.0 |
| Certifications          |      20 |       2/5 |            8.0 |
| **Total**               | **100** |           |       **75.0** |

The list displays **good match** with a yellow badge, because `weightedTotalScore` is 75.0. Its
badge and list order are both based on that weighted total; the numeric total is shown in match
details.

The flow is implemented by these matching classes:

- `CandidateMatchRequest` carries optional request-specific criterion weights.
- `RubricWeightsResolver` applies configured defaults when weights are omitted and validates that
  custom values contain all four criteria and sum to 100. `RubricWeights` represents the effective
  weights passed through the matching flow.
- `CandidateMatchService` coordinates position loading, retrieval, candidate resolution, ranking,
  and aggregation. Its semantic retrieval query joins the nonblank position title, job description,
  and required qualifications with spaces; company, experience, location, and allocation fields are
  not included in that query. It records success or failure outcomes for each matching stage.
- `CandidateMatchPromptBuilder` supplies the effective weights and structured position/candidate
  data to the ranking prompt.
- `CandidateMatchRanker` chunks the candidate pool and uses Spring AI `ChatClient` structured output
  to obtain typed ranking items. It runs chunk requests concurrently and maps the returned rubric
  values into `CandidateChunkRanking` and `CandidateRubricScore`.
- `RubricBreakdown` and `RubricCriterionScore` carry per-criterion weights, raw and weighted scores,
  and citations. `CandidateRubricScore` carries the weighted total and breakdown.
- `CandidateMatchAggregator` combines chunk results, orders
  candidates by weighted total (then required-skills and experience raw scores, then candidate ID),
  and assigns final ranks.

Structured output maps directly to typed data; the ranker does not call a separate response
validator. The instructions and response types are defined by the ranking prompt and matching
classes, while the aggregator owns cross-chunk ordering and final ranks.

## Resume Ingestion

Resume ingestion turns a PDF into a validated candidate record and searchable vector data. The
pipeline is staged so incomplete files are not read too early, model output is checked before it is
stored, and MongoDB and Qdrant remain in sync if a write fails.

1. **Prepare and discover PDFs.** `ResumeIngestionRunner` creates the `handled` and `error`
   directories, ensures MongoDB has a unique candidate-email index, checks the Qdrant email index,
   then starts `ResumeDirectoryWatcher`. The watcher scans existing files at startup and listens for
   new or changed PDFs. This handles both files already present and files added while the app runs.
2. **Queue each file once and wait for it to finish.** `ResumeIngestionQueue` deduplicates paths that
   are already in flight and processes work on a single virtual thread. `ResumeFileReadinessGate`
   waits until a PDF is stable and readable so a file still being copied is not parsed prematurely.
3. **Extract usable text.** `ResumePdfTextExtractor` reads PDF text, and `ResumeTextCleaner` removes
   unusable formatting. The pipeline stops when no usable text remains. This avoids sending empty or
   broken input to the extraction model.
4. **Create and normalize candidate data.** `CandidateDataExtractor` uses the extraction prompt and
   chat model to turn resume text into structured candidate data. `CandidateDataValidator` checks
   and normalizes that result into the `Candidate` model. `ExperienceDurationCalculator` derives total
   experience from valid experience periods, while retaining the supplied fallback when periods
   cannot be parsed. These steps give matching consistent fields without treating unchecked model
   output as a candidate record.
5. **Persist the record and vectors together.** `CandidateStoreCoordinator` snapshots the existing
   MongoDB candidate and Qdrant vectors, replaces the candidate record, and writes the new Qdrant
   vectors. `CandidateEmbeddingDocumentBuilder` creates vector documents from structured candidate
   data. The snapshots allow the coordinator to roll back the completed store write if the other
   store fails, which is important because MongoDB and Qdrant do not share one database transaction.
6. **Move the source file and report the outcome.** `CandidateResumeProcessor` coordinates the
   pipeline and storage. `ResumeFileMover` moves successful PDFs to `handled/` and failed PDFs to
   `error/`. If a partial store update cannot be rolled back, the processor logs that manual recovery
   may be needed. `ResumeIngestionStageLogger` records stage outcomes without logging resume text.

`ResumeIngestionProperties` controls the watched directory and file-stability intervals. Set
`RESUME_INGESTION_ENABLED=false` to disable ingestion. The folder accepts regular PDF files directly
inside the configured input directory; subdirectories are reserved for processed files. The reader
extracts embedded PDF text and does not perform OCR on scanned images.

## Evals

The evaluation harness measures the matching pipeline against a fixed recruiter-labeled golden set.
It is intended to show how well the system retrieves and ranks candidates for known job cases, and
whether its explanations are relevant to the job and candidate evidence. These results support
engineering review; they do not make or replace a hiring decision.
Each golden candidate uses a recruiter-assigned `relevanceBand`: `no match`, `low match`,
`good match`, or `strong match`. The band is the independent human judgment used by retrieval and
ranking evaluations; it is not derived from the agent's weighted rubric score.

### What is evaluated

The harness selects retrieval, ranking, explanation, or all mode. Modes select which metrics are
reported; they do not guarantee every underlying computation is isolated. Explanation mode runs the
ranker to generate candidate explanations, then reports the explanation metric without reporting
ranking metrics. `all` runs retrieval and ranks the retrieved candidates.

1. **Semantic retrieval** checks whether candidates judged relevant appear in the retrieved pool.
   Its primary metric is Recall@K. Any recruiter-labeled candidate in a band other than `no match`
   (`low match`, `good match`, or `strong match`) counts as relevant.
2. **Ranking** checks whether candidates are ordered in line with graded recruiter relevance labels.
   Its metric is nDCG@K using direct ordinal grades from the recruiter bands: `no match` = 0,
   `low match` = 1, `good match` = 2, and `strong match` = 3. The corresponding gains are 0, 1, 3,
   and 7.
3. **Explanation relevance** checks model-generated match explanations with Spring AI's
   `RelevancyEvaluator`. It reports the proportion of evaluated explanations that pass.
4. **Match-band accuracy** compares each returned candidate's agent band with the recruiter band
   for that candidate and job. It reports exact accuracy, label coverage, unjudged returned
   candidates, labeled candidates not returned, a four-by-four confusion matrix, and per-band
   precision, recall, and F1. This metric is reported per case in ranking and all modes; explanation
   mode runs ranking only to produce explanations and does not report ranking metrics.
5. **Rubric outputs** include per-candidate rank, weighted total, criterion weights, raw and
   weighted scores, and evidence citations in the JSON and HTML reports. The reports also include
   descriptive counts for returned score bands. Candidate names, emails, and source IDs are omitted;
   reports use opaque per-job candidate aliases. Citation text can contain personal data, so treat
   report files as sensitive artifacts. These are diagnostic outputs, not rubric accuracy measures;
   human raw-score labels for all four criteria are needed to evaluate accuracy.

Per-case results include stage status and applicable metrics. Retrieval and ranking aggregates are
macro-averages over applicable job cases. Explanation pass rate aggregates successful candidate
explanation evaluations. Metrics without usable labels or results are reported as not applicable
rather than counted as zero.

### Reading the results

#### Recall@20

Recall@20 is the fraction of recruiter-labeled candidates in `low match`, `good match`, or
`strong match` that appeared in the top 20 retrieved candidates. `No match` labels are excluded.
For example, if a case has 10 relevant candidates and retrieval returns 7 of them, its Recall@20 is
`7 / 10 = 0.7000`. A low value suggests checking the candidate corpus, resume text used for search,
or query construction. A successful search that returns no candidates has recall `0` when the case
has relevant labels; a case with no relevant labels is `N/A`.

#### nDCG@5

nDCG@5 measures whether the ranking places stronger recruiter-labeled candidates closer to the top.
The bands map to grades 0–3 (`no match`, `low match`, `good match`, `strong match`) and gains 0, 1,
3, and 7. Gains near the top count more than gains lower down. For example, for one `strong`, one
`good`, and one `low` candidate, the ideal order has DCG `7 + 3/log2(3) + 1/log2(4) = 9.3928`.
If the agent returns them in `good`, `strong`, `low` order, DCG is
`3 + 7/log2(3) + 1/log2(4) = 7.9165`, so nDCG@5 is `7.9165 / 9.3928 = 0.8428`. A value closer
to `1` means closer to the ideal order for the candidates judged in that case. Unjudged candidates
do not contribute to DCG or ideal DCG.

#### Match-band accuracy

For each evaluation case, exact match-band accuracy is the fraction of returned candidates with a
recruiter label whose agent band exactly matches that label. For example, if 10 returned candidates
have recruiter labels and 7 agent bands agree, accuracy is `7 / 10 = 0.7000` (70%). The agent band
uses the same weighted-total thresholds as the matching response and UI, applied before rounding:
below 51 is `no match`, 51 to below 71 is `low match`, 71 to below 86 is `good match`, and 86 or
above is `strong match`.

The report also includes label coverage. If a job case has 15 recruiter-labeled candidates and 10
were returned, coverage is `10 / 15 = 0.6667`. The five labeled candidates not returned are shown
separately; they are not counted as agent `no match` predictions. Returned candidates without a
recruiter label are unjudged and excluded from accuracy and the confusion matrix.

The four-by-four confusion matrix uses recruiter bands as rows and agent bands as columns. It shows,
for example, how many recruiter-labeled `strong match` candidates the agent predicted as `good
match`. Per-band precision is the fraction of predictions for that band that are correct; recall is
the fraction of actual recruiter labels for that band that the agent identified; F1 is
`2 * true positives / (predictions + actual labels)`. A band with no predictions and no actual
examples is `N/A`; when examples exist but none are classified correctly, the applicable metric is
zero.
Cases without returned labeled candidates, and ranking failures, have no accuracy score. The
aggregate is a macro-average over applicable cases, so each request contributes equally regardless
of its number of labeled candidates.

#### Explanation pass rate

Explanation pass rate is the fraction of usable Spring AI `RelevancyEvaluator` results that pass.
For example, 4 passing explanations out of 5 evaluated gives `4 / 5 = 0.8000`. Evaluator failures
are reported separately and excluded from the pass-rate denominator; a case with any evaluator
failures is marked failed. Review the explanations and their cited evidence as well as the rate,
since the evaluator is an automated relevance check.

#### Rubric details (descriptive, not a metric)

Reports include each returned candidate's weighted total, criterion weights and scores, and citation
text for inspection. A distribution such as 10 `strong match`, 2 `good match`, and 1 `low match`
describes the agent's outputs; it does not show whether those scores are correct. The golden set
contains recruiter relevance bands, not human labels for the four rubric criteria, so it cannot be
used to calculate rubric score accuracy.

#### Reading aggregate values and statuses

Recall@20 and nDCG@5 are macro-averages over applicable successful cases, so each case contributes
equally. Match-band accuracy is also macro-averaged across applicable successful ranking cases.
For example, case recalls of `0.5000` and `1.0000` produce an aggregate of
`(0.5000 + 1.0000) / 2 = 0.7500`, regardless of how many candidates each case contains. Explanation
pass rate averages successful candidate-level evaluations. Read each aggregate alongside per-case
metrics, failure counts, and `N/A` statuses: an inapplicable case is not a zero, and an aggregate can
hide a weak case or a stage failure.

These metrics describe behavior on the current labeled examples and configured model, not general
performance on every role or labor market. They do not establish fairness, factual correctness,
causal suitability, or production quality by themselves. Compare reports across controlled changes
to the dataset, model, prompts, and matching configuration, and review important individual cases.

### Implementation and execution

The evaluation code lives under `src/test/java/.../evals`; the default recruiter golden set and
candidate fixtures are under `src/test/resources/evals`. The harness loads the labeled job cases
and candidate fixtures, builds vectors in a dedicated Qdrant evaluation collection, runs the
selected stages, and writes JSON and HTML reports. The evaluation collection is configured
separately and is rejected if it matches the production collection. Reports include run metadata
and configuration to support interpretation and comparison.

The bundled fixture corpus currently has 33 candidate records. The golden set has 50
expected-candidate references across six case records, and every reference resolves to a fixture.
The evaluation profile has completed successfully with the configured model and Qdrant services.
These results describe the supplied fixture corpus and do not establish performance on broader
candidate populations.

Run the full evaluation with Maven Failsafe:

```sh
mvn -Pevaluation verify
```

The profile defaults to `evaluation.mode=all`; it can be set to `retrieval`, `ranking`, or
`explanation` to run one stage. Key settings include `evaluation.dataset`,
`evaluation.candidate-fixtures`, `evaluation.retrieval-k` (default 20),
`evaluation.ranking-k` (default 5),
`evaluation.qdrant-collection` (default `candidate-matching-evaluation`), and
`evaluation.report` (default `target/evaluation/evaluation-report.json`). The HTML report is
written alongside the JSON report. The run requires the configured model and Qdrant services and
credentials used by the application.

### Possible additions

The current harness focuses on retrieval, ranking, and explanation relevance. Further evaluation
could cover resume-ingestion extraction accuracy against labeled resume fields, robustness to
resume and job-description variations, latency and cost, and operational failure recovery. It
could also add slice analysis across role types and other relevant groups, plus explicit checks for
fairness, evidence grounding, and explanation faithfulness. Such additions would need suitable
reference data and clearly defined criteria before their results could be interpreted reliably.

## Configuration

The primary configuration is [
`src/main/resources/application.yaml`](src/main/resources/application.yaml).
The application also imports an optional `.env` file from the project root. Environment variables
override the YAML defaults.

| Setting                                 | Default                               | Purpose                                                                                                          |
|-----------------------------------------|---------------------------------------|------------------------------------------------------------------------------------------------------------------|
| `OPENAI_API_KEY`                        | Required                              | OpenAI chat and embedding access.                                                                                |
| `CANDIDATE_MATCHING_MODEL`              | `gpt-6-luna`                          | Chat model used for resume extraction and candidate ranking.                                                     |
| `QDRANT_HOST` / `QDRANT_PORT`           | `localhost` / `6334`                  | Qdrant gRPC endpoint.                                                                                            |
| `QDRANT_COLLECTION`                     | `candidate-resumes`                   | Qdrant collection name. Automatic schema initialization is disabled.                                            |
| `MONGODB_HOST` / `MONGODB_PORT`         | `localhost` / `27017`                 | MongoDB endpoint.                                                                                                |
| `MONGODB_DATABASE`                      | `resume_matcher`                      | MongoDB database.                                                                                                |
| `MONGODB_USERNAME` / `MONGODB_PASSWORD` | `admin` / `secretpassword`            | MongoDB credentials.                                                                                             |
| `MONGODB_AUTHENTICATION_DATABASE`       | `admin`                               | MongoDB authentication database.                                                                                 |
| `RESUME_INGESTION_ENABLED`              | `true`                                | Enables the startup folder scan and resume watcher.                                                              |
| `RESUME_INGESTION_INPUT_DIRECTORY`      | `/home/wagner/Documents/work/resumes` | Folder watched for incoming PDF resumes. Must exist and be readable.                                             |
| `RESUME_INGESTION_STABILITY_INTERVAL`   | `PT2S`                                | How long a PDF must remain unchanged before processing.                                                          |
| `RESUME_INGESTION_STABILITY_TIMEOUT`    | `PT5S`                                | Maximum wait for a PDF to finish being written.                                                                  |
| `candidate.matching.chunk-size`         | `5`                                   | Candidates sent in one ranking request.                                                                          |
| `candidate.matching.pool-cap`           | `20`                                  | Maximum retrieved candidate pool.                                                                                |
| `candidate.matching.max-results`        | `10`                                  | Maximum matches returned.                                                                                        |
| `candidate.matching.temperature`         | `0`                                   | OpenAI ranking-call temperature, from 0 through 2.                                                               |
| `candidate.matching.top-p`              | `1`                                   | OpenAI ranking-call nucleus sampling value, from 0 through 1.                                                     |
| `candidate.matching.seed`               | `666666`                              | Integer seed for repeatable ranking requests where supported by the model.                                       |
| `candidate.matching.rubric-weights.required-skills` | `35` | Default required-skills rubric weight. |
| `candidate.matching.rubric-weights.years-of-experience` | `15` | Default years-of-experience rubric weight. |
| `candidate.matching.rubric-weights.professional-experience` | `30` | Default professional-experience rubric weight. |
| `candidate.matching.rubric-weights.certifications` | `20` | Default certifications rubric weight. |
| `candidate.matching.pricing.input-per-million-usd` | `0.10` | LLM input price in USD per million tokens; default for `gpt-6-luna`. |
| `candidate.matching.pricing.output-per-million-usd` | `0.50` | LLM output price in USD per million tokens; default for `gpt-6-luna`. |
| `DEPLOYMENT_ENVIRONMENT`                | `local`                               | Environment metric label.                                                                                        |

LLM costs are calculated from provider-reported input and output usage and the configured prices.
Prices must be non-negative decimal USD values; invalid values fail application startup. RAG
operations are not assigned a monetary cost. The Qdrant integration reports retrieval duration, but
RAG token counts are unavailable when the embedding provider does not return usage metadata.

Spring AI prompt and completion observation logging defaults to disabled through
`CHAT_OBSERVATIONS_LOG_PROMPT` and `CHAT_OBSERVATIONS_LOG_COMPLETION`. Vector-store query/response
observation logging (`VECTORSTORE_LOG_QUERY_RESPONSE`) and tool-content observation are enabled by
default in `application.yaml`; review these settings before handling sensitive data.

## Run locally

Requirements: Java 21, Docker, and an OpenAI API key.

### 1. Start MongoDB and Qdrant

The following commands match the local defaults in `application.yaml`:

```bash
docker run -d --name resume-matcher-mongodb \
  -p 27017:27017 \
  -e MONGO_INITDB_ROOT_USERNAME=admin \
  -e MONGO_INITDB_ROOT_PASSWORD=secretpassword \
  -v resume-matcher-mongo:/data/db \
  mongo:8

docker run -d --name resume-matcher-qdrant \
  -p 6333:6333 -p 6334:6334 \
  -v resume-matcher-qdrant:/qdrant/storage \
  qdrant/qdrant
```

Qdrant's HTTP console is at `http://localhost:6333/dashboard`. The application connects over gRPC
on port `6334`.

### 2. Configure and start the application

Create a `.env` file in the project root:

```properties
OPENAI_API_KEY=your-openai-api-key
RESUME_INGESTION_INPUT_DIRECTORY=./resumes
```

Create the input folder before starting the app. The watcher creates `handled` and `error`
subfolders inside it for processed PDFs.

```bash
mkdir -p ./resumes
./mvnw spring-boot:run
```

The UI is served at `http://localhost:8080`. Create or edit job offers in the UI, place
machine-readable PDF resumes in `./resumes`, and wait for ingestion before requesting matches.
The API provides:

- `GET /api/job-offers` — list open positions
- `POST /api/job-offers` — create a position
- `PUT /api/job-offers/{id}` — update a position
- `DELETE /api/job-offers/{id}` — delete a position
- `POST /api/job-offers/{positionId}/matches` — find matches for a position
- `GET /api/candidates?page=0` — browse candidates
- `GET /api/candidates/{id}` — read candidate details
- `GET /actuator/health` — application health
- `GET /actuator/prometheus` — Prometheus metrics

Run tests with:

```bash
./mvnw test
node --test src/test/js/app.test.mjs
```

### 3. Grafana and observability

For a local Grafana and OpenTelemetry test stack, the repository's getting-started notes use the
Grafana LGTM container:

```bash
docker run -d --name resume-matcher-grafana \
  -p 3000:3000 -p 4317:4317 -p 4318:4318 -p 9090:9090 \
  -v resume-matcher-grafana:/var/lib/grafana \
  grafana/otel-lgtm
```

Open Grafana at `http://localhost:3000`. The application exports metrics in Prometheus format at
`/actuator/prometheus` and sends OTLP metrics, traces, and logs to local collector endpoints on
port `4318`. Grafana datasource and scrape/collector configuration are deployment concerns; this
repository does not provision them. Import
[`resume-matcher-ai.json`](src/main/resources/dashboards/resume-matcher-ai.json) after configuring
a Prometheus datasource that scrapes the application. See
[`src/main/resources/dashboards/README.md`](src/main/resources/dashboards/README.md) for metric
names and dashboard notes.

The application adds `application` and `environment` metric labels. Spring AI instrumentation covers
chat, embedding, vector-store operations, and token usage when the model response provides usage
metadata. Structured logs are emitted by the application, and OpenTelemetry exports traces and logs
to the configured collector. An observation filter removes unapproved high-cardinality AI and
vector-store attributes.

## Local service cleanup

Stop the containers when finished:

```bash
docker stop resume-matcher-mongodb resume-matcher-qdrant resume-matcher-grafana
```

Remove them with `docker rm ...` if desired. Named data volumes persist between runs.

## Application Gaps and Risks

This assessment is based on the current application code and configuration. It describes engineering gaps to address before treating the application as a production service; it is not a security audit or a production load test.

### Security

- **No application authentication or authorization.** The API permits access to candidate details and job-offer operations without a user identity or role checks. Any deployment reachable by untrusted users needs an access-control boundary.
- **No tenant isolation.** Candidate records and job offers are not partitioned by organization or recruiter, so the application does not provide a multi-tenant security boundary.
- **Sensitive personal data needs stronger operational safeguards.** Resumes and extracted profiles contain personal information. The repository does not define encryption, retention, deletion, access auditing, or backup protection policies for MongoDB, Qdrant, or the watched resume directory.
- **Review telemetry content settings before deployment.** Prompt and completion logging default to off, but vector query response logging and tool-content observation are enabled in `application.yaml`. These paths may expose query or candidate-related content in telemetry. Configure privacy-safe defaults and confirm exported data handling.
- **No visible request throttling or input size limits.** Job-offer fields and match requests have required-field validation, but no maximum lengths or API rate limits are evident. Large or repeated requests could consume model quota and application resources.
- **Resume ingestion accepts files from a watched directory without an explicit size or page limit.** Restrict who can write to that directory and consider file size, page count, and parser resource limits to reduce abuse and malformed-file risk.
- **Development credentials are present as defaults.** MongoDB defaults include a username and password. Production deployments should require externally managed credentials and use least-privilege database accounts and protected network connections.

### Scalability

- **Matching is synchronous and request-bound.** Each match request performs semantic retrieval, candidate resolution, one or more model-ranking calls, and aggregation before returning. This holds request resources for the full workflow and makes throughput dependent on model and database capacity.
- **Concurrent chunk ranking is not bounded by a shared application-wide limit.** A virtual thread is started per ranking chunk per request. The candidate pool is capped, which limits work per request, but concurrent requests can still create many simultaneous model calls and exceed provider quotas.
- **Candidate resolution performs sequential database lookups.** Retrieved emails are resolved one at a time, creating a potential latency and database-load bottleneck as the pool cap grows.
- **Ingestion is local and single-worker.** The folder watcher and single-thread queue suit a single application instance, but do not provide shared queue coordination, horizontal worker scaling, or durable work recovery across restarts.
- **Candidate-list pagination uses offset/skip.** This is simple for modest collections, but deep pages can become more expensive as the candidate collection grows.
- **The job-offer catalogue is returned as a whole list.** There is no pagination shown for that endpoint, so its response and database work grow with the number of positions.

### Resilience

- **External dependency timeouts and retry policies are not explicit in the application configuration.** Model, MongoDB, and Qdrant calls can affect request duration and availability. Define bounded timeouts, selective retries with backoff, and clear failure behavior.
- **There is no durable queue or dead-letter workflow for ingestion.** A process restart can interrupt queued work; failed PDFs are moved to an error directory, but automated replay and operational recovery are not described.
- **MongoDB and Qdrant updates rely on compensating rollback.** The code snapshots prior state and attempts rollback, but the stores do not share a transaction. A failed rollback can leave inconsistent candidate and vector data and require manual repair.
- **No circuit breaker or dependency isolation is visible.** Persistent failure in the model or vector store can continue affecting incoming match requests. Add dependency health policies and avoid cascading resource exhaustion.
- **No explicit graceful drain for in-flight matching or queued ingestion is documented.** Shutdown behavior should account for active model calls and pending files.
- **The filesystem watcher is a single-process mechanism.** Its health and recovery after invalid watch keys or filesystem disruptions need operational handling, especially for production ingestion.

### Observability

- **Stage logs exist, but end-to-end service indicators are incomplete.** Matching and ingestion stages are logged, and metrics/traces can be exported. Add operational dashboards and alerts for request rate, error rate, latency percentiles, queue depth/age, ingestion outcomes, dependency failures, and model token/cost usage.
- **Trace sampling is configured at 100%.** This can create unnecessary telemetry volume and cost under production traffic. Use a deliberate sampling policy appropriate to traffic and incident needs.
- **Telemetry export and dashboard provisioning are deployment responsibilities.** The repository does not provision the collector, scrape configuration, dashboards, alert rules, or retention policies as part of the app.
- **Privacy filtering is attribute-based and should be validated against emitted telemetry.** Keep prompt/completion and vector query content logging disabled unless there is a reviewed need, and verify that logs, traces, exceptions, and metrics do not expose personal data or high-cardinality identifiers.
- **Operational health checks need dependency coverage.** The application exposes Actuator health, but production readiness should confirm that health signals reflect the availability of MongoDB, Qdrant, model access where appropriate, and ingestion state without making health probes slow or expensive.

### Accuracy and fairness

- **Model-generated extraction and ranking can be incomplete or incorrect.** Candidate extraction validates structure and some field formats, but structural validation cannot verify claims against the original resume. Recruiters must review source evidence before relying on results.
- **Ranking responses are not fully validated against the submitted candidate set and rubric constraints.** Structured output maps to typed objects, but the ranker does not perform a separate response-validation pass. Invalid candidate IDs, missing or duplicate candidates, out-of-range scores, or inconsistent rubric totals should be detected and handled explicitly.
- **Semantic retrieval can omit relevant candidates.** Ranking only sees the retrieved and capped candidate pool. Retrieval quality should be measured on representative job cases, and pool limits should be selected using recall, latency, and cost evidence.
- **Evaluation coverage is limited to the current labeled examples.** The harness measures retrieval,
  ranking, match-band accuracy, and explanation relevance on a fixed golden set, and reports
  per-candidate rubric details. It does not establish rubric score accuracy or performance across
  all roles, applicant populations, languages, resume formats, or changing model versions.
- **Fairness and disparate impact are not measured.** Before using the system in a hiring workflow, define appropriate review criteria, evaluate results across relevant groups where lawful and ethically appropriate, and involve human decision-makers. Match scores are not probabilities or hiring decisions.
- **Input variation and prompt injection defenses need assessment.** Resume and job-description text is supplied to language models. Test adversarial or instruction-like content, and ensure model output cannot bypass application validation or policy.
- **No OCR limits resume coverage.** Scanned or image-only PDFs are not extractable by the current pipeline, which can exclude otherwise eligible applicants.

### Low latency

- **Each match request waits for model inference.** Ranking latency depends on provider response times and the number of chunks. Establish latency targets and measure percentiles separately for retrieval, candidate resolution, ranking, and total response time.
- **Request-level model concurrency and time budgets are not explicit.** Bound concurrent calls across requests, apply deadlines and cancellation, and return a clear unavailable response when the full ranking cannot be completed.
- **Sequential candidate lookups add avoidable round trips.** Use batched repository queries or another bulk resolution approach where practical.
- **No cache or reuse strategy is defined.** Consider carefully scoped caching for stable embeddings or repeated matching inputs, with invalidation tied to candidate, job, model, and configuration changes.
- **Candidate pool and ranking chunk defaults are configuration-sensitive.** Larger pools can improve coverage but increase ranking time and cost; tune them against measured evaluation quality and production latency rather than assuming one setting fits all workloads.

### Suggested priority

1. Add authentication, authorization, tenant boundaries where needed, and privacy-safe production configuration.
2. Define request, file, and model-call limits, plus rate limiting and bounded shared model concurrency.
3. Add explicit dependency timeouts, retry/circuit-breaker behavior, durable ingestion recovery, and reconciliation for MongoDB/Qdrant drift.
4. Expand observability with latency/error SLOs, queue and dependency metrics, alerting, and production sampling.
5. Evaluate fairness and latency across representative datasets and model changes; match-band
   accuracy currently covers only the recruiter-labeled golden set.

## Specs-Driven Development

Features are developed using specification-driven development (SDD). Feature specifications live
under [`.codex/specs/`](.codex/specs/) and are organized by feature number. The usual artifacts are:

1. `01-requirements.md` describes the problem, scope, business rules, and acceptance criteria.
2. `02-design.md` describes the architecture, contracts, configuration, and implementation approach.
3. `03-tasks.md` breaks approved work into implementation tasks and test evidence.
4. `04-review.md` records acceptance-criteria coverage, review findings, and remaining gaps.

Implementation and tests are guided by the approved requirements and design; task status and review
evidence are updated as work proceeds. Not every spec in the repository necessarily reflects the
same completion status, so use each feature's task and review documents for its current state.

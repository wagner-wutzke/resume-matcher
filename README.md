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

The weighted rubric total is the displayed match score and determines result order and badge color.
It is an evidence-based aid for review, not a hiring decision.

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

## Rubric Weighted Rankings

The ranking approach evaluates each candidate against four independent criteria: required skills,
years of experience, professional experience, and certifications. Each criterion gets an integer
raw score from 0 to 5, plus an evidence citation. Effective weights are percentages that sum to 100.
Defaults are configurable in `application.yaml` (35/15/30/20); a match request can supply a
complete custom weight set. Missing evidence is treated as unknown and receives a zero rubric
score.

For each criterion, the prompt defines the weighted score as `(rawScore / 5) * weight`, rounded to
one decimal using half-up rounding. The weighted total is the sum of the rounded criterion scores.
The weighted total is the sum of the four rounded criterion scores. It determines candidate order
and result badge color. The UI displays it in the form `weightedTotalScore% match`.

### Example

Suppose a candidate receives these raw scores with the default weights:

| Criterion               |  Weight | Raw score | Weighted score |
|-------------------------|--------:|----------:|---------------:|
| Required skills         |      35 |       4/5 |           28.0 |
| Years of experience     |      15 |       3/5 |            9.0 |
| Professional experience |      30 |       5/5 |           30.0 |
| Certifications          |      20 |       2/5 |            8.0 |
| **Total**               | **100** |           |       **75.0** |

The list displays **75.0% match**, because `weightedTotalScore` is 75.0. The badge color and list
order are both based on that weighted total.

The flow is implemented by these matching classes:

- `CandidateMatchRequest` carries optional request-specific criterion weights.
- `RubricWeightsResolver` applies configured defaults when weights are omitted and validates that
  custom values contain all four criteria and sum to 100. `RubricWeights` represents the effective
  weights passed through the matching flow.
- `CandidateMatchService` coordinates position loading, retrieval, candidate resolution, ranking,
  and aggregation. Its semantic retrieval query joins the nonblank position title, job description,
  and required qualifications with spaces; company, experience, location, and allocation fields are
  not included in that query. It logs the assembled query and records success or failure outcomes
  for each matching stage.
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

### What is evaluated

The harness can run three stages independently or together:

1. **Semantic retrieval** checks whether candidates judged relevant appear in the retrieved pool.
   Its primary metric is Recall@K, counting the `good match` and `strong match` categories as
   relevant.
2. **Ranking** checks whether candidates are ordered in line with graded recruiter relevance labels.
   Its metric is nDCG@K, calculated over the candidates in the ranking pool.
3. **Explanation relevance** checks model-generated match explanations with Spring AI's
   `RelevancyEvaluator`. It reports the proportion of evaluated explanations that pass.
4. **Match-score accuracy** compares each returned weighted score with the same job/candidate
   `relevanceScore` using MAE and RMSE in 0–100 score points. Unlabeled returned candidates are
   counted and excluded. The derived `matchingLabel` bands are 0–50 `no match`, 51–70 `low match`,
   71–85 `good match`, and 86–100 `strong match`. A Spring evaluator separately flags score
   discrepancies for review; its judgment is diagnostic and does not change the numeric metrics.

Per-case results include stage status and applicable metrics. Aggregate metrics are macro-averages
over cases where the metric applies; cases without usable labels or results are reported as not
applicable rather than counted as zero.

### Reading the results

Recall@K indicates whether relevant candidates were available to later ranking stages. A low value
points toward retrieval, candidate representation, or query quality as areas to inspect. nDCG@K
indicates whether the ranking places stronger recruiter-labeled candidates nearer the top; a low
value can motivate review of the ranking prompt, criteria, weights, or candidate data. Explanation
pass rate gives a signal about whether explanations address the supplied match context. Failures and
not-applicable cases should be read alongside the aggregate values. MAE/RMSE indicate the average
distance between returned and reference scores; lower values indicate closer numeric agreement.
The evaluator flag rate is a separate LLM judgment and can vary. An aggregate alone can
hide individual job cases or stage outages.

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

## Specification-Driven Development

Features are developed using specification-driven development (SDD). Feature specifications live
under [`.codex/specs/`](.codex/specs/) and are organized by feature number. The usual artifacts are:

1. `01-requirements.md` describes the problem, scope, business rules, and acceptance criteria.
2. `02-design.md` describes the architecture, contracts, configuration, and implementation approach.
3. `03-tasks.md` breaks approved work into implementation tasks and test evidence.
4. `04-review.md` records acceptance-criteria coverage, review findings, and remaining gaps.

Implementation and tests are guided by the approved requirements and design; task status and review
evidence are updated as work proceeds. Not every spec in the repository necessarily reflects the
same completion status, so use each feature's task and review documents for its current state.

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
| `QDRANT_COLLECTION`                     | `candidate-resumes`                   | Qdrant collection name. Schema initialization is enabled.                                                        |
| `MONGODB_HOST` / `MONGODB_PORT`         | `localhost` / `27017`                 | MongoDB endpoint.                                                                                                |
| `MONGODB_DATABASE`                      | `resume_matcher`                      | MongoDB database.                                                                                                |
| `MONGODB_USERNAME` / `MONGODB_PASSWORD` | `admin` / `secretpassword`            | MongoDB credentials.                                                                                             |
| `MONGODB_AUTHENTICATION_DATABASE`       | `admin`                               | MongoDB authentication database.                                                                                 |
| `RESUME_INGESTION_ENABLED`              | `true`                                | Enables the startup folder scan and resume watcher.                                                              |
| `RESUME_INGESTION_INPUT_DIRECTORY`      | `/home/wagner/Documents/work/resumes` | Folder watched for incoming PDF resumes. Must exist and be readable.                                             |
| `RESUME_INGESTION_STABILITY_INTERVAL`   | `PT2S`                                | How long a PDF must remain unchanged before processing.                                                          |
| `RESUME_INGESTION_STABILITY_TIMEOUT`    | `PT5S`                                | Maximum wait for a PDF to finish being written.                                                                  |
| `candidate.matching.chunk-size`         | `10`                                  | Candidates sent in one ranking request.                                                                          |
| `candidate.matching.pool-cap`           | `20`                                  | Maximum retrieved candidate pool.                                                                                |
| `candidate.matching.max-results`        | `10`                                  | Maximum matches returned.                                                                                        |
| `candidate.matching.temperature`         | `0`                                   | OpenAI ranking-call temperature, from 0 through 2.                                                               |
| `candidate.matching.top-p`              | `1`                                   | OpenAI ranking-call nucleus sampling value, from 0 through 1.                                                     |
| `candidate.matching.seed`               | unset                                 | Optional integer seed for repeatable ranking requests where supported by the model.                             |
| `DEPLOYMENT_ENVIRONMENT`                | `local`                               | Environment metric label.                                                                                        |

Spring AI prompt and completion observation logging defaults to enabled through
`CHAT_OBSERVATIONS_LOG_PROMPT` and `CHAT_OBSERVATIONS_LOG_COMPLETION`. Set them to `false` when
content logging is not wanted.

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

The UI is served at `http://localhost:8080`. Add job offers in the UI, place machine-readable PDF
resumes in `./resumes`, and wait for ingestion before requesting matches. Useful endpoints include:

- `GET /api/job-offers` — list open positions
- `POST /api/job-offers` — create a position
- `POST /api/job-offers/{positionId}/matches` — find matches for a position
- `GET /api/candidates?page=0` — browse candidates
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

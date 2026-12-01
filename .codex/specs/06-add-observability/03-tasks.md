# Task List: 06 — Add Observability

- **Status:** [ ] Draft | [ ] Ready | [x] Active | [ ] Paused | [ ] Completed
- **Target Agent:** @engineer
- **Validation Agent:** @reviewer
- **References:** `01-requirements.md`, `02-design.md`

## Phase 1: Spring Boot Telemetry Foundation

- [x] **Task 1.1 — Add Actuator and OpenTelemetry metrics/tracing dependencies:** Use the existing
  Spring Boot and Spring AI BOMs. Configure Micrometer Prometheus scraping and OTLP metrics,
  OpenTelemetry-backed tracing, bounded service/environment metric labels, local OTLP endpoint
  defaults, and sampling. Keep
  the application able to start when telemetry endpoints are absent. Add configuration tests
  (**FR01, FR03–FR05, NFR01, NFR03–NFR05, AC01, AC03–AC04**).
- [x] **Task 1.2 — Expose restricted health endpoints:** Expose `health`, `prometheus`, and `info`;
  provide health, liveness, and readiness groups and keep optional telemetry availability out of
  readiness. Add tests for endpoint exposure, status behavior, and sensitive configuration
  exclusion (**FR06, AC05–AC06**).
- [x] **Task 1.3 — Verify HTTP/runtime measurements and traces:** Verify standard JVM/process/HTTP
  measurements, normalized route tags, request spans, and supported trace context propagation.
  Ensure metric dimensions exclude raw paths and business identifiers. Add focused instrumentation
  tests (**FR01, FR03, BR07, AC01–AC02, AC05**).

## Phase 2: Correlated and Exported Logs

- [x] **Task 2.1 — Add safe OpenTelemetry log correlation and OTLP export:** Preserve SLF4J/Logback
  local logging, include trace/span correlation when active, and export asynchronously through a
  compatible OpenTelemetry Logback appender when an endpoint is configured. Do not export raw
  exception messages or sensitive values. Add appender/configuration and log-capture tests
  (**FR02–FR05, BR03–BR06, AC02–AC05**).

## Phase 3: AI Operation Measurements

- [x] **Task 3.1 — Enable Spring AI observations for supported AI operations:** Verify and enable
  observations for chat model, embedding model, and vector store operations supported by the
  configured integrations. Confirm volume, duration, outcome, and token measurements where
  provided. Token counters come from `ChatResponse.metadata.usage`; document Prometheus metric
  `gen_ai_client_token_usage_total` and label `gen_ai_token_type`, and report token counts over the
  selected dashboard range. Do not derive measurements from prompts or responses. Add focused
  tests or document instrumentation limitations (**BR08, FR01, FR03, NFR05, AC01, AC05, AC07**).

## Phase 4: Grafana Dashboard Artifact

- [ ] **Task 4.1 — Create and verify the Grafana dashboard JSON:** Add
  `src/main/resources/dashboards/resume-matcher-ai.json` with service/environment variables and
  HTTP/runtime plus available AI operation panels, including selected-range token counts when
  provider usage metadata is present. Verify every PromQL metric name against
  `/actuator/prometheus`; chat currently requires the `gen_ai_client_operation_seconds_*` series.
  Use actual signal names and bounded labels;
  omit or clearly mark unavailable optional token/AI signals. Document the signal names and
  operator datasource mapping alongside the dashboard. Validate JSON and dashboard structure
  (**FR07, NFR06, AC07**).

## Phase 5: Acceptance Verification and Review

- [x] **Task 5.1 — Verify privacy, failure isolation, and configuration portability:** Confirm
  that high-cardinality attributes outside the explicit AI trace allowlist are removed, document
  the content-bearing allowlisted tool/vector attributes and backend access/retention implications,
  and verify endpoint absence/outage does not block startup or business requests. Deployment values
  can be supplied externally (**BR04–BR07, NFR01–NFR05, AC03–AC05**).
- [ ] **Task 5.2 — Complete acceptance review:** Map AC01–AC07 to implementation evidence, record
  any unavailable instrumentation signals and limitations, and produce `04-review.md`. Update
  completion statuses only after verification (**all ACs**).

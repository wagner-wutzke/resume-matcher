# Technical Design: 06 — Add Observability

- **Status:** [ ] Draft | [x] Approved for Implementation
- **Author/Agent:** @architect
- **Reference Spec:** `01-requirements.md`

## 1. Architecture

Instrument the existing Spring Boot application with Spring Boot Actuator and Micrometer's
OpenTelemetry integrations. Use Micrometer observations for request and framework spans, a
Prometheus scrape endpoint for metrics, and OpenTelemetry log correlation/export for application
logs.
Send telemetry to an externally configured OpenTelemetry Collector. The collector and Grafana
datasources are deployment infrastructure and are not provisioned by this feature.

The collector routes traces and logs to Grafana-compatible storage. Prometheus scrapes application
metrics and stores them in a Grafana-compatible metrics datasource. Grafana reads signals using the
deployment's configured datasources; the application does not connect directly to Grafana.

| Concern                    | Design                                                                                                                                  |
|----------------------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| Runtime metrics and health | Spring Boot Actuator and Micrometer. Expose `health`, `prometheus`, and `info` over HTTP.                                                  |
| Metrics export             | `/actuator/prometheus` scrape endpoint for JVM, process, HTTP, and Spring AI metrics.                                                  |
| Traces                     | Micrometer Tracing with the OpenTelemetry bridge and OTLP trace export.                                                                 |
| Logs                       | Existing SLF4J/Logback logs with trace/span correlation, exported through an OpenTelemetry-compatible Logback appender.                 |
| AI measurements            | Spring AI observations for chat model, embedding model, and vector store operations when supported by their configured implementations. |
| Dashboard                  | Grafana dashboard JSON at `src/main/resources/dashboards/resume-matcher-ai.json`, using names verified from the scrape output.            |

Use dependency versions managed by the existing Spring Boot 4.2.0 and Spring AI 2.1.0 BOMs. Add
Actuator, Micrometer's Prometheus registry, the Micrometer OpenTelemetry tracing bridge, the OpenTelemetry
OTLP trace exporter, and a Logback OpenTelemetry appender compatible with those managed versions.
Do not add a second telemetry SDK or a parallel proprietary monitoring agent. Exact artifact
coordinates for the compatible Logback appender are selected during implementation and must be
version-aligned with the application's OpenTelemetry SDK.

## 2. Signals and Instrumentation

### 2.1 Metrics

Export standard Actuator/Micrometer measurements for JVM, process, and HTTP server activity,
including request count, duration, and response status, through the Prometheus scrape endpoint. Keep
common metric tags bounded to application and environment, alongside framework-provided method,
normalized route, and status. Do not tag by raw URL, candidate or position ID,
email, filename, or any other request value.

Use Spring AI/Micrometer observations for chat model calls, embedding calls, and vector store
operations where the integration emits those observations. Include operation count, duration, and
outcome/error where available. Include input/output token usage only when the model integration
provides it. Spring AI's `ChatModelMeterObservationHandler` creates counters from
`ChatResponse.metadata.usage` with metric name `gen_ai.client.token.usage` and token type values
`input`, `output`, and `total`. The Prometheus metric is `gen_ai_client_token_usage_total`; the
normalized token type label is `gen_ai_token_type`. The dashboard reports the increase over its
selected time range. A provider response without usage metadata creates no token counters. Do not
synthesize measurements from application payloads or enable content logging to obtain token counts.

The live scrape has confirmed the following timer names and Prometheus series:

- Chat and embedding: observation `gen_ai.client.operation`, series
  `gen_ai_client_operation_seconds_count` and `gen_ai_client_operation_seconds_sum`.
- Qdrant vector store: observation `db.vector.client.operation`, series
  `db_vector_client_operation_seconds_count` and `db_vector_client_operation_seconds_sum`, with
  bounded `db_system="qdrant"` and `db_operation_name="query"` labels for vector searches.

Dashboard queries must match these exported series. Verify panel expressions against the actual
`/actuator/prometheus` output rather than deriving names from a separate semantic convention.

### 2.2 Traces

Create server spans for incoming HTTP requests and child observations for supported Spring AI,
MongoDB, and HTTP client operations. Propagate W3C trace context through supported instrumented
boundaries. Use normalized route templates instead of raw paths. The observation filter applies an
allowlist to high-cardinality attributes on `gen_ai.client.operation` and
`db.vector.client.operation`: listed keys are retained for trace export and all other
high-cardinality keys are removed. The allowlist is named `CHAT_USAGE_ATTRIBUTES` in
`ObservabilityConfiguration` and contains:

- Token usage: `gen_ai.usage.input_tokens`, `gen_ai.usage.output_tokens`,
  `gen_ai.usage.total_tokens`, `gen_ai.usage.cache_read_input_tokens`, and
  `gen_ai.usage.cache_write_input_tokens`.
- Model/tool metadata: `spring.ai.model.request.tool.names`, `gen_ai.response.finish_reasons`,
  `gen_ai.request.top_k`, `spring.ai.chat.client.conversation.id`,
  `spring.ai.tool.definition.name`, and `spring.ai.tool.call.id`.
- Tool content: `spring.ai.tool.call.arguments` and `spring.ai.tool.call.result`.
- Vector store metadata/content: `db.collection.name`, `db.vector.query.content`,
  `db.vector.field_name`, `db.vector.query.filter`, `db.search.similarity_metric`,
  `db.vector.query.response.documents`, `db.vector.query.similarity_threshold`, and
  `db.vector.query.top_k`.

The tool arguments/results and vector query/response content may contain application data. Treat
these traces as potentially content-bearing and restrict access and retention in the telemetry
backend accordingly. This allowlist does not permit raw HTTP bodies, resume content, candidate or
position data, credentials, or authorization headers. An allowlisted attribute appears only when
the corresponding instrumentation supplies a value.

### 2.3 Logs

Keep SLF4J with Logback as the application's logging API and backend. Correlate log records with
trace and span IDs from the active context, and export logs as OTLP logs through a compatible
Logback appender. Preserve configured local console logging. The appender must buffer and export
asynchronously; exporter outages must not block request threads. Do not change application log
messages to include business payloads.

## 3. Configuration

Set the stable application name in `spring.application.name` (already `resume-matcher`). Configure
the deployment environment through `DEPLOYMENT_ENVIRONMENT`. Override OTLP endpoints and sampling
through Spring's externalized configuration using the properties in the table below.

| Setting                 | Property/environment variable                                            | Default/behavior                                                                         |
|-------------------------|--------------------------------------------------------------------------|------------------------------------------------------------------------------------------|
| Service name            | `spring.application.name`                                                  | Metric label `application`; defaults to `resume-matcher`.                                |
| Deployment environment  | `DEPLOYMENT_ENVIRONMENT`                                                  | Metric label `environment`; defaults to `local`.                                         |
| OTLP collector endpoint | `management.otlp.metrics.export.url` and `management.opentelemetry.*.export.otlp.endpoint` | Local Collector endpoints default to `http://localhost:4318/v1/{metrics,traces,logs}`. |
| Trace sampling          | `management.tracing.sampling.probability`                                | Defaults to `1.0` in the checked-in configuration.                                       |
| Actuator HTTP exposure  | `management.endpoints.web.exposure.include`                              | `health,prometheus,info`.                                                                |
| Health probes           | `management.endpoint.health.probes.enabled`                              | Enabled for liveness/readiness health groups.                                            |

Metrics are exposed at `/actuator/prometheus` and may also be exported through the configured OTLP
metrics exporter. The checked-in YAML configures local OTLP endpoints; deployments may override them
through Spring externalized configuration. Do not require endpoint credentials in source-controlled
files; use deployment-provided environment or secret configuration. Optional export failure must not
fail business requests. A runtime collector outage is handled by asynchronous exporter behavior and
must not fail application work.

## 4. Health Endpoint

Expose only Actuator `health`, `prometheus`, and `info`, including liveness and readiness groups. Readiness
reflects whether the application can serve requests and may include required database dependencies
according to the existing application's health contributors. Optional telemetry collector availability must not
make the application unready. Do not expose `env`, `configprops`, `beans`, `metrics`,
or other diagnostic endpoints over HTTP. The `info` response must not reveal sensitive
configuration. The Prometheus endpoint is intended for the deployment's trusted scraper.

Health responses use Spring Boot's standard response and status behavior. Do not include
credentials,
connection strings, detailed exception messages, or sensitive dependency configuration.

## 5. Grafana Dashboard

Deliver a dashboard JSON document at
`/src/main/resources/dashboards/resume-matcher-ai.json`. The file is intended for operator
provisioning/import into an existing Grafana instance. Do not add datasource provisioning or
Grafana deployment manifests.

Dashboard variables:

- **Environment:** bounded `environment` metric label, with an all option.
- **Service:** bounded `application` metric label, defaulting to `resume-matcher`.

Dashboard panels:

- HTTP request rate, latency, and response/error status distribution.
- JVM heap/non-heap memory, garbage collection, and live thread count where emitted by the runtime
  instrumentation.
- AI chat model operation rate, duration, and failure count/rate where emitted by Spring AI
  observations, using `gen_ai_client_operation_seconds_count` and
  `gen_ai_client_operation_seconds_sum`.
- Embedding model and vector store operation rate, duration, and failure count/rate where emitted.
  Qdrant search uses `db_vector_client_operation_seconds_count` and
  `db_vector_client_operation_seconds_sum`.
- Prompt/completion token usage or total token usage where the model integration emits token
  metrics. The token panel shows `increase(gen_ai_client_token_usage_total[$__range])` grouped by
  `gen_ai_token_type`, so it reports counts over the selected dashboard time range.
- Trace exemplars or links to traces when the configured metrics backend and Grafana datasource
  support them.

Use the actual metric/observation names emitted by the pinned Spring Boot and Spring AI versions;
document these names in the dashboard JSON description or its adjacent README. Optional panels must
be hidden or clearly report no data when the configured implementation does not emit a signal.
Panel queries and labels must not use unbounded or sensitive attributes. Dashboard delivery is
considered complete when the JSON imports into Grafana with datasources mapped by an operator and
the panels resolve against the documented signals.

## 6. Privacy and Failure Boundaries

- Never export resume text, candidate or position personal data, prompts, model responses,
  authorization headers, credentials, raw HTTP bodies, or database documents.
- Do not add user-provided values or entity identifiers to metric tags. Prefer stable service
  identity, environment, operation type, normalized route, method, status, and error category.
- Do not include sensitive values in spans or log attributes. Sanitize exception attributes to
  bounded error class/category values; do not export exception messages that may contain payloads.
- Keep Spring AI prompt, completion, tool content, vector query/response, and error-content logging
  disabled. Token counters use response usage metadata and do not require content logging.
- Exporters use bounded queues and asynchronous delivery. A telemetry error is diagnostic only and
  cannot change a business response or prevent startup when an optional endpoint is unavailable.
- Limit Actuator HTTP exposure to the health surface described in Section 4.

## 7. Verification Mapping

| Acceptance criteria | Design verification                                                                                                                                                                                                        |
|---------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| AC01                | Application-context/configuration and exporter tests verify HTTP/runtime metric registration, Prometheus scrape and OTLP trace/log configuration, and bounded metric tags.                                                                                 |
| AC02                | Trace and log-correlation tests verify request spans, supported dependency observations, W3C propagation, and trace/span IDs in correlated logs.                                                                           |
| AC03                | Configuration tests verify external endpoint, service name, and environment overrides without source changes.                                                                                                              |
| AC04                | Startup and request tests verify absent or unreachable collector does not block startup or business requests.                                                                                                              |
| AC05                | Log/span/metric capture tests inspect emitted telemetry and health responses for sensitive payloads and identifiers.                                                                                                       |
| AC06                | Actuator tests verify health, liveness, and readiness response behavior and restricted endpoint exposure.                                                                                                                  |
| AC07                | Dashboard JSON validation/import check verifies panels, datasource variables, documented signal names, and safe bounded labels; instrumentation tests verify available AI signals and optional token measurement behavior. |

## 8. Design Boundaries

- Do not provision or operate Grafana, an OpenTelemetry Collector, telemetry storage, datasources,
  alert rules, or retention policies.
- Do not expose broad Actuator diagnostic endpoints. Prometheus scraping is restricted to the
  dedicated `/actuator/prometheus` endpoint for the configured trusted scraper.
- Do not add custom AI measurements by inspecting prompts, outputs, or user payloads.
- Do not make Grafana availability a startup or readiness requirement.
- Keep changes within observability configuration, dependencies, safe instrumentation, health
  exposure, and the dashboard artifact; do not change business workflows or response contracts.

# Feature Specification: 06 — Add Observability

- **Status:** [ ] Draft | [ ] Approved for Design | [x] In Implementation | [ ] Completed
- **Author/Agent:** @architect
- **Date:** 2026-11-28

## 1. Objective

Allow a developer to see metrics, logs and traces for the Agent in Grafana.
In order to keep things simple, use Spring Boot OpenTelemetry.

## 2. Context

The application is a Spring Boot Java backend that exposes HTTP endpoints and uses Spring AI,
MongoDB, and Qdrant. It currently has no defined way to inspect runtime health or follow request
execution across application components. Developers need operational signals in Grafana to diagnose
failures and understand service behavior. The implementation should use Spring Boot's OpenTelemetry
support and integrate with the existing application. Grafana and telemetry infrastructure
provisioning are not implied by this feature.

## 3. Scope

### In Scope

- Expose application metrics through Spring Boot Actuator's Prometheus endpoint for scraping by the
  configured Grafana metrics datasource.
- Export structured logs and distributed traces through Spring Boot OpenTelemetry to an externally
  configured OpenTelemetry-compatible collector.
- Provide the operational signals to Grafana through the configured scrape and telemetry pipelines.
- Include application identity and environment context with exported telemetry where supported.
- Instrument incoming HTTP requests and relevant application operations and dependencies using
  supported automatic or framework instrumentation.
- Configure telemetry export and sampling through application configuration, with safe behavior
  when export is not configured.
- Create a Grafana dashboard that presents all AI-related measurements available from the
  instrumented application.
- Protect sensitive application data from being included in telemetry.

### Out of Scope

- Provisioning or operating Grafana, an OpenTelemetry Collector, or telemetry storage backends.
- Creating alert rules or service-level objectives.
- Adding user-facing observability screens or endpoints beyond standard operational health
  facilities specified by the design.
- Capturing resume content, candidate personal data, prompts, model responses, credentials, or
  database documents as telemetry.
- Defining business analytics or changing application business behavior.

## 4. Business Rules

- **BR01 — Telemetry pipeline:** Application metrics must be scrapeable from the restricted
  Prometheus Actuator endpoint. Logs and traces must be exportable through Spring Boot OpenTelemetry
  to a configured collector for consumption by Grafana.
- **BR02 — Signal coverage:** The feature covers metrics, logs, and traces for the running
  application. Incoming HTTP request execution must be observable, including outcome and duration.
- **BR03 — Correlation:** Logs emitted during a traced operation should carry the trace and span
  correlation identifiers when available, so a developer can relate logs to traces.
- **BR04 — Privacy:** Telemetry must not include resume text, candidate or position personal data,
  credentials, authorization headers, or raw HTTP request/response bodies. For the named AI
  observations only, the explicit trace attribute allowlist in `02-design.md` is permitted. This
  allowlist includes tool-call arguments/results and vector query/response content; deployments
  must treat traces carrying these attributes as potentially containing application content.
- **BR05 — Configuration:** Collector endpoint and environment-specific telemetry settings must be
  configurable outside application code. Missing optional export configuration must not prevent
  the application from starting or serving normal requests.
- **BR06 — Resilience:** Telemetry export failures must not fail or materially block business
  requests.
- **BR07 — Cardinality:** Telemetry dimensions and attributes must be bounded; do not use
  user-provided values, identifiers, or other unbounded data as metric labels.
- **BR08 — AI measurements:** The dashboard must present available measurements for AI model and
  embedding/vector operations, including operation volume, duration, and failure outcomes where
  instrumentation provides them. Chat token usage is counted from provider usage metadata when
  available; it must not be inferred from prompts or completions. A missing optional measurement
  must not be fabricated.

## 5. Functional Requirements

### FR01 — Export metrics

Expose standard application and runtime metrics, including HTTP request counts, durations, outcomes,
JVM measurements, and Spring AI observations, from `/actuator/prometheus`. The observed chat
operation timer is `gen_ai.client.operation`, exported by Prometheus as
`gen_ai_client_operation_seconds_count` and `gen_ai_client_operation_seconds_sum`. The Qdrant vector
operation timer is `db.vector.client.operation`, exported as
`db_vector_client_operation_seconds_count` and `db_vector_client_operation_seconds_sum`. Configure bounded common
labels `application` and `environment`. AI metrics must retain their bounded provider, operation,
and model labels. Spring AI token usage is emitted as `gen_ai.client.token.usage` only when the chat
response contains usage metadata. Do not include sensitive or user-provided data in labels.

### FR02 — Export logs

Make application logs available through the OpenTelemetry pipeline and correlate logs with the
active trace and span when those identifiers are available. Preserve the existing SLF4J logging
conventions. Do not export sensitive values or raw request and response payloads.

### FR03 — Export traces

Create and export distributed traces for incoming HTTP requests and supported instrumented
framework or dependency operations. Trace context must propagate across supported application
boundaries. For `gen_ai.client.operation` and `db.vector.client.operation`, preserve only the
high-cardinality attributes explicitly listed in `02-design.md`; remove other high-cardinality
attributes. Trace attributes must otherwise follow BR04 and BR07.

### FR04 — Configure telemetry

Allow the collector destination, service identity, deployment environment, and sampling/export
settings to be supplied through externalized configuration. The exact property names and supported
defaults are defined in `02-design.md`. Do not require credentials to be embedded in source code.

### FR05 — Operate without an exporter

When no telemetry collector is configured, the application must start and continue serving its
normal functionality. When a configured exporter is unavailable, telemetry delivery may be
degraded, but business requests and application startup must remain available.

### FR06 — Operational health

Provide standard operational health information and the Prometheus scrape endpoint specified by
the design. The current configuration also exposes the standard `info` endpoint. Health and info
output must not disclose credentials, sensitive data, or detailed internal configuration. No other
diagnostic Actuator endpoints are exposed.

### FR07 — Grafana AI observability dashboard

Provide a Grafana dashboard for the application that presents the AI-related measurements available
from the configured telemetry pipeline. Include model and embedding/vector operation volume,
duration, and failure outcomes where available, and token usage when exposed by instrumentation.
Identify the application and environment in the dashboard using bounded service/environment
dimensions. Do not include sensitive values, prompts, model responses, or unbounded identifiers.
Dashboard provisioning or delivery format and panel details are defined in `02-design.md`.

## 6. Non-Functional Requirements

- **NFR01 — Low overhead:** Instrumentation and export must add bounded overhead and must not
  synchronously wait for remote telemetry backends on the business request path.
- **NFR02 — Privacy and security:** Apply BR04 to metrics, logs, traces, and health output. Do not
  expose the collector credentials or sensitive configuration through diagnostics.
- **NFR03 — Resilience:** Telemetry backend outages must not take down the application or its
  business features.
- **NFR04 — Configuration portability:** Deployment-specific endpoints and service/environment
  identity are supplied through external configuration rather than source changes.
- **NFR05 — Testability:** Telemetry configuration, safe startup without an exporter, HTTP signal
  generation, correlation, and sensitive-data exclusion must be verifiable independently.
- **NFR06 — Dashboard portability:** The dashboard must work with the telemetry signal names and
  labels produced by the configured application instrumentation and must not rely on user-specific
  or unbounded labels.

## 7. Acceptance Criteria

### AC01 — Metrics available to Grafana

- **Given** the application is configured with a Prometheus scrape datasource connected to Grafana
- **When** the datasource scrapes `/actuator/prometheus`
- **Then** standard application, HTTP, JVM, and available Spring AI metrics can be consumed by Grafana.
- **And** Spring AI provider, operation, and model attributes are available as bounded metric labels.
- **And** metric labels do not contain user-provided values or unbounded identifiers.

### AC02 — Correlated logs and traces

- **Given** a request is processed by the application
- **When** logs and traces are emitted for that request
- **Then** the trace is exported with request and supported dependency spans
- **And** related logs include trace correlation identifiers when a trace context exists.

### AC03 — External telemetry configuration

- **Given** the application is deployed to an environment
- **When** telemetry settings are supplied through external configuration
- **Then** telemetry uses the configured collector destination and service/environment identity
  without a source code change.

### AC04 — Application works without telemetry service

- **Given** no collector is configured or the collector is unavailable
- **When** the application starts and receives normal business requests
- **Then** it starts and serves those requests without telemetry export blocking business work.

### AC05 — Sensitive data is excluded

- **Given** a request or operation contains candidate, resume, position, prompt, model, or
  credential data
- **When** telemetry is recorded and exported
- **Then** telemetry and health output contain none of those values or raw request/response bodies.

### AC06 — Health information

- **Given** the application is running
- **When** an operator checks its operational health
- **Then** the standard health information described in `02-design.md` indicates whether it is
  running and ready without revealing sensitive configuration.

### AC07 — Grafana AI measurements dashboard

- **Given** the application telemetry pipeline is connected to Grafana
- **When** a developer opens the feature's Grafana dashboard
- **Then** it presents the available AI model and embedding/vector operation measurements,
  including volume, duration, and failure outcomes where instrumented. Dashboard PromQL must use
  the metric names actually emitted at `/actuator/prometheus`.
- **And** it presents token usage when available from the configured model instrumentation.
- **And** token usage is reported as input, output, and total counts over the selected dashboard time
  range, using the `gen_ai_token_type` Prometheus label.
- **And** missing provider usage metadata produces no token counter and is documented as unavailable.
- **And** it identifies the application and environment without displaying sensitive data, prompts,
  model responses, or unbounded identifiers.
- **And** unavailable optional measurements are clearly omitted or indicated as unavailable rather
  than represented by invented values.

## 8. Error Cases

- Collector endpoint is malformed or telemetry configuration is invalid: report a clear startup
  configuration error when the invalid value is required for the configured exporter.
- Collector cannot be reached or becomes unavailable: record a safe diagnostic where possible;
  continue serving business requests.
- Telemetry export fails or times out: drop or retry telemetry according to configured exporter
  behavior without propagating the failure to a business request.
- No telemetry endpoint is configured: disable remote export and continue application startup and
  normal operation.
- Health information cannot inspect an optional dependency: report the designed degraded/unhealthy
  status without exposing internal secrets or raw exception data.

## 9. Out of Scope

- Grafana installation, alert rule authoring, and telemetry backend retention policy.
- Custom business-specific metrics unless required by the design to fulfill FR01.
- Logging or exporting application payloads to improve trace detail.
- Changes to business APIs, user workflows, or matching and ingestion behavior.

## 10. Assumptions for Design

- “Agent” in the objective refers to this Spring Boot resume-matcher application and its runtime
  operations.
- Grafana receives telemetry through an OpenTelemetry-compatible collection and storage pipeline
  configured by the deployment operator.
- `02-design.md` defines the concrete Spring Boot dependencies, configuration keys and defaults,
  health endpoint behavior, and the supported instrumentation/export path.
- Instrumentation must follow existing SLF4J privacy conventions and must not log sensitive
  application data.

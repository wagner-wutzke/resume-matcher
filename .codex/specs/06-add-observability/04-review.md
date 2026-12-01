# Review Report: 06 — Add Observability

- **Review status:** Corrections required
- **Reviewer/Agent:** @reviewer
- **Date:** 2026-11-29
- **References:** `01-requirements.md`, `02-design.md`, `03-tasks.md`

## 1. Spec Compliance

The implementation uses the Spring Boot 4.2.0 OpenTelemetry starter, Actuator, a Prometheus registry,
OTLP exporters, and Spring AI observations. `/actuator/prometheus` exposes metrics with bounded
`application` and `environment` labels. Health, liveness, and readiness are available, while broad
Actuator diagnostic endpoints remain restricted. The checked-in YAML uses local OTLP endpoints and
sets trace sampling probability to `1.0`; deployment configuration must override these values as
needed.

The Qdrant observation is emitted. A live scrape of `/actuator/prometheus` returned
`db_vector_client_operation_seconds_count` with `application="resume-matcher"`,
`environment="local"`, `db_system="qdrant"`, and `db_operation_name="query"`. Chat and embedding
series are also emitted as `gen_ai_client_operation_seconds_count`; the configured timer names do
not include the extra `duration` segment currently used by the dashboard chat expressions.

A live query through Grafana's configured Prometheus datasource returned no samples for the Qdrant,
chat, or HTTP metrics. This indicates that the datasource is not currently scraping this application
(or has no recent samples). Prometheus scrape-target provisioning is external to this repository.
Spring AI high-cardinality observation attributes are filtered before trace export. Prompt,
completion, tool content, vector query/response, and error-content logging are disabled.

No business API or workflow behavior was changed.

## 2. Acceptance Criteria Coverage

| Criterion | Review evidence                                                                                                                                                                         | Result                                                    |
|-----------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------|
| AC01      | Live `/actuator/prometheus` output contains Qdrant, chat, embedding, and HTTP metric series; Grafana Prometheus datasource returned no app samples during review.                    | Application pass; Grafana scrape prerequisite unmet       |
| AC02      | The same integration test receives traces at `/v1/traces`; `SpaApplicationTest` verifies active trace and span IDs are available in MDC.                                                | Pass                                                      |
| AC03      | Externalized endpoint configuration is used by the in-process OTLP receiver test; service name and sampling are configurable by properties/environment.                                 | Pass                                                      |
| AC04      | Application startup and business request behavior are checked with telemetry exporters configured against the local OTLP receiver; exporter absence/outage must remain non-fatal.     | Pass in available checks                                   |
| AC05      | AI observation filter tests remove high-cardinality AI attributes; ingestion logging tests assert filenames and sensitive values are absent; health and diagnostic endpoint tests pass. | Pass                                                      |
| AC06      | Actuator tests cover health and liveness; readiness is checked for healthy or dependency-degraded status. `info` is exposed in the current YAML; add an explicit safe-output check. | Partial                                                   |
| AC07      | Dashboard query for Qdrant matches the live metric, but chat expressions use the wrong metric name and the configured Prometheus datasource has no app samples.                      | Fail; dashboard query correction required                  |

## 3. Identified Gaps

- Grafana and its Prometheus datasource are available, but the datasource currently returns no
  application metric series. Deployment scrape-target setup is an operator responsibility.
- Correct the dashboard chat queries to use the observed `gen_ai_client_operation_seconds_count`
  and `_sum` series; update the dashboard contract tests to assert those exact names.
- Spring AI token counters are generated from `ChatResponse.metadata.usage`. Providers that omit
  usage metadata will not produce token metrics; this is documented in the dashboard README.

## 4. Improvement Suggestions

- After deployment provisions Grafana and its metrics datasource, import the dashboard and confirm
  the panels resolve against that backend's OTLP-to-Prometheus name and resource-label translation.
- Confirm the chosen OpenTelemetry Collector routes metrics, traces, and logs to the Grafana
  backends used by the deployment.

## 5. Verification

- Follow-up focused tests: `ObservabilityConfigurationTest`, `GrafanaDashboardTest`, and
  `SpringAiTokenMetricsTest` passed. `mvn -q spotless:check` and `git diff --check` passed.
- The most recent full-suite run before this follow-up had two failures: the dotenv test attempts to
  load the renamed `application.properties__`, and the OTLP receiver did not receive logs (metrics
  and traces were received). The full suite was not rerun for this follow-up.

## 6. Review Decision

The Prometheus datasource scrape target is an external deployment prerequisite. The Qdrant metric is
being emitted, so its absence from Grafana is explained by the empty datasource result. The chat
dashboard query is an application artifact gap and must be corrected before approval. The existing
full-suite failures recorded above remain unresolved.

## 7. Follow-up: AI Trace Attribute Allowlist (2026-12-01)

`ObservabilityConfiguration` now preserves every high-cardinality key in
`CHAT_USAGE_ATTRIBUTES` on both `gen_ai.client.operation` and
`db.vector.client.operation` observations, while continuing to remove other high-cardinality
keys. The allowlist includes token usage attributes and also tool-call arguments/results and vector
query/response content. These latter values can contain application content; the requirements and
design now record that trace storage requires appropriately restricted access and retention.
Allowlisted values are exported only when the corresponding instrumentation provides them. No
tests were run for this follow-up.

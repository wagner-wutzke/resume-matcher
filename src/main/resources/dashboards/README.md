# Grafana dashboard

Import `resume-matcher-ai.json` into Grafana and select the Prometheus datasource that scrapes
`/actuator/prometheus`. The application uses Micrometer's Prometheus registry for scrapeable
metrics. Traces and logs are exported separately through the configured OpenTelemetry Collector.
Grafana and datasource provisioning remain operator responsibilities.

The common metric labels are `application` and `environment`. Configure `DEPLOYMENT_ENVIRONMENT`
to select a deployment value; it defaults to `local`. Spring AI observations contribute the bounded
`gen_ai_operation_name`, `gen_ai_system`, and `gen_ai_request_model` labels. These low-cardinality
attributes appear in the AI operation panels and are preserved by the Prometheus registry.

The dashboard targets Spring Boot 4.2.0 and Spring AI 2.1.0 metric names:

- HTTP server requests: `http_server_requests_seconds_count`
- JVM memory: `jvm_memory_used_bytes`
- Spring AI chat and embedding duration: `gen_ai_client_operation_duration_seconds_count` and
  `gen_ai_client_operation_duration_seconds_sum`
- Spring AI token usage: `gen_ai_client_token_usage_total`, labelled by
  `gen_ai_token_type` (`input`, `output`, or `total`). The dashboard reports token counts over the
  selected time range. Spring AI records these counters only when the model response contains usage
  metadata; verify the configured model/provider returns usage information.
- Spring AI vector store duration: `db_vector_client_operation_seconds_count`

To export metrics through OTLP in addition to Prometheus scraping, set
`OTEL_METRICS_EXPORT_ENABLED=true` and configure `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT`. Traces and
logs use `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` and `OTEL_EXPORTER_OTLP_LOGS_ENDPOINT`; their export
flags default to enabled and can be disabled with `OTEL_TRACES_EXPORT_ENABLED=false` or
`OTEL_LOGS_EXPORT_ENABLED=false`.

Spring AI's `ChatModelMeterObservationHandler` creates the token counter from
`ChatResponse.metadata.usage`. If a model/provider response has no usage metadata, no token counter
is created and the dashboard has no data for that call. The Spring AI meter observation handler is
auto-configured by the Spring AI chat model starter; logging prompt/completion content is not required
for token metering.
The dashboard contains no prompt text, model responses, candidate data, or position data. Prompt,
completion, and tool-content observation logging remain disabled.

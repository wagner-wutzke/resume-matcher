package net.wowdev.ai.resume.matcher;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

class GrafanaDashboardTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void dashboardDocumentsAiRuntimeAndHttpMeasurements() throws IOException {
    JsonNode dashboard = readDashboard();
    String serialized = dashboard.toString();

    assertThat(dashboard.path("title").asText()).isEqualTo("Resume Matcher AI Observability");
    assertThat(dashboard.path("panels").findValuesAsText("title"))
        .contains(
            "Chat model operations / second",
            "Chat model average duration",
            "Chat model failures / second",
            "AI tokens used (selected period)",
            "Embedding operations / second",
            "Vector store operations / second",
            "HTTP request rate",
            "JVM memory used");
    assertThat(serialized)
        .contains("gen_ai_client_operation_duration_seconds_count")
        .contains("gen_ai_client_token_usage_total")
        .contains("gen_ai_token_type")
        .contains("increase(gen_ai_client_token_usage_total")
        .contains("db_vector_client_operation_seconds_count")
        .contains("http_server_requests_seconds_count")
        .contains("application")
        .contains("environment");
  }

  @Test
  void dashboardQueriesAndLabelsExcludeSensitiveApplicationValues() throws IOException {
    JsonNode dashboard = readDashboard();

    dashboard
        .path("panels")
        .forEach(
            panel ->
                panel
                    .path("targets")
                    .forEach(
                        target -> {
                          String expression = target.path("expr").asText().toLowerCase();
                          assertThat(expression)
                              .doesNotContain("prompt", "candidate", "position", "email", "resume");
                        }));
  }

  private JsonNode readDashboard() throws IOException {
    try (InputStream stream =
        getClass().getClassLoader().getResourceAsStream("dashboards/resume-matcher-ai.json")) {
      return objectMapper.readTree(stream);
    }
  }
}

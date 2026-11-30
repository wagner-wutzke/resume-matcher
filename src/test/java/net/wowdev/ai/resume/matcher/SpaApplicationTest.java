package net.wowdev.ai.resume.matcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.tracing.Tracer;
import net.wowdev.ai.resume.matcher.repository.JobOfferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.ai.chat.observation.ChatModelMeterObservationHandler;
import org.springframework.ai.embedding.observation.EmbeddingModelMeterObservationHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "resume.ingestion.enabled=false",
      "resume.ingestion.stability-timeout=PT5S",
      "spring.ai.vectorstore.type=none",
      "management.tracing.export.enabled=false",
      "management.logging.export.otlp.enabled=false"
    })
@AutoConfigureMockMvc
class SpaApplicationTest {

  @DynamicPropertySource
  static void configureIngestionInputDirectory(DynamicPropertyRegistry registry) {
    registry.add("resume.ingestion.input-directory", SpaApplicationTest::createInputDirectory);
  }

  private static String createInputDirectory() {
    try {
      return java.nio.file.Files.createTempDirectory(
              java.nio.file.Path.of("target"), "resume-inbox-")
          .toString();
    } catch (java.io.IOException exception) {
      throw new IllegalStateException("Cannot create test resume input directory");
    }
  }

  @Autowired private MockMvc mockMvc;

  @Autowired private ApplicationContext applicationContext;

  @Autowired private MeterRegistry meterRegistry;

  @Autowired private Tracer tracer;

  @MockitoBean private JobOfferRepository repository;

  @BeforeEach
  void resetRepository() {
    reset(repository);
  }

  @Test
  void mapsRootToSpaAndServesApplicationIdentityAndTabs() throws Exception {
    mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));

    mockMvc
        .perform(get("/index.html"))
        .andExpect(status().isOk())
        .andExpect(content().string(org.hamcrest.Matchers.containsString("Resume Matcher")))
        .andExpect(
            content().string(org.hamcrest.Matchers.containsString("Candidates Matching made easy")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("Open Positions")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("Candidates")));
  }

  @Test
  void candidateTabHasEmptyListAndDetailsRegions() throws Exception {
    mockMvc
        .perform(get("/index.html"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString(
                        "class=\"candidate-list\" id=\"candidate-list\" role=\"list\"")))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString(
                        "id=\"candidate-details\" aria-label=\"Selected candidate details\"")))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString("aria-label=\"Candidate pages\" hidden")));
  }

  @Test
  void exposesHealthAndProbeGroupsWithoutExposingDiagnosticEndpoints() throws Exception {
    mockMvc
        .perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").exists());

    mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());

    mockMvc
        .perform(get("/actuator/health/readiness"))
        .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(200, 503));

    mockMvc.perform(get("/actuator/metrics")).andExpect(status().isNotFound());
    mockMvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
    mockMvc.perform(get("/actuator/configprops")).andExpect(status().isNotFound());
  }

  @Test
  void exposesSpringAiLowCardinalityAttributesThroughPrometheus() throws Exception {
    Timer.builder("gen_ai.client.operation.duration")
        .tag("gen_ai.operation.name", "chat")
        .tag("gen_ai.system", "openai")
        .tag("gen_ai.request.model", "test-model")
        .register(meterRegistry)
        .record(java.time.Duration.ofMillis(120));

    mockMvc
        .perform(get("/actuator/prometheus"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString(
                        "gen_ai_client_operation_duration_seconds_count")))
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.containsString("gen_ai_operation_name=\"chat\"")))
        .andExpect(
            content().string(org.hamcrest.Matchers.containsString("gen_ai_system=\"openai\"")))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString("gen_ai_request_model=\"test-model\"")))
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.containsString("application=\"resume-matcher\"")));
  }

  @Test
  void recordsHttpMetricsAndConfiguresTraceContextPropagation() throws Exception {
    mockMvc.perform(get("/index.html?requestLabel=private-value")).andExpect(status().isOk());

    assertThat(tracer).isNotNull();
    assertThat(meterRegistry.find("http.server.request.duration").meters()).isNotEmpty();
    assertThat(
            meterRegistry.find("http.server.request.duration").meters().stream()
                .flatMap(meter -> meter.getId().getTags().stream())
                .map(tag -> tag.getValue()))
        .doesNotContain("private-value");
  }

  @Test
  void correlatesLogsWithTheActiveTraceAndSpan() {
    var span = tracer.nextSpan().name("correlation-test").start();
    try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
      assertThat(MDC.get("traceId")).isEqualTo(span.context().traceId());
      assertThat(MDC.get("spanId")).isEqualTo(span.context().spanId());
    } finally {
      span.end();
    }
  }

  @Test
  void registersSpringAiModelUsageObservationHandlers() {
    assertThat(applicationContext.getBeansOfType(ChatModelMeterObservationHandler.class))
        .isNotEmpty();
    assertThat(applicationContext.getBeansOfType(EmbeddingModelMeterObservationHandler.class))
        .isNotEmpty();
  }
}

package net.wowdev.ai.resume.matcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.wowdev.ai.resume.matcher.repository.JobOfferRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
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
      "spring.ai.vectorstore.type=none",
      "management.otlp.metrics.export.enabled=true",
      "management.otlp.metrics.export.step=1s",
      "management.tracing.export.enabled=true",
      "management.tracing.sampling.probability=1.0",
      "management.opentelemetry.tracing.export.schedule-delay=1s",
      "management.logging.export.otlp.enabled=true",
      "management.opentelemetry.logging.export.schedule-delay=1s"
    })
@AutoConfigureMockMvc
class OtlpExportIntegrationTest {

  private static final OtlpReceiver receiver = createReceiver();

  @Autowired private MockMvc mockMvc;

  @Autowired private ApplicationContext applicationContext;

  @MockitoBean private JobOfferRepository repository;

  @AfterAll
  static void stopReceiver() {
    receiver.stop();
  }

  @DynamicPropertySource
  static void configureCollector(DynamicPropertyRegistry registry) {
    registry.add("management.otlp.metrics.export.url", receiver::metricsEndpoint);
    registry.add("management.opentelemetry.tracing.export.otlp.endpoint", receiver::tracesEndpoint);
    registry.add("management.opentelemetry.logging.export.otlp.endpoint", receiver::logsEndpoint);
  }

  @Test
  void exportsMetricsTracesAndLogsToTheConfiguredOtlpCollector() throws Exception {
    reset(repository);
    assertThat(applicationContext.getBeansOfType(OtlpHttpLogRecordExporter.class)).isNotEmpty();
    mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    LoggerFactory.getLogger(OtlpExportIntegrationTest.class).info("OTLP log export test event");

    boolean allSignalsReceived = receiver.awaitAllSignals(Duration.ofSeconds(12));
    assertThat(allSignalsReceived).as("received OTLP paths: %s", receiver.receivedPaths()).isTrue();
    assertThat(receiver.receivedPaths()).contains("/v1/metrics", "/v1/traces", "/v1/logs");

    receiver.stop();
    mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
  }

  private static OtlpReceiver createReceiver() {
    OtlpReceiver receiver = new OtlpReceiver();
    try {
      receiver.start();
      return receiver;
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot start local OTLP test receiver", exception);
    }
  }

  private static final class OtlpReceiver {

    private final Set<String> paths = ConcurrentHashMap.newKeySet();
    private final CountDownLatch signals = new CountDownLatch(3);
    private HttpServer server;

    void start() throws IOException {
      server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            if (paths.add(exchange.getRequestURI().getPath())) {
              signals.countDown();
            }
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
          });
      server.start();
    }

    String metricsEndpoint() {
      return endpoint("/v1/metrics");
    }

    String tracesEndpoint() {
      return endpoint("/v1/traces");
    }

    String logsEndpoint() {
      return endpoint("/v1/logs");
    }

    boolean awaitAllSignals(Duration timeout) throws InterruptedException {
      return signals.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    Set<String> receivedPaths() {
      return Set.copyOf(paths);
    }

    void stop() {
      if (server != null) {
        server.stop(0);
        server = null;
      }
    }

    private String endpoint(String path) {
      return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }
  }
}

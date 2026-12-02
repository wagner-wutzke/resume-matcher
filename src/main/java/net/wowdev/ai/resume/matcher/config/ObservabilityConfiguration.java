package net.wowdev.ai.resume.matcher.config;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import io.micrometer.observation.ObservationFilter;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ObservabilityConfiguration {

  private static final Set<String> AI_OBSERVATION_NAMES =
      Set.of("gen_ai.client.operation", "db.vector.client.operation");
  private static final Set<String> CHAT_USAGE_ATTRIBUTES =
      Set.of(
          "gen_ai.usage.input_tokens",
          "gen_ai.usage.output_tokens",
          "gen_ai.usage.total_tokens",
          "gen_ai.usage.cache_read_input_tokens",
          "gen_ai.usage.cache_write_input_tokens",
          "spring.ai.model.request.tool.names",
          "gen_ai.response.finish_reasons",
          "gen_ai.request.top_k",
          "spring.ai.chat.client.conversation.id",
          "spring.ai.tool.definition.name",
          "spring.ai.tool.call.id",
          "spring.ai.tool.call.arguments",
          "spring.ai.tool.call.result",
          "db.collection.name",
          "db.vector.query.content",
          "db.vector.field_name",
          "db.vector.query.filter",
          "db.search.similarity_metric",
          "db.vector.query.response.documents",
          "db.vector.query.similarity_threshold",
          "db.vector.query.top_k");

  @Bean
  ObservationFilter aiObservationPrivacyFilter() {
    return context -> {
      if (AI_OBSERVATION_NAMES.contains(context.getName())) {
        context.removeHighCardinalityKeyValues(
            context.getHighCardinalityKeyValues().stream()
                .filter(keyValue -> !CHAT_USAGE_ATTRIBUTES.contains(keyValue.getKey()))
                .map(keyValue -> keyValue.getKey())
                .toArray(String[]::new));
      }
      return context;
    };
  }

  @Bean
  @ConditionalOnProperty(
      name = "management.logging.export.enabled",
      havingValue = "true",
      matchIfMissing = true)
  ApplicationRunner installOpenTelemetryLogAppender(OpenTelemetry openTelemetry) {
    return arguments -> {
      if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext loggerContext)) {
        return;
      }
      Logger rootLogger = loggerContext.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
      boolean appenderExists =
          rootLogger.iteratorForAppenders().hasNext() && hasOpenTelemetryAppender(rootLogger);
      if (!appenderExists) {
        OpenTelemetryAppender appender = new OpenTelemetryAppender();
        appender.setName("OTEL");
        appender.setContext(loggerContext);
        appender.start();
        rootLogger.addAppender(appender);
      }
      OpenTelemetryAppender.install(openTelemetry);
    };
  }

  private boolean hasOpenTelemetryAppender(Logger logger) {
    var appenders = logger.iteratorForAppenders();
    while (appenders.hasNext()) {
      if (appenders.next() instanceof OpenTelemetryAppender) {
        return true;
      }
    }
    return false;
  }
}

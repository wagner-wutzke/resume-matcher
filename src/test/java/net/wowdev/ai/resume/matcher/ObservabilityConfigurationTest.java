package net.wowdev.ai.resume.matcher;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

class ObservabilityConfigurationTest {

  @Test
  void shouldConfigurePrometheusMetricsWithoutEnablingSensitiveAiContentLogging() {
    YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ClassPathResource("application.yaml"));
    Properties properties = yaml.getObject();

    assertEquals(
        "health,prometheus", properties.getProperty("management.endpoints.web.exposure.include"));
    assertEquals("true", properties.getProperty("management.endpoint.health.probes.enabled"));
    assertEquals(
        "${spring.application.name}",
        properties.getProperty("management.metrics.tags.application"));
    assertEquals(
        "${DEPLOYMENT_ENVIRONMENT:local}",
        properties.getProperty("management.metrics.tags.environment"));
    assertEquals("false", properties.getProperty("spring.ai.chat.observations.log-prompt"));
    assertEquals("false", properties.getProperty("spring.ai.chat.observations.log-completion"));
    assertEquals("false", properties.getProperty("spring.ai.tools.observations.include-content"));
  }
}

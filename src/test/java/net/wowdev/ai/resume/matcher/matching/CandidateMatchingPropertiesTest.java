package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class CandidateMatchingPropertiesTest {

  private static final List<String> POSITIVE_INTEGER_PROPERTIES =
      List.of(
          "candidate.matching.max-results",
          "candidate.matching.pool-cap",
          "candidate.matching.chunk-size");

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner().withUserConfiguration(TestConfiguration.class);

  @Test
  void shouldUseDefaultsAndConfiguredSamplingOptions() {
    contextRunner.run(
        context -> {
          assertThat(context).hasNotFailed();
          CandidateMatchingProperties properties = context.getBean(CandidateMatchingProperties.class);
          assertThat(properties.getMaxResults()).isEqualTo(10);
          assertThat(properties.getPoolCap()).isEqualTo(20);
          assertThat(properties.getChunkSize()).isEqualTo(10);
          assertThat(properties.getTemperature()).isZero();
          assertThat(properties.getTopP()).isEqualTo(1);
          assertThat(properties.getSeed()).isNull();
        });

    contextRunner
        .withPropertyValues(
            "candidate.matching.temperature=0.4",
            "candidate.matching.top-p=0.8",
            "candidate.matching.seed=42")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              CandidateMatchingProperties properties = context.getBean(CandidateMatchingProperties.class);
              assertThat(properties.getTemperature()).isEqualTo(0.4);
              assertThat(properties.getTopP()).isEqualTo(0.8);
              assertThat(properties.getSeed()).isEqualTo(42);
            });
  }

  @Test
  void shouldRejectNonPositiveIntegerValues() {
    for (String propertyName : POSITIVE_INTEGER_PROPERTIES) {
      for (String value : List.of("invalid", "0", "-1")) {
        contextRunner
            .withPropertyValues(propertyName + "=" + value)
            .run(
                context -> assertThat(context).hasFailed());
      }
    }
  }

  @Test
  void shouldRejectInvalidSamplingOptions() {
    for (String property :
        List.of(
            "candidate.matching.temperature=-0.1",
            "candidate.matching.temperature=2.1",
            "candidate.matching.top-p=-0.1",
            "candidate.matching.top-p=1.1",
            "candidate.matching.seed=not-an-integer")) {
      contextRunner.run(
          context -> assertThat(context).hasNotFailed());
      contextRunner
          .withPropertyValues(property)
          .run(context -> assertThat(context).hasFailed());
    }
  }

  @Configuration(proxyBeanMethods = false)
  @Import(CandidateMatchingProperties.class)
  static class TestConfiguration {}
}

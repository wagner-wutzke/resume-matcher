package net.wowdev.ai.resume.matcher;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import org.junit.jupiter.api.Test;

class ObservabilityConfigurationFilterTest {

  private final ObservabilityConfiguration configuration = new ObservabilityConfiguration();

  @Test
  void removesHighCardinalityAiAttributes() {
    Observation.Context context = new Observation.Context();
    context.setName("db.vector.client.operation");
    context.addHighCardinalityKeyValue(KeyValue.of("db.vector.query.content", "private query"));
    context.addLowCardinalityKeyValue(KeyValue.of("db.system", "qdrant"));

    Observation.Context filtered = configuration.aiObservationPrivacyFilter().map(context);

    assertThat(filtered.getHighCardinalityKeyValues()).isEmpty();
    assertThat(filtered.getLowCardinalityKeyValue("db.system").getValue()).isEqualTo("qdrant");
  }

  @Test
  void preservesNonAiObservationAttributes() {
    Observation.Context context = new Observation.Context();
    context.setName("http.server.requests");
    context.addHighCardinalityKeyValue(KeyValue.of("detail", "safe detail"));

    Observation.Context filtered = configuration.aiObservationPrivacyFilter().map(context);

    assertThat(filtered.getHighCardinalityKeyValue("detail").getValue()).isEqualTo("safe detail");
  }
}

package net.wowdev.ai.resume.matcher;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.observation.ChatModelMeterObservationHandler;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.chat.prompt.Prompt;

class SpringAiTokenMetricsTest {

  @Test
  void recordsProviderUsageMetadataAsInputOutputAndTotalTokenCounters() {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    ChatModelMeterObservationHandler handler = new ChatModelMeterObservationHandler(registry);
    ChatModelObservationContext context =
        ChatModelObservationContext.builder()
            .prompt(new Prompt("test prompt"))
            .provider("openai")
            .build();
    context.setResponse(
        new ChatResponse(
            List.of(new Generation(new AssistantMessage("test response"))),
            ChatResponseMetadata.builder().usage(new DefaultUsage(12, 8, 20)).build()));

    handler.onStop(context);

    assertThat(
            registry
                .get("gen_ai.client.token.usage")
                .tag("gen_ai.token.type", "input")
                .counter()
                .count())
        .isEqualTo(12);
    assertThat(
            registry
                .get("gen_ai.client.token.usage")
                .tag("gen_ai.token.type", "output")
                .counter()
                .count())
        .isEqualTo(8);
    assertThat(
            registry
                .get("gen_ai.client.token.usage")
                .tag("gen_ai.token.type", "total")
                .counter()
                .count())
        .isEqualTo(20);
  }
}

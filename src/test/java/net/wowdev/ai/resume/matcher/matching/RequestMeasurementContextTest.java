package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.DefaultUsage;

class RequestMeasurementContextTest {

  @Test
  void aggregatesCallUsageAndDurationAndKeepsRagSeparate() {
    RequestMeasurementContext context = new RequestMeasurementContext();
    context.recordRag(12, new DefaultUsage(3, 0, 3));
    context.recordLlm(30, new DefaultUsage(10, 4, 14));
    context.recordLlm(40, new DefaultUsage(5, 2, 7));

    RequestInformationResponse response =
        context.snapshot(new RequestCostCalculator(new CandidateMatchingPricing("0.10", "0.50")));

    assertThat(response.rag().inputTokens()).hasToString("3");
    assertThat(response.rag().outputTokens()).hasToString("0");
    assertThat(response.rag().durationMillis()).isEqualTo(12L);
    assertThat(response.llm().inputTokens()).hasToString("15");
    assertThat(response.llm().outputTokens()).hasToString("6");
    assertThat(response.llm().durationMillis()).isEqualTo(70L);
  }

  @Test
  void leavesUsageUnavailableWhenAnyCallHasNoProviderUsage() {
    RequestMeasurementContext context = new RequestMeasurementContext();
    context.recordLlm(10, new DefaultUsage(1, 1, 2));
    context.recordLlm(15, null);

    RequestCost llm =
        context
            .snapshot(new RequestCostCalculator(new CandidateMatchingPricing("0.10", "0.50")))
            .llm();

    assertThat(llm.inputTokens()).isNull();
    assertThat(llm.inputCostUsd()).isNull();
    assertThat(llm.durationMillis()).isEqualTo(25L);
  }

  @Test
  void leavesRagUsageUnavailableWhenEmbeddingMetadataIsMissing() {
    RequestMeasurementContext context = new RequestMeasurementContext();
    context.recordRag(15, null);

    RequestCost rag =
        context
            .snapshot(new RequestCostCalculator(new CandidateMatchingPricing("0.10", "0.50")))
            .rag();

    assertThat(rag.inputTokens()).isNull();
    assertThat(rag.outputTokens()).isNull();
    assertThat(rag.durationMillis()).isEqualTo(15L);
  }

  @Test
  void leavesRagUsageUnavailableWhenProviderReportsNegativeCounts() {
    RequestMeasurementContext context = new RequestMeasurementContext();
    context.recordRag(15, new DefaultUsage(-1, 0, -1));

    RequestCost rag =
        context
            .snapshot(new RequestCostCalculator(new CandidateMatchingPricing("0.10", "0.50")))
            .rag();

    assertThat(rag.inputTokens()).isNull();
  }
}

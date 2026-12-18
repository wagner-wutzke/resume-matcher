package net.wowdev.ai.resume.matcher.matching;

import java.math.BigInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.ai.chat.metadata.Usage;

/** Holds measurements for one matching invocation; safe for its parallel ranking workers. */
public final class RequestMeasurementContext {

  private final AtomicLong ragDurationMillis = new AtomicLong();
  private final LongAdder ragInputTokens = new LongAdder();
  private final LongAdder ragOutputTokens = new LongAdder();
  private final AtomicLong ragCallCount = new AtomicLong();
  private final AtomicBoolean ragUsageComplete = new AtomicBoolean(true);
  private final AtomicLong llmDurationMillis = new AtomicLong();
  private final LongAdder llmInputTokens = new LongAdder();
  private final LongAdder llmOutputTokens = new LongAdder();
  private final AtomicLong llmCallCount = new AtomicLong();
  private final AtomicBoolean llmUsageComplete = new AtomicBoolean(true);

  public void recordRagDuration(long durationMillis) {
    ragDurationMillis.addAndGet(durationMillis);
  }

  public void recordRag(long durationMillis, Usage usage) {
    recordRagDuration(durationMillis);
    ragCallCount.incrementAndGet();
    if (usage == null
        || usage.getPromptTokens() == null
        || usage.getCompletionTokens() == null
        || usage.getPromptTokens() < 0
        || usage.getCompletionTokens() < 0) {
      ragUsageComplete.set(false);
      return;
    }
    ragInputTokens.add(usage.getPromptTokens());
    ragOutputTokens.add(usage.getCompletionTokens());
  }

  public void recordLlm(long durationMillis, Usage usage) {
    llmDurationMillis.addAndGet(durationMillis);
    llmCallCount.incrementAndGet();
    if (usage == null
        || usage.getPromptTokens() == null
        || usage.getCompletionTokens() == null
        || usage.getPromptTokens() < 0
        || usage.getCompletionTokens() < 0) {
      llmUsageComplete.set(false);
      return;
    }
    llmInputTokens.add(usage.getPromptTokens());
    llmOutputTokens.add(usage.getCompletionTokens());
  }

  public void recordLlm(LlmOperationMeasurement measurement) {
    recordLlm(measurement.durationMillis(), measurement.usage());
  }

  public RequestInformationResponse snapshot(RequestCostCalculator calculator) {
    Long ragDuration = ragDurationMillis.get();
    RequestCost rag;
    if (ragCallCount.get() == 0) {
      rag = new RequestCost(BigInteger.ZERO, BigInteger.ZERO, 0L, null, null, null);
    } else if (ragUsageComplete.get()) {
      RequestCost ragUsage =
          calculator.calculate(
              BigInteger.valueOf(ragInputTokens.sum()),
              BigInteger.valueOf(ragOutputTokens.sum()),
              ragDuration);
      rag =
          new RequestCost(
              ragUsage.inputTokens(),
              ragUsage.outputTokens(),
              ragUsage.durationMillis(),
              null,
              null,
              null);
    } else {
      rag = new RequestCost(null, null, ragDuration, null, null, null);
    }
    RequestCost llm;
    if (llmCallCount.get() == 0) {
      llm = calculator.calculate(BigInteger.ZERO, BigInteger.ZERO, 0L);
    } else if (llmUsageComplete.get()) {
      llm =
          calculator.calculate(
              BigInteger.valueOf(llmInputTokens.sum()),
              BigInteger.valueOf(llmOutputTokens.sum()),
              llmDurationMillis.get());
    } else {
      llm = calculator.calculate(null, null, llmDurationMillis.get());
    }
    return new RequestInformationResponse(rag, llm);
  }
}

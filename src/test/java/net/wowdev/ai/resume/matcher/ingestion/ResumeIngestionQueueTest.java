package net.wowdev.ai.resume.matcher.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.nio.file.Path;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class ResumeIngestionQueueTest {

  @Test
  void shouldLogDiscoveryAndQueueWithoutFilenames() throws Exception {
    Logger logger = (Logger) LoggerFactory.getLogger(ResumeIngestionQueue.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    CountDownLatch processed = new CountDownLatch(2);
    AtomicInteger activeProcessors = new AtomicInteger();
    AtomicInteger maximumActiveProcessors = new AtomicInteger();
    CopyOnWriteArrayList<Boolean> virtualThreads = new CopyOnWriteArrayList<>();
    ResumeIngestionQueue queue =
        new ResumeIngestionQueue(
            path -> {
              virtualThreads.add(Thread.currentThread().isVirtual());
              int active = activeProcessors.incrementAndGet();
              maximumActiveProcessors.accumulateAndGet(active, Math::max);
              activeProcessors.decrementAndGet();
              processed.countDown();
            });

    try {
      queue.enqueue(Path.of("good.pdf"));
      queue.enqueue(Path.of("another.pdf"));
      assertTrue(processed.await(5, TimeUnit.SECONDS));
      assertEquals(java.util.List.of(true, true), virtualThreads);
      assertEquals(1, maximumActiveProcessors.get());

      String logs =
          appender.list.stream()
              .map(ILoggingEvent::getFormattedMessage)
              .reduce("", (left, right) -> left + "\n" + right);
      assertTrue(logs.contains("stage=discovery outcome=discovered"));
      assertTrue(logs.contains("stage=queue outcome=queued"));
      assertFalse(logs.contains("good.pdf"));
      assertFalse(logs.contains("another.pdf"));
    } finally {
      queue.close();
      logger.detachAppender(appender);
      appender.stop();
    }
  }
}

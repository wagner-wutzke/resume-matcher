package net.wowdev.ai.resume.matcher.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {"spring.main.web-application-type=none", "resume.ingestion.enabled=false"})
class CandidateMatchingEvaluationIT {

  @Autowired private EvaluationExecutor executor;
  @Autowired private EvaluationProperties properties;

  @Test
  void evaluationProfile_runsBenchmarkAndWritesReport() throws Exception {
    EvaluationRunReport report = executor.run();

    assertEquals(EvaluationRunStatus.COMPLETED, report.status());
    assertTrue(Files.exists(properties.getReport()));
  }
}

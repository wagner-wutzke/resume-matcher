package net.wowdev.ai.resume.matcher.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "evaluation.profile.active", havingValue = "true")
public class EvaluationReportWriter {

  private final ObjectMapper objectMapper;

  public EvaluationReportWriter(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public void write(EvaluationRunReport report, Path destination) {
    try {
      Path parent = destination.toAbsolutePath().getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      objectMapper.writerWithDefaultPrettyPrinter().writeValue(destination.toFile(), report);
    } catch (IOException | RuntimeException exception) {
      throw new EvaluationReportException();
    }
  }
}

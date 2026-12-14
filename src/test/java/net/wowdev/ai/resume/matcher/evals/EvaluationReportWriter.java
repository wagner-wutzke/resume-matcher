package net.wowdev.ai.resume.matcher.evals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

public final class EvaluationReportWriter {

  private final ObjectMapper objectMapper;
  private final EvaluationHtmlReportRenderer htmlReportRenderer;

  public EvaluationReportWriter(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
    this.htmlReportRenderer = new EvaluationHtmlReportRenderer();
  }

  public void write(EvaluationReport report, Path reportPath) {
    Path temporaryJsonPath = null;
    Path temporaryHtmlPath = null;
    try {
      Path jsonTarget = reportPath.toAbsolutePath().normalize();
      Path htmlTarget = EvaluationReportPaths.htmlFor(jsonTarget);
      if (jsonTarget.equals(htmlTarget) || EvaluationReportPaths.hasHtmlExtension(jsonTarget)) {
        throw new IOException("JSON and HTML report paths must differ");
      }
      Path parent = jsonTarget.getParent();
      if (parent == null) {
        throw new IOException("Report target has no parent directory");
      }
      Files.createDirectories(parent);
      String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(report);
      String html = htmlReportRenderer.render(report);
      String temporaryName = ".evaluation-report-" + UUID.randomUUID();
      temporaryJsonPath = parent.resolve(temporaryName + ".json.tmp");
      temporaryHtmlPath = parent.resolve(temporaryName + ".html.tmp");
      Files.writeString(temporaryJsonPath, json, StandardCharsets.UTF_8);
      Files.writeString(temporaryHtmlPath, html, StandardCharsets.UTF_8);
      moveIntoPlace(temporaryJsonPath, jsonTarget);
      moveIntoPlace(temporaryHtmlPath, htmlTarget);
    } catch (IOException | RuntimeException exception) {
      deleteTemporaryFile(temporaryJsonPath);
      deleteTemporaryFile(temporaryHtmlPath);
      throw new EvaluationReportWriteException();
    }
  }

  private static void moveIntoPlace(Path temporaryPath, Path target) throws IOException {
    try {
      Files.move(
          temporaryPath,
          target,
          StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException exception) {
      Files.move(temporaryPath, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  private static void deleteTemporaryFile(Path temporaryPath) {
    if (temporaryPath == null) {
      return;
    }
    try {
      Files.deleteIfExists(temporaryPath);
    } catch (IOException ignored) {
      // Preserve the bounded report-write failure.
    }
  }
}

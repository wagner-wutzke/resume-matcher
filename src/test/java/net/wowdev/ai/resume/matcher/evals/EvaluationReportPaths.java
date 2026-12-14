package net.wowdev.ai.resume.matcher.evals;

import java.nio.file.Path;

final class EvaluationReportPaths {

  private EvaluationReportPaths() {}

  static Path htmlFor(Path jsonReport) {
    String fileName = jsonReport.getFileName().toString();
    int extensionIndex = fileName.lastIndexOf('.');
    String stem = extensionIndex > 0 ? fileName.substring(0, extensionIndex) : fileName;
    return jsonReport.resolveSibling(stem + ".html");
  }

  static boolean hasHtmlExtension(Path report) {
    String fileName = report.getFileName().toString();
    int extensionIndex = fileName.lastIndexOf('.');
    return extensionIndex > 0 && fileName.substring(extensionIndex + 1).equalsIgnoreCase("html");
  }
}

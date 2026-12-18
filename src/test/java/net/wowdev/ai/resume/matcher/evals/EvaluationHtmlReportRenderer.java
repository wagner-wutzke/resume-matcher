package net.wowdev.ai.resume.matcher.evals;

import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.wowdev.ai.resume.matcher.matching.MatchBand;
import net.wowdev.ai.resume.matcher.matching.RubricCriterionScore;

final class EvaluationHtmlReportRenderer {

  private static final String HTML_PREFIX =
      """
      <!doctype html>
      <html lang="en">
      <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title>Candidate Matching Evaluation</title>
        <style>
          :root {
            color-scheme: light;
            font-family: Inter, ui-sans-serif, system-ui, -apple-system, BlinkMacSystemFont,
                "Segoe UI", sans-serif;
            color: #172033;
            background: #f3f6fb;
          }
          body {
            margin: 0;
            padding: 40px 20px;
          }
          main {
            width: min(100%, 1180px);
            margin: 0 auto;
            overflow: hidden;
            border: 1px solid #dce4ef;
            border-radius: 16px;
            background: #fff;
            box-shadow: 0 16px 48px rgb(23 32 51 / 8%);
          }
          header {
            padding: 32px 36px 26px;
            color: #fff;
            background: linear-gradient(120deg, #16365f, #246b83);
          }
          .eyebrow {
            margin: 0 0 8px;
            color: #b9e7ef;
            font-size: 0.75rem;
            font-weight: 700;
            letter-spacing: 0.12em;
            text-transform: uppercase;
          }
          h1 {
            margin: 0;
            font-size: clamp(1.5rem, 4vw, 2rem);
            letter-spacing: -0.03em;
          }
          header p:last-child {
            margin: 10px 0 0;
            color: #d5e6f2;
          }
          section {
            padding: 26px 36px 30px;
          }
          section + section {
            border-top: 1px solid #e8edf4;
          }
          h2 {
            margin: 0 0 16px;
            font-size: 1.1rem;
          }
          .table-scroll {
            max-height: 64vh;
            overflow: auto;
            border: 1px solid #e1e8f0;
            border-radius: 10px;
          }
          table {
            width: 100%;
            border-collapse: collapse;
            background: #fff;
            text-align: left;
          }
          .rubric-table {
            min-width: 1080px;
            table-layout: fixed;
          }
          .rubric-job { width: 10%; }
          .rubric-candidate { width: 12%; }
          .rubric-rank { width: 5%; }
          .rubric-total { width: 9%; }
          .rubric-criterion { width: 15%; }
          .rubric-weight { width: 7%; }
          .rubric-raw { width: 7%; }
          .rubric-weighted { width: 10%; }
          .rubric-citation { width: 25%; }
          th,
          td {
            padding: 12px 16px;
            border-bottom: 1px solid #e8edf4;
            vertical-align: top;
            overflow-wrap: anywhere;
          }
          th {
            position: sticky;
            top: 0;
            color: #43536b;
            background: #f1f5fa;
            font-size: 0.75rem;
            letter-spacing: 0.06em;
            text-transform: uppercase;
          }
          td:first-child {
            color: #42536a;
            font-weight: 400;
          }
          tbody td {
            color: #1f2d42;
            font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas,
                "Liberation Mono", monospace;
            font-size: 0.82rem;
            line-height: 1.5;
          }
          td:last-child {
            white-space: pre-wrap;
          }
          tbody tr:nth-child(even) {
            background: #fafbfd;
          }
          tbody tr:last-child td {
            border-bottom: 0;
          }
          .case-table {
            min-width: 960px;
            table-layout: fixed;
          }
          .case-job { width: 14%; }
          .case-status { width: 10%; }
          .case-score { width: 9%; }
          .case-reason { width: 22%; }
          .case-failure { width: 20%; }
          .case-counts { width: 25%; }
          .accuracy-table {
            min-width: 1400px;
            table-layout: fixed;
          }
          .accuracy-job { width: 9%; }
          .accuracy-status { width: 8%; }
          .accuracy-score { width: 7%; }
          .accuracy-coverage { width: 7%; }
          .accuracy-counts { width: 17%; }
          .accuracy-matrix { width: 30%; }
          .accuracy-bands { width: 22%; }
          .stage-data {
            margin: 0;
          }
          .stage-data dt {
            margin-top: 6px;
            color: #66748a;
            font-size: 0.72rem;
            font-weight: 700;
            text-transform: uppercase;
          }
          .stage-data dt:first-child {
            margin-top: 0;
          }
          .stage-data dd {
            margin: 2px 0 0;
            overflow-wrap: anywhere;
          }
          footer {
            padding: 16px 36px;
            border-top: 1px solid #e8edf4;
            color: #66748a;
            font-size: 0.8rem;
          }
          @media (max-width: 600px) {
            body {
              padding: 12px;
            }
            header,
            section,
            footer {
              padding-right: 18px;
              padding-left: 18px;
            }
            th,
            td {
              padding: 10px;
            }
          }
        </style>
      </head>
      <body>
        <main>
          <header>
            <p class="eyebrow">Evaluation results</p>
            <h1>Candidate matching report</h1>
            <p>Run metrics and case outcomes</p>
          </header>
      """;

  private static final String HTML_SUFFIX =
      """
          <footer>Values mirror the companion JSON report.</footer>
        </main>
      </body>
      </html>
      """;

  String render(EvaluationReport report) {
    StringBuilder html = new StringBuilder(HTML_PREFIX);
    appendGeneralInformation(report, html);
    appendMetricSection("Recall@20", report.recallAt20(), report, Stage.RETRIEVAL, html);
    appendMetricSection("NDCG@5", report.ndcgAt5(), report, Stage.RANKING, html);
    appendMatchBandAccuracy(report, html);
    appendCountSection("Returned Score Bands (descriptive only)", report, Stage.MATCH_SCORE, html);
    appendRubricSection(report, html);
    appendMetricSection(
        "Generated Explanation Evaluation",
        report.explanationPassRate(),
        report,
        Stage.EXPLANATION,
        html);
    return html.append(HTML_SUFFIX).toString();
  }

  private static void appendGeneralInformation(EvaluationReport report, StringBuilder html) {
    html.append("<section><h2>General information</h2>");
    appendTableStart(html, "Field", "Value");
    appendRow(html, "Run ID", report.runId());
    appendRow(html, "Dataset revision", report.datasetRevision());
    appendRow(html, "Started at (UTC)", report.startedAt());
    appendRow(html, "Ended at (UTC)", report.endedAt());
    appendRow(html, "Mode", report.mode());
    appendRow(html, "Retrieval cutoff", report.retrievalK());
    appendRow(html, "Ranking cutoff", report.rankingK());
    appendRow(html, "Chat model", report.chatModelId());
    appendRow(html, "Evaluator", report.evaluatorId());
    appendRow(html, "Integration mode", report.integrationMode());
    appendRow(html, "Matching chunk size", report.matchingConfiguration().chunkSize());
    appendRow(html, "Matching pool cap", report.matchingConfiguration().poolCap());
    appendRow(html, "Matching maximum results", report.matchingConfiguration().maxResults());
    appendRow(html, "Selected cases", report.selectedCases());
    appendRow(html, "Completed cases", report.completedCases());
    appendRow(html, "Failed cases", report.failedCases());
    if (hasRankingMetrics(report.mode())) {
      appendRow(html, "Match-band accuracy", report.matchBandAccuracy().value());
    }
    appendRow(html, "Not applicable cases", report.notApplicableCases());
    appendRow(html, "Run status", report.status());
    appendRow(html, "Run failure category", report.runFailureCategory());
    appendTableBodyEnd(html);
    html.append("<h3>Case status</h3>");
    html.append("<div class=\"table-scroll\"><table><thead><tr>")
        .append("<th scope=\"col\">Job ID</th><th scope=\"col\">Status</th>")
        .append("</tr></thead><tbody>");
    for (EvaluationCaseReport evaluationCase : report.cases()) {
      html.append("<tr><td>")
          .append(escapeHtml(evaluationCase.jobId()))
          .append("</td><td>")
          .append(escapeHtml(evaluationCase.status()))
          .append("</td></tr>");
    }
    appendTableBodyEnd(html);
    html.append("</section>");
  }

  private static void appendMatchBandAccuracy(EvaluationReport report, StringBuilder html) {
    if (!hasRankingMetrics(report.mode())) {
      return;
    }
    html.append("<section><h2>Match Band Accuracy</h2>")
        .append("<p>Exact agreement between returned agent bands and recruiter labels. ")
        .append("Unjudged returned candidates are excluded from accuracy.</p>");
    appendTableStart(html, "Measure", "Value");
    appendRow(html, "Macro exact accuracy", report.matchBandAccuracy().value());
    appendRow(html, "Applicable cases", report.matchBandAccuracy().observationsIncluded());
    appendRow(html, "Failed cases", report.matchBandAccuracy().failedCases());
    appendRow(html, "Not applicable cases", report.matchBandAccuracy().notApplicableCases());
    appendTableBodyEnd(html);
    html.append("<h3>Case results and confusion matrices</h3>")
        .append("<div class=\"table-scroll\"><table class=\"accuracy-table\"><colgroup>")
        .append("<col class=\"accuracy-job\"><col class=\"accuracy-status\">")
        .append("<col class=\"accuracy-score\"><col class=\"accuracy-coverage\">")
        .append("<col class=\"accuracy-counts\"><col class=\"accuracy-matrix\">")
        .append("<col class=\"accuracy-bands\"></colgroup><thead><tr>")
        .append("<th scope=\"col\">Job ID</th><th scope=\"col\">Status</th>")
        .append("<th scope=\"col\">Exact accuracy</th><th scope=\"col\">Label coverage</th>")
        .append("<th scope=\"col\">Counts</th>")
        .append("<th scope=\"col\">Confusion matrix (recruiter → agent)</th>")
        .append("<th scope=\"col\">Per-band precision / recall / F1</th>")
        .append("</tr></thead><tbody>");
    for (EvaluationCaseReport evaluationCase : report.cases()) {
      MatchBandAccuracyReport accuracy = evaluationCase.matchBandAccuracy();
      html.append("<tr><td>")
          .append(escapeHtml(evaluationCase.jobId()))
          .append("</td><td>")
          .append(escapeHtml(accuracy.status()))
          .append("</td><td>")
          .append(escapeHtml(display(accuracy.accuracy())))
          .append(
              accuracy.notApplicableReason() == null
                  ? ""
                  : " (" + escapeHtml(accuracy.notApplicableReason()) + ")")
          .append("</td><td>")
          .append(escapeHtml(display(accuracy.coverage())))
          .append("</td><td>")
          .append(escapeHtml(accuracyCounts(accuracy)))
          .append("</td><td><pre>")
          .append(escapeHtml(confusionMatrix(accuracy.confusionMatrix())))
          .append("</pre></td><td><pre>")
          .append(escapeHtml(perBandMetrics(accuracy.perBandMetrics())))
          .append("</pre></td></tr>");
    }
    appendTableBodyEnd(html);
    html.append("</section>");
  }

  private static boolean hasRankingMetrics(EvaluationMode mode) {
    return mode == EvaluationMode.RANKING || mode == EvaluationMode.ALL;
  }

  private static String accuracyCounts(MatchBandAccuracyReport accuracy) {
    return "exact="
        + accuracy.exactMatches()
        + "/"
        + accuracy.labeledReturnedCandidates()
        + ", unjudged returned="
        + accuracy.unjudgedReturnedCandidates()
        + ", labeled not returned="
        + accuracy.labeledCandidatesNotReturned();
  }

  private static String confusionMatrix(Map<String, Map<String, Integer>> matrix) {
    if (matrix.isEmpty()) {
      return "N/A";
    }
    return matrix.entrySet().stream()
        .map(
            entry ->
                entry.getKey()
                    + " → "
                    + java.util.Arrays.stream(MatchBand.values())
                        .map(
                            band ->
                                band.label() + "=" + entry.getValue().getOrDefault(band.label(), 0))
                        .collect(Collectors.joining(", ")))
        .collect(Collectors.joining("\n"));
  }

  private static String perBandMetrics(Map<String, BandClassificationMetrics> metrics) {
    if (metrics.isEmpty()) {
      return "N/A";
    }
    return metrics.entrySet().stream()
        .map(
            entry ->
                entry.getKey()
                    + ": P="
                    + display(entry.getValue().precision().value())
                    + ", R="
                    + display(entry.getValue().recall().value())
                    + ", F1="
                    + display(entry.getValue().f1().value()))
        .collect(java.util.stream.Collectors.joining("\n"));
  }

  private static void appendCountSection(
      String title, EvaluationReport report, Stage stage, StringBuilder html) {
    html.append("<section><h2>")
        .append(escapeHtml(title))
        .append("</h2>")
        .append("<p>Descriptive distribution only; not a rubric accuracy measure.</p>")
        .append("<div class=\"table-scroll\"><table><thead><tr>")
        .append("<th scope=\"col\">Job ID</th><th scope=\"col\">Status</th>")
        .append("<th scope=\"col\">Counts</th></tr></thead><tbody>");
    for (EvaluationCaseReport evaluationCase : report.cases()) {
      EvaluationStageReport stageReport = stage.get(evaluationCase);
      html.append("<tr><td>").append(escapeHtml(evaluationCase.jobId())).append("</td>");
      if (stageReport == null) {
        html.append("<td>N/A</td><td>N/A</td>");
      } else {
        html.append("<td>")
            .append(escapeHtml(stageReport.status()))
            .append("</td><td>")
            .append(escapeHtml(formatCounts(stageReport.counts())))
            .append("</td>");
      }
      html.append("</tr>");
    }
    appendTableBodyEnd(html);
    html.append("</section>");
  }

  private static void appendRubricSection(EvaluationReport report, StringBuilder html) {
    boolean hasRubricCandidates =
        report.cases().stream()
            .anyMatch(evaluationCase -> !evaluationCase.rubricCandidates().isEmpty());
    html.append("<section><h2>Candidate Rubric Details</h2>")
        .append("<p>Citation text is included as evidence for each criterion.</p>")
        .append("<div class=\"table-scroll\"><table class=\"rubric-table\"><colgroup>")
        .append("<col class=\"rubric-job\"><col class=\"rubric-candidate\">")
        .append("<col class=\"rubric-rank\"><col class=\"rubric-total\">")
        .append("<col class=\"rubric-criterion\"><col class=\"rubric-weight\">")
        .append("<col class=\"rubric-raw\"><col class=\"rubric-weighted\">")
        .append("<col class=\"rubric-citation\"></colgroup><thead><tr>")
        .append("<th scope=\"col\">Job ID</th><th scope=\"col\">Candidate</th>")
        .append("<th scope=\"col\">Rank</th><th scope=\"col\">Weighted total</th>")
        .append("<th scope=\"col\">Criterion</th><th scope=\"col\">Weight</th>")
        .append("<th scope=\"col\">Raw score</th><th scope=\"col\">Weighted score</th>")
        .append("<th scope=\"col\">Evidence citation</th></tr></thead><tbody>");
    for (EvaluationCaseReport evaluationCase : report.cases()) {
      for (EvaluationRubricCandidateReport candidate : evaluationCase.rubricCandidates()) {
        appendRubricRows(html, evaluationCase.jobId(), candidate);
      }
    }
    if (!hasRubricCandidates) {
      html.append("<tr><td colspan=\"9\">No rubric details available for this run.</td></tr>");
    }
    appendTableBodyEnd(html);
    html.append("</section>");
  }

  private static void appendRubricRows(
      StringBuilder html, String jobId, EvaluationRubricCandidateReport candidate) {
    var breakdown = candidate.rubricBreakdown();
    appendRubricRow(html, jobId, candidate, "Required skills", breakdown.requiredSkills());
    appendRubricRow(html, jobId, candidate, "Years of experience", breakdown.yearsOfExperience());
    appendRubricRow(
        html, jobId, candidate, "Professional experience", breakdown.professionalExperience());
    appendRubricRow(html, jobId, candidate, "Certifications", breakdown.certifications());
  }

  private static void appendRubricRow(
      StringBuilder html,
      String jobId,
      EvaluationRubricCandidateReport candidate,
      String criterion,
      RubricCriterionScore score) {
    html.append("<tr><td>")
        .append(escapeHtml(jobId))
        .append("</td><td>")
        .append(escapeHtml(candidate.candidateId()))
        .append("</td><td>")
        .append(escapeHtml(candidate.rank()))
        .append("</td><td>")
        .append(escapeHtml(candidate.weightedTotalScore()))
        .append("</td><td>")
        .append(escapeHtml(criterion))
        .append("</td><td>")
        .append(escapeHtml(score.weight()))
        .append("</td><td>")
        .append(escapeHtml(score.rawScore()))
        .append("</td><td>")
        .append(escapeHtml(score.weightedScore()))
        .append("</td><td>")
        .append(escapeHtml(score.citation()))
        .append("</td></tr>");
  }

  private static void appendMetricSection(
      String title,
      EvaluationMetricSummary metric,
      EvaluationReport report,
      Stage stage,
      StringBuilder html) {
    html.append("<section><h2>").append(escapeHtml(title)).append("</h2>");
    appendTableStart(html, "Measure", "Value");
    appendRow(html, "Aggregate score", metric.value());
    appendRow(html, "Observations included", metric.observationsIncluded());
    appendRow(html, "Failed cases", metric.failedCases());
    appendRow(html, "Not applicable cases", metric.notApplicableCases());
    appendTableBodyEnd(html);
    html.append("<h3>Case results</h3>")
        .append("<div class=\"table-scroll\"><table class=\"case-table\"><colgroup>")
        .append("<col class=\"case-job\"><col class=\"case-status\">")
        .append("<col class=\"case-score\"><col class=\"case-reason\">")
        .append("<col class=\"case-failure\"><col class=\"case-counts\">")
        .append("</colgroup><thead><tr>")
        .append("<th scope=\"col\">Job ID</th><th scope=\"col\">Status</th>")
        .append("<th scope=\"col\">Score</th><th scope=\"col\">Not applicable reason</th>")
        .append("<th scope=\"col\">Failure category</th><th scope=\"col\">Counts</th>")
        .append("</tr></thead><tbody>");
    for (EvaluationCaseReport evaluationCase : report.cases()) {
      EvaluationStageReport stageReport = stage.get(evaluationCase);
      html.append("<tr><td>").append(escapeHtml(evaluationCase.jobId())).append("</td>");
      appendStageValues(html, stageReport);
      html.append("</tr>");
    }
    appendTableBodyEnd(html);
    html.append("</section>");
  }

  private static void appendStageValues(StringBuilder html, EvaluationStageReport stage) {
    if (stage == null) {
      html.append("<td>N/A</td><td>N/A</td><td>N/A</td><td>N/A</td><td>N/A</td>");
      return;
    }
    html.append("<td>")
        .append(escapeHtml(stage.status()))
        .append("</td><td>")
        .append(escapeHtml(stage.score()))
        .append("</td><td>")
        .append(escapeHtml(stage.notApplicableReason()))
        .append("</td><td>")
        .append(escapeHtml(stage.failureCategory()))
        .append("</td><td>")
        .append(escapeHtml(formatCounts(stage.counts())))
        .append("</td>");
  }

  private static void appendTableStart(
      StringBuilder html, String firstHeading, String secondHeading) {
    html.append("<div class=\"table-scroll\"><table><thead><tr><th scope=\"col\">")
        .append(escapeHtml(firstHeading))
        .append("</th><th scope=\"col\">")
        .append(escapeHtml(secondHeading))
        .append("</th></tr></thead><tbody>");
  }

  private static void appendTableEnd(StringBuilder html) {
    appendTableBodyEnd(html);
    html.append("</section>");
  }

  private static void appendTableBodyEnd(StringBuilder html) {
    html.append("</tbody></table></div>");
  }

  private static void appendRow(StringBuilder html, String label, Object value) {
    html.append("<tr><td>")
        .append(escapeHtml(label))
        .append("</td><td>")
        .append(escapeHtml(display(value)))
        .append("</td></tr>");
  }

  private enum Stage {
    RETRIEVAL {
      @Override
      EvaluationStageReport get(EvaluationCaseReport evaluationCase) {
        return evaluationCase.retrieval();
      }
    },
    RANKING {
      @Override
      EvaluationStageReport get(EvaluationCaseReport evaluationCase) {
        return evaluationCase.ranking();
      }
    },
    EXPLANATION {
      @Override
      EvaluationStageReport get(EvaluationCaseReport evaluationCase) {
        return evaluationCase.explanation();
      }
    },
    MATCH_SCORE {
      @Override
      EvaluationStageReport get(EvaluationCaseReport evaluationCase) {
        return evaluationCase.matchScore();
      }
    };

    abstract EvaluationStageReport get(EvaluationCaseReport evaluationCase);
  }

  private static String formatCounts(Map<String, Integer> counts) {
    if (counts.isEmpty()) {
      return "N/A";
    }
    return new TreeMap<>(counts)
        .entrySet().stream()
            .map(count -> count.getKey() + "=" + count.getValue())
            .collect(java.util.stream.Collectors.joining(", "));
  }

  private static String display(Object value) {
    return value == null ? "N/A" : value.toString();
  }

  private static String escapeHtml(Object value) {
    return escapeHtml(display(value));
  }

  private static String escapeHtml(String value) {
    if (value == null) {
      return "";
    }
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;");
  }
}

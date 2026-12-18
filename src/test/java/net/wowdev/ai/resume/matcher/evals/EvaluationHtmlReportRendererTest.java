package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EvaluationHtmlReportRendererTest {

  @Test
  void shouldRenderSectionsAndEscapeDynamicCaseText() {
    EvaluationReport report = reportWithUnsafeJobId("<script>alert('x')</script>");

    String html = new EvaluationHtmlReportRenderer().render(report);

    assertThat(html)
        .contains(
            "<h2>General information</h2>",
            "<h2>Recall@20</h2>",
            "<h2>NDCG@5</h2>",
            "<h2>Match Band Accuracy</h2>",
            "<h2>Generated Explanation Evaluation</h2>",
            "Returned Score Bands (descriptive only)",
            "<h3>Case status</h3>",
            "<h3>Case results</h3>",
            "<table class=\"rubric-table\">",
            "<col class=\"rubric-citation\">",
            ".rubric-citation { width: 25%; }",
            "<table class=\"case-table\">",
            "<table class=\"accuracy-table\">",
            "strong match → no match=0, low match=0, good match=0, strong match=1",
            "<col class=\"case-counts\">",
            ".case-reason { width: 22%; }",
            "table-layout: fixed;",
            "NO_CANDIDATES",
            "count=2",
            "&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;",
            "<table>",
            "tbody td {",
            "font-family: ui-monospace",
            "background: #f3f6fb")
        .doesNotContain("<script", "alert('x')", "http://", "https://");
    assertThat(html.split("<section>")).hasSize(8);
  }

  private static EvaluationReport reportWithUnsafeJobId(String jobId) {
    EvaluationStageReport completedStage =
        new EvaluationStageReport(
            EvaluationStageStatus.COMPLETED, 1.0, null, null, Map.of("count", 2));
    EvaluationStageReport notApplicableStage =
        new EvaluationStageReport(
            EvaluationStageStatus.NOT_APPLICABLE, null, "NO_CANDIDATES", null, Map.of());
    return new EvaluationReport(
        "run-123",
        "sha256:revision",
        "2026-12-14T00:00:00Z",
        "2026-12-14T00:01:00Z",
        EvaluationMode.ALL,
        20,
        5,
        "chat-model",
        "relevancy-evaluator",
        new EvaluationMatchingConfiguration(10, 20, 10),
        "LIVE",
        1,
        1,
        0,
        0,
        EvaluationRunStatus.COMPLETED,
        null,
        new EvaluationMetricSummary(1.0, 1, 0, 0),
        new EvaluationMetricSummary(1.0, 1, 0, 0),
        new EvaluationMetricSummary(1.0, 1, 0, 0),
        new EvaluationMetricSummary(1.0, 1, 0, 0),
        List.of(
            new EvaluationCaseReport(
                jobId,
                EvaluationRunStatus.COMPLETED,
                completedStage,
                notApplicableStage,
                new MatchBandAccuracyReport(
                    EvaluationStageStatus.COMPLETED,
                    1.0,
                    null,
                    null,
                    1.0,
                    2,
                    2,
                    1,
                    0,
                    Map.of(
                        "strong match",
                        Map.of(
                            "no match", 0,
                            "low match", 0,
                            "good match", 0,
                            "strong match", 1)),
                    Map.of()),
                completedStage,
                completedStage,
                List.of())));
  }
}

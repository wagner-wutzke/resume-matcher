package net.wowdev.ai.resume.matcher.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.junit.jupiter.api.Test;

class CandidateMatchAggregatorTest {

  @Test
  void shouldOrderCandidatesGloballyByWeightedTotalAcrossChunks() {
    CandidateMatchAggregator aggregator = aggregator(10);
    List<Candidate> candidates =
        List.of(candidate("z"), candidate("a"), candidate("m"), candidate("b"));
    List<List<CandidateChunkRanking>> chunkRankings =
        List.of(
            List.of(ranking("z", 1, "55.0", 2, 4), ranking("a", 2, "90.0", 4, 3)),
            List.of(ranking("m", 1, "70.0", 3, 2), ranking("b", 2, "90.0", 4, 3)));

    List<RankedCandidate> result = aggregator.aggregate(candidates, chunkRankings);

    assertThat(result).extracting(RankedCandidate::rank).containsExactly(1, 2, 3, 4);
    assertThat(result)
        .extracting(item -> item.candidate().id())
        .containsExactly("a", "b", "m", "z");
    assertThat(result)
        .extracting(item -> item.rubricScore().weightedTotalScore())
        .containsExactly(
            new BigDecimal("90.0"),
            new BigDecimal("90.0"),
            new BigDecimal("70.0"),
            new BigDecimal("55.0"));
  }

  @Test
  void shouldBreakTotalTiesBySkillsExperienceThenCandidateId() {
    CandidateMatchAggregator aggregator = aggregator(10);
    List<Candidate> candidates =
        List.of(candidate("z"), candidate("y"), candidate("b"), candidate("a"));
    List<List<CandidateChunkRanking>> rankings =
        List.of(
            List.of(
                ranking("z", 1, "80.0", 4, 5),
                ranking("y", 2, "80.0", 5, 1),
                ranking("b", 3, "80.0", 5, 3),
                ranking("a", 4, "80.0", 5, 3)));

    List<RankedCandidate> result = aggregator.aggregate(candidates, rankings);

    assertThat(result)
        .extracting(item -> item.candidate().id())
        .containsExactly("a", "b", "y", "z");
  }

  @Test
  void shouldIncludeAllCandidatesRegardlessOfWeightedTotal() {
    CandidateMatchAggregator aggregator = aggregator(10);
    List<Candidate> candidates =
        List.of(candidate("below"), candidate("threshold"), candidate("above"));
    List<List<CandidateChunkRanking>> rankings =
        List.of(
            List.of(
                ranking("below", 1, "90.0", 5, 5),
                ranking("threshold", 2, "70.0", 4, 4),
                ranking("above", 3, "60.0", 3, 3)));

    List<RankedCandidate> result = aggregator.aggregate(candidates, rankings);

    assertThat(result).extracting(RankedCandidate::rank).containsExactly(1, 2, 3);
    assertThat(result)
        .extracting(item -> item.candidate().id())
        .containsExactly("below", "threshold", "above");
  }

  @Test
  void shouldLimitOnlyAfterGlobalOrderingAndKeepContiguousRanks() {
    CandidateMatchAggregator aggregator = aggregator(2);
    List<Candidate> candidates =
        List.of(candidate("low"), candidate("highest"), candidate("middle"));
    List<List<CandidateChunkRanking>> rankings =
        List.of(
            List.of(ranking("low", 1, "50.0", 2, 2), ranking("highest", 2, "100.0", 5, 5)),
            List.of(ranking("middle", 1, "80.0", 4, 4)));

    List<RankedCandidate> result = aggregator.aggregate(candidates, rankings);

    assertThat(result).extracting(RankedCandidate::rank).containsExactly(1, 2);
    assertThat(result)
        .extracting(item -> item.candidate().id())
        .containsExactly("highest", "middle");
  }

  @Test
  void shouldReturnCandidatesWithLowWeightedScores() {
    CandidateMatchAggregator aggregator = aggregator(10);
    List<Candidate> candidates = List.of(candidate("first"), candidate("second"));
    List<List<CandidateChunkRanking>> rankings =
        List.of(List.of(ranking("first", 1, "90.0", 5, 5), ranking("second", 2, "80.0", 4, 4)));

    assertThat(aggregator.aggregate(candidates, rankings)).hasSize(2);
  }

  @Test
  void shouldRejectRankingForUnknownCandidateId() {
    CandidateMatchAggregator aggregator = aggregator(10);

    assertThatThrownBy(
            () ->
                aggregator.aggregate(
                    List.of(candidate("known")),
                    List.of(List.of(ranking("unknown", 1, "90.0", 5, 5)))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Chunk ranking references an unknown candidate ID");
  }

  @Test
  void shouldRejectIncompleteRankingOutput() {
    CandidateMatchAggregator aggregator = aggregator(10);

    assertThatThrownBy(
            () ->
                aggregator.aggregate(
                    List.of(candidate("one"), candidate("two")),
                    List.of(List.of(ranking("one", 1, "90.0", 5, 5)))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Chunk rankings do not cover the candidate pool");
  }

  private CandidateMatchAggregator aggregator(int maxResults) {
    return new CandidateMatchAggregator(
        new CandidateMatchingProperties(String.valueOf(maxResults), "50", "10"));
  }

  private CandidateChunkRanking ranking(
      String candidateId,
      int chunkOrder,
      String weightedTotal,
      int requiredSkillsScore,
      int experienceScore) {
    RubricBreakdown breakdown =
        new RubricBreakdown(
            criterion("40", requiredSkillsScore),
            criterion("15", experienceScore),
            criterion("30", 0),
            criterion("15", 0));
    CandidateRubricScore rubricScore =
        new CandidateRubricScore(new BigDecimal(weightedTotal), breakdown);
    return new CandidateChunkRanking(
        candidateId, chunkOrder, "Evidence from supplied candidate data.", rubricScore);
  }

  private RubricCriterionScore criterion(String weight, int rawScore) {
    return new RubricCriterionScore(
        new BigDecimal(weight), rawScore, new BigDecimal("0.0"), "Evidence");
  }

  private Candidate candidate(String id) {
    return new Candidate(
        id,
        id + "@example.com",
        id,
        "Brazil",
        "São Paulo",
        "Engineer",
        "Java",
        "Remote",
        "5 years",
        List.of());
  }
}

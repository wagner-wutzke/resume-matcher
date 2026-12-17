package net.wowdev.ai.resume.matcher.matching;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.springframework.stereotype.Component;

@Component
public class CandidateMatchAggregator {

  private final CandidateMatchingProperties properties;

  public CandidateMatchAggregator(CandidateMatchingProperties properties) {
    this.properties = properties;
  }

  public List<RankedCandidate> aggregate(
      List<Candidate> candidates, List<List<CandidateChunkRanking>> chunkRankings) {
    if (candidates == null || chunkRankings == null) {
      throw new IllegalArgumentException("Candidates and chunk rankings must not be null");
    }

    Map<String, Candidate> candidatesById = new HashMap<>();
    for (Candidate candidate : candidates) {
      if (candidate == null || candidate.id() == null || candidate.id().isBlank()) {
        throw new IllegalArgumentException("Candidate pool contains an invalid candidate");
      }
      if (candidatesById.putIfAbsent(candidate.id(), candidate) != null) {
        throw new IllegalArgumentException("Candidate pool contains duplicate candidate IDs");
      }
    }

    List<RankedCandidateWithScore> rankedCandidates = new ArrayList<>();
    Set<String> rankedCandidateIds = new HashSet<>();
    for (List<CandidateChunkRanking> chunk : chunkRankings) {
      if (chunk == null) {
        throw new IllegalArgumentException("Chunk rankings must not contain null chunks");
      }
      for (CandidateChunkRanking ranking : chunk) {
        if (ranking == null
            || ranking.candidateId() == null
            || !rankedCandidateIds.add(ranking.candidateId())) {
          throw new IllegalArgumentException("Chunk rankings contain invalid or duplicate IDs");
        }
        Candidate candidate = candidatesById.get(ranking.candidateId());
        if (candidate == null) {
          throw new IllegalArgumentException("Chunk ranking references an unknown candidate ID");
        }
        if (ranking.rubricScore() == null || ranking.rubricScore().rubricBreakdown() == null) {
          throw new IllegalArgumentException("Chunk ranking contains an invalid rubric score");
        }
        rankedCandidates.add(
            new RankedCandidateWithScore(candidate, ranking.explanation(), ranking.rubricScore()));
      }
    }
    if (!rankedCandidateIds.equals(candidatesById.keySet())) {
      throw new IllegalArgumentException("Chunk rankings do not cover the candidate pool");
    }

    rankedCandidates.sort(
        Comparator.comparing(
                (RankedCandidateWithScore result) -> result.rubricScore().weightedTotalScore())
            .reversed()
            .thenComparing(
                Comparator.comparingInt(
                        (RankedCandidateWithScore result) ->
                            result.rubricScore().rubricBreakdown().requiredSkills().rawScore())
                    .reversed())
            .thenComparing(
                Comparator.comparingInt(
                        (RankedCandidateWithScore result) ->
                            result.rubricScore().rubricBreakdown().yearsOfExperience().rawScore())
                    .reversed())
            .thenComparing(result -> result.candidate().id()));

    List<RankedCandidate> limitedResults = new ArrayList<>();
    for (int index = 0;
        index < Math.min(rankedCandidates.size(), properties.getMaxResults());
        index++) {
      RankedCandidateWithScore result = rankedCandidates.get(index);
      limitedResults.add(
          new RankedCandidate(
              result.candidate(), index + 1, result.explanation(), result.rubricScore()));
    }
    return List.copyOf(limitedResults);
  }

  private record RankedCandidateWithScore(
      Candidate candidate, String explanation, CandidateRubricScore rubricScore) {}
}

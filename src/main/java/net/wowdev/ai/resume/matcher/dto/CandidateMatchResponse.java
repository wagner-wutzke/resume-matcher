package net.wowdev.ai.resume.matcher.dto;

import java.util.List;
import net.wowdev.ai.resume.matcher.matching.RequestInformationResponse;

public record CandidateMatchResponse(
    String positionId,
    List<CandidateMatchItemResponse> items,
    RequestInformationResponse requestInformation) {

  public CandidateMatchResponse(String positionId, List<CandidateMatchItemResponse> items) {
    this(positionId, items, null);
  }

  public CandidateMatchResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}

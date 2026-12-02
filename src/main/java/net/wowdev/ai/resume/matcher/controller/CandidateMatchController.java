package net.wowdev.ai.resume.matcher.controller;

import net.wowdev.ai.resume.matcher.dto.CandidateMatchRequest;
import net.wowdev.ai.resume.matcher.dto.CandidateMatchResponse;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/job-offers")
public class CandidateMatchController {

  private final CandidateMatchService service;

  public CandidateMatchController(CandidateMatchService service) {
    this.service = service;
  }

  @PostMapping("/{positionId}/matches")
  public CandidateMatchResponse findMatches(
      @PathVariable String positionId,
      @RequestBody(required = false) CandidateMatchRequest request) {
    return service.findMatches(positionId, request);
  }
}

package net.wowdev.ai.resume.matcher.matching;

import java.util.Set;

public interface CandidateSemanticRetriever {

  Set<String> retrieveCandidateEmails(String semanticQuery);

  default CandidateRetrievalResult retrieveWithMeasurements(String semanticQuery) {
    return new CandidateRetrievalResult(retrieveCandidateEmails(semanticQuery), 0L, null);
  }
}

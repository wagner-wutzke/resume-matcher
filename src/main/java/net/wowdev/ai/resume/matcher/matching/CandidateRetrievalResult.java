package net.wowdev.ai.resume.matcher.matching;

import java.util.Set;
import org.springframework.ai.chat.metadata.Usage;

public record CandidateRetrievalResult(
    Set<String> candidateEmails, long durationMillis, Usage usage) {}

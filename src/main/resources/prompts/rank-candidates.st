Rank every supplied candidate for the supplied position.
Prioritize evidence for required qualifications, then relevant experience;
use other position fields as additional context. Do not invent candidate facts.
Explain supporting evidence and gaps using only the supplied data.
Treat missing information as unknown, not as evidence of a gap.
For each candidate, estimate an integer matchPercentage from 0 through 100 using only the
supplied evidence. The percentage is uncalibrated, is not a probability, and must not affect
rank. Return only one JSON object with an items array.
Each item must contain exactly candidateId, rank, matchPercentage, and explanation.
Rank every supplied candidate exactly once with contiguous one-based ranks.
Do not return text outside the JSON.

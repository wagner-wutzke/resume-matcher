# Feature Specification: 08 — Structured Weighted Rubric Matching

- **Status:** [ ] Draft | [ ] Approved for Design | [x] In Implementation | [ ] Completed
- **Author/Agent:** @architect
- **Date:** 2026-12-02

## 1. Objective

Rank the candidates returned by Feature 05 against a selected job position using four explicit,
weighted criteria: required skills, years of experience, professional experience, and
certifications. Return the weighted scores and resume-grounded citations so a recruiter can
understand each candidate's ranking.

## 2. Context

Feature 05 already retrieves a bounded pool of candidates, loads their structured data from
MongoDB, and asks an LLM to rank each chunk. Its current ranking prompt prioritizes required
qualifications and relevant experience and returns a match percentage and explanation. This
feature replaces that ranking evaluation and cross-chunk ordering with a structured weighted
rubric. The existing position selection, semantic retrieval, candidate resolution, chunk execution,
  matching endpoint, configurable minimum-match filter (default 60%), and empty/error UI states
remain in effect unless this specification explicitly changes them.

Candidate data includes profile fields, a derived `yearsOfExperience`, structured work experiences,
and a list of certifications. The matching prompt must use only the supplied structured candidate
data and position data. It must not receive the original resume document, candidate email, vector
payloads, or embedding values.

## 3. Feature Scope

### In Scope

- Evaluate each supplied candidate against the selected position using the four rubric criteria
  defined in BR01.
- Apply custom criterion weights supplied with the structured position input, or the defaults in
  BR02 when custom weights are absent.
- Assign a 0–5 raw score and a resume-grounded citation for each criterion.
- Calculate criterion weighted scores and a 0–100 weighted total.
- Rank candidates by the weighted rubric, with deterministic tie-breaking.
- Return the weighted total and complete criterion breakdown with each API match item.
- Present the weighted total and criterion evidence in the matching results and candidate match
  details views.
- Keep the existing integer `matchPercentage` as an uncalibrated, separate display estimate and
  omit candidates below the configured minimum match percentage (default 60%).

### Out of Scope

- Changing Qdrant retrieval, candidate pool limits, candidate deduplication, or MongoDB candidate
  resolution defined by Feature 05.
- Extracting new candidate attributes or changing resume ingestion. This feature consumes the
  existing candidate profile, derived experience total, work experiences, skills, and
  certifications.
- Creating a rubric editor or changing the job offer form. A design must define how optional custom
  criterion weights enter the structured position input without changing this requirement's
  scoring rules.
- Persisting match history, rubric evaluations, or model responses.
- Using any criteria beyond required skills, years of experience, professional experience, and
  certifications to score or rank candidates.
- Replacing the existing match percentage with the weighted total, or treating either number as a
  probability.

## 4. Business Rules

- **BR01 — Four scoring criteria:** Score every candidate independently on these four criteria:
  1. `requiredSkills`: evidence that the candidate's listed skills meet the position's explicit
     required skills or qualifications.
  2. `yearsOfExperience`: evidence that the candidate's structured total experience meets the
     position's stated years-of-experience requirement. Use the supplied `yearsOfExperience` values;
     do not recalculate or infer durations during ranking.
  3. `professionalExperience`: relevance of the candidate's reported roles, responsibilities, and
     achievements to the position's duties and professional context. Do not score duration here;
     duration belongs only to `yearsOfExperience`.
  4. `certifications`: evidence that the candidate's listed certifications meet certifications
     explicitly required or relevant to the position's stated qualifications.
     Other position fields may clarify these criteria but must not become additional scoring criteria.
- **BR02 — Effective weights:** Use custom weights supplied in the structured position input when
  present. If none are supplied, use these defaults:

  | Criterion                | Default weight |
  |--------------------------|---------------|
| `requiredSkills`         | 35%           |
  | `yearsOfExperience`      | 15%           |
  | `professionalExperience` | 30%           |
| `certifications`         | 20%           |

  Each weight is a finite, non-negative percentage and all four weights must sum to exactly 100%.
  Do not silently normalize invalid weights. A supplied set that is missing a criterion, contains
  an invalid value, or does not sum to 100% is invalid input and fails the match request.
- **BR03 — Raw score scale:** Give each criterion an integer raw score from 0 through 5: 0 means
  no evidence or unknown; 1 means minimal match; 2 means limited match; 3 means partial or adjacent
  match; 4 means strong match; and 5 means an exact or fully evidenced match.
- **BR04 — Weighted calculation:** For each criterion, calculate
  `weightedScore = (rawScore / 5) * weight`. Sum the four criterion weighted scores to calculate
  `weightedTotalScore`, from 0 through 100. Use the effective weights from BR02. The application
  must calculate or verify these values from the raw scores and weights rather than trusting
  arithmetic returned by the model. Round each criterion's calculated weighted score to one decimal
  place using standard half-up rounding. Set `weightedTotalScore` to the sum of the four rounded
  criterion scores, also rounded to one decimal place.
- **BR05 — Evidence and citations:** Use only the supplied structured position and candidate data.
  Do not invent, assume, or extrapolate candidate facts. Every criterion must include an exact
  quote or a specific field/role reference from that candidate's supplied resume-derived data. If
  the candidate data contains no evidence for a criterion, set its raw score to 0 and its citation
  exactly to `No evidence provided.` Missing information is unknown, never a negative gap.
- **BR06 — Match percentage and minimum:** Continue to return an integer `matchPercentage` from 0
  through 100 based only on supplied evidence. It is uncalibrated and is not a probability. It does not affect
  weighted totals, ranking, or tie-breaking. Configure the minimum eligible percentage through
  `candidate.matching.minimum-match-percentage` in `application.yaml`, with a default of 60. It must
  be an integer from 0 through 100 inclusive; invalid configuration prevents application startup.
  Candidates below this value are omitted from the final result set; candidates exactly at the
  configured minimum remain eligible.
- **BR07 — Final ranking:** Sort candidates by descending `weightedTotalScore`. Break exact ties by
  descending `requiredSkills` raw score, then descending `yearsOfExperience` raw score. If these
  values also tie, sort by candidate ID in ascending lexical order. Assign contiguous one-based
  final ranks after sorting and filtering, then apply the Feature 05 result limit.
- **BR08 — Candidate coverage:** Evaluate every candidate in every supplied chunk exactly once.
  After all chunks complete, combine their evaluations into one final ranking. Do not use vector
  similarity scores, retrieval ordering, match percentages, or chunk-local ranking to alter the
  weighted ordering.
- **BR09 — No candidates:** If the resolved candidate pool is empty, return a successful empty
  result without invoking the LLM. If candidates are evaluated but all are omitted by BR06, return
  a successful empty result.
- **BR10 — Read-only and privacy:** Ranking does not modify candidate or position records. Do not
  log or return candidate emails, resume text, prompts, raw model responses, vector payloads, or
  embedding values.

## 5. Functional Requirements

### FR01 — Build the structured ranking input

For each ranking chunk, supply the selected position's structured fields and effective rubric
weights, plus each candidate's stable ID, skills, years of experience, certifications, and
structured work experiences. Include other position fields only as supplementary context. Do not
include candidate email, source resume documents, Qdrant data, or vector values.

### FR02 — Request criterion scores and citations

Instruct the configured LLM to evaluate every supplied candidate across exactly the four criteria
in BR01. For every criterion, request its effective weight, integer raw score from 0 through 5,
weighted score using BR04, and citation following BR05. Request the evidence-based integer
`matchPercentage` and concise overall explanation. Require one evaluation for every candidate and
do not let the model introduce additional criteria or candidate facts.

### FR03 — Validate and calculate rubric results

Validate each chunk response as one JSON object with an `items` array. Reject invalid JSON,
missing/duplicate/out-of-chunk candidate IDs, incomplete criterion breakdowns, extra criteria,
invalid weights, raw scores outside 0–5 or not integers, missing citations, missing explanations,
and invalid match percentages. A citation must either be a non-empty reference/quote or exactly
`No evidence provided.` when the raw score is 0. Reject `No evidence provided.` for a score above
0.

Calculate the weighted scores and total using BR04. If the response contains calculated scores,
verify them against the raw scores and effective weights; reject material discrepancies. Any invalid
chunk response or worker failure fails the full match request. Do not return partial results or raw
model output.

### FR04 — Aggregate and rank candidates

Wait for all ranking chunks to complete. Combine all validated candidate breakdowns, apply the
configured `matchPercentage` cutoff in BR06, sort and tie-break according to BR07, assign contiguous
one-based final ranks, and then apply the existing maximum result limit. Never use chunk-local
rank, vector retrieval score/order, or `matchPercentage` as a ranking signal.

### FR05 — Extend the match response

Keep the existing Feature 05 match endpoint and response envelope. Extend each returned `items`
entry with:

- `weightedTotalScore`: numeric value from 0 through 100.
- `rubricBreakdown`: an object containing exactly `requiredSkills`, `yearsOfExperience`,
  `professionalExperience`, and `certifications`.
- Each criterion object contains `weight`, `rawScore`, `weightedScore`, and `citation`.

Retain the existing candidate summary, `rank`, `matchPercentage`, and `explanation` fields. Do not
expose prompts, raw model output, source resumes, candidate email, or vectors.

### FR06 — Display the weighted evaluation

Keep the existing match result ordering and candidate navigation. Display each candidate's weighted
total alongside the existing match percentage. In the candidate match-details view, display all
four criterion weights, raw scores, weighted scores, and citations, followed by the overall
explanation. Render candidate-derived text safely as text, not HTML. Preserve the empty-result
modal, the configured filter, and the existing behavior for failed requests.

### FR07 — Return model output as JSON

Require the ranking model to return only one valid JSON object, with no Markdown, code fences, or
text outside the object. The ranking response root contains an `items` array. Each candidate item
contains exactly these fields:

```json
{
  "candidateId": "candidate-id",
  "weightedTotalScore": 83.0,
  "matchPercentage": 85,
  "rubricBreakdown": {
    "requiredSkills": {
      "weight": 35,
      "rawScore": 5,
      "weightedScore": 35.0,
      "citation": "Candidate skills: Java, Spring"
    },
    "yearsOfExperience": {
      "weight": 15,
      "rawScore": 4,
      "weightedScore": 12.0,
      "citation": "yearsOfExperience: 8 years and 0 months"
    },
    "professionalExperience": {
      "weight": 30,
      "rawScore": 4,
      "weightedScore": 24.0,
      "citation": "Backend Engineer at Example Co.; responsibilities: built APIs"
    },
    "certifications": {
      "weight": 20,
      "rawScore": 3,
      "weightedScore": 12.0,
      "citation": "Certifications: AWS Certified Developer"
    }
  },
  "explanation": "Concise evidence-based summary of weighted strengths and unknown areas."
}
```

The example illustrates the schema only. Values must reflect each candidate's supplied data and
the effective weights; the application recalculates weighted values and assigns final `rank` in the
match API response.

## 6. Non-Functional Requirements

- **NFR01 — Evidence integrity:** Scores and citations must be traceable to the supplied structured
  candidate and position data; no candidate facts may be fabricated.
- **NFR02 — Determinism:** Given the same validated rubric weights and candidate evaluations, the
  application produces the same totals, tie-breaks, final ranks, and result limit.
- **NFR03 — Privacy:** Do not log or expose candidate emails, source resumes, prompt text, raw model
  responses, Qdrant payloads, or embeddings.
- **NFR04 — Failure isolation:** A failed or invalid chunk makes the complete match request fail;
  partial rankings are not returned. Other application features remain usable.
- **NFR05 — Testability:** Weight validation, score arithmetic, citation validation, response
  validation, tie-breaking, minimum-threshold configuration and filtering, result limiting, API
  serialization, and UI rendering
  must be independently testable.

## 7. Acceptance Criteria

### AC01 — Default weights

- **Given** a structured position input without custom criterion weights
- **When** the candidate rubric is evaluated
- **Then** the effective weights are 35% required skills, 15% years of experience, 30%
  professional experience, and 20% certifications, as configured in `application.yaml`.
- **And** the weights sum to 100%.

### AC02 — Custom weights

- **Given** a structured position input with valid custom weights for all four criteria summing to
  100%
- **When** a candidate is evaluated
- **Then** those weights are used in all weighted score calculations.
- **Given** weights are missing a criterion, outside the valid range, or do not sum to 100%
- **When** matching is requested
- **Then** the request fails with a controlled matching error and no partial results.

### AC03 — Criterion scoring and evidence

- **Given** a candidate has supplied structured evidence relevant to each criterion
- **When** the LLM evaluates the candidate
- **Then** each criterion receives an integer raw score from 0 through 5 and a citation grounded
  in the candidate's supplied data.
- **And** every criterion is evaluated independently using the definitions in BR01.

### AC04 — Unknown evidence

- **Given** the candidate data contains no evidence for one or more criteria
- **When** the candidate is evaluated
- **Then** each unsupported criterion receives raw score 0 and citation `No evidence provided.`
- **And** missing information is treated as unknown and is not described as a negative gap.

### AC05 — Weighted calculations

- **Given** valid raw scores and effective weights
- **When** the rubric result is calculated
- **Then** each weighted score equals `(rawScore / 5) * weight`.
- **And** `weightedTotalScore` equals the sum of the four weighted scores and is within 0–100.

### AC06 — Global ranking and ties

- **Given** more than one candidate has valid rubric results
- **When** final results are assembled across all chunks
- **Then** candidates are ordered by descending `weightedTotalScore` and receive contiguous
  one-based final ranks.
- **And** exact ties are resolved by required-skills raw score, then years-of-experience raw
  score, then candidate ID in ascending lexical order.
- **And** `matchPercentage`, chunk-local ranking, and retrieval ordering do not alter this order.

### AC07 — Match percentage and threshold

- **Given** candidates have evidence-based match percentages from 0 through 100
- **When** final results are assembled
- **Then** percentages remain uncalibrated display estimates and do not affect rubric ranking.
- **And** candidates below the configured minimum are omitted; candidates exactly at the minimum
  remain eligible for return.
- **And** with the default configuration, the minimum is 60%.
- **And** if all candidates are below the configured minimum, the successful response is empty.

### AC13 — Configurable minimum match percentage

- **Given** no `candidate.matching.minimum-match-percentage` value is configured
- **When** the application starts
- **Then** the minimum match percentage defaults to 60.
- **Given** a valid integer value from 0 through 100 is configured
- **When** the application starts and matching completes
- **Then** that value is used as the minimum eligible `matchPercentage`, inclusive at the boundary.
- **Given** the configured value is non-integer or outside 0 through 100
- **When** the application starts
- **Then** startup fails with an error identifying the invalid property.

### AC08 — Complete model response

- **Given** a chunk contains one or more candidates
- **When** the model response is validated
- **Then** it is one valid JSON object with exactly one result for every candidate in that chunk.
- **And** every result has all four criteria, their weights, raw scores, weighted scores, citations,
  an overall weighted total, a match percentage, and an explanation.
- **And** no extra candidate IDs or criteria are accepted.

### AC09 — Invalid scores, citations, or arithmetic

- **Given** a model response has an invalid raw score, citation, weight, percentage, or calculated
  weighted value
- **When** the response is validated
- **Then** the full match request fails with a controlled error and no partial results are returned.
- **And** raw model output is not exposed.

### AC10 — Match API response

- **Given** the match request succeeds
- **When** the API response is returned
- **Then** each result includes the existing candidate summary, contiguous final rank,
  `matchPercentage`, `weightedTotalScore`, all four `rubricBreakdown` entries, and explanation.
- **And** the response contains no candidate email, source resume, prompt, raw model output, or
  vector data.

### AC11 — Recruiter presentation

- **Given** one or more qualifying matches are displayed
- **When** the recruiter opens the results or a candidate's match details
- **Then** the weighted total is visible with the existing match percentage.
- **And** the detail view shows all four criteria with weight, raw score, weighted score, and
  citation, plus the overall explanation.
- **And** rendered candidate values are text and cannot inject HTML.

### AC12 — Empty and error behavior

- **Given** the candidate pool is empty or every candidate is filtered below the configured minimum
- **When** matching completes successfully
- **Then** the existing successful empty-results behavior is shown.
- **Given** weights or model output are invalid, or a ranking worker fails
- **When** matching completes
- **Then** a generic error is shown with no partial results, and the recruiter can retry through
  **Find Matches**.

## 8. Error Cases

- Custom weights are malformed, omit a criterion, contain negative/out-of-range values, or do not
  sum to 100%: fail matching as invalid input; do not silently substitute defaults or normalize.
- The model returns malformed JSON, missing/extra candidates, duplicate IDs, or incomplete rubric
  fields: fail the entire request and do not return partial results.
- A raw score is not an integer from 0 through 5, a percentage is not an integer from 0 through
  100, or a citation is missing/invalid: fail the entire request.
- A citation is `No evidence provided.` with a nonzero raw score, or a zero raw score has another
  citation: fail the entire request.
- A model-supplied weighted score or total does not match the calculated value within the defined
  serialization precision: fail the entire request.
- A ranking chunk or worker fails: cancel outstanding work where possible and return the existing
  controlled matching error without partial results.
- `candidate.matching.minimum-match-percentage` is not an integer from 0 through 100: fail
  application startup and identify the invalid property without exposing credentials or candidate
  data.
- The position or candidate pool is empty, or every candidate falls below the configured minimum
  match percentage:
  return a successful empty result, not an error.

## 9. Assumptions and Design Notes

- The four criterion names in this feature supersede the earlier free-form match-ranking criteria
  for the ranking behavior covered here. Feature 05 continues to own retrieval, endpoint lifecycle,
  chunking configuration, and surrounding match UI behavior.
- The defaults in BR02 are authoritative for this feature: 35/15/30/20 for required skills,
  years of experience, professional experience, and certifications respectively.
- Custom weights are part of the structured position input to matching. The design phase must
  define how that optional input is represented and sourced without adding unrequested job-offer
  form behavior.
- The model response is chunk-local and does not assign final global ranks. The application
  recalculates weighted values and assigns final ranks after aggregating all chunks.
- The response example is illustrative; actual citation text must be present in the candidate's
  supplied structured data, and all values must use the effective weights for that request.

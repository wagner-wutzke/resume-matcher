# Technical Design: Structured Weighted Rubric Matching

- **Status:** [ ] Draft | [x] Approved for Implementation
- **Author/Agent:** @architect
- **Reference Spec:** `01-requirements.md`

## 1. Design Summary

Extend Feature 05's existing match request, LLM chunk ranking, aggregation, response DTOs, and SPA
views. Keep semantic retrieval, candidate resolution, chunk sizing, parallel Virtual Thread
execution, and existing empty/error UI behavior. Replace chunk-local rank aggregation with application-calculated weighted totals and
global deterministic sorting.

The implementation has no rubric weights on `JobOffer` and no weight editor. Optional custom
weights are request-scoped input to the match endpoint and are not added to job-offer persistence or
its form. A missing request body or absent weights selects the default set.

## 2. Existing Components and Responsibilities

| Component                           | Current behavior                                                                               | Change in this feature                                                                                                      |
|-------------------------------------|------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------|
| `CandidateMatchController`          | Handles `POST /api/job-offers/{positionId}/matches` with no request body.                      | Accept optional rubric-weight request body; preserve path and response envelope.                                            |
| `CandidateMatchService`             | Loads `JobOffer`, retrieves candidate emails, resolves MongoDB candidates, ranks, aggregates.  | Resolve and validate effective weights before retrieval; pass them through ranking and aggregation.                         |
| `CandidateMatchPromptBuilder`       | Serializes position and structured candidate fields into the prompt.                           | Include effective weights in position ranking input; continue omitting email, source resume, and vector data.               |
| `CandidateMatchRanker`              | Splits candidates by configured chunk size and ranks chunks concurrently with Virtual Threads. | Keep execution model; deserialize the rubric response through `ChatClient` typed structured output.                          |
| `CandidateMatchAggregator`          | Merges chunk results and assigns final ranks and result limit.                                   | Globally sort by rubric total and specified tie-breaks, assign contiguous ranks, then limit.                                 |
| Match DTOs                          | Return rank, candidate summary, and explanation.                                                | Add weighted total and four-criterion breakdown.                                                                            |
| `static/app.js` and `index.html`    | Render ranked results and match details, with safe text rendering.                             | Show weighted total and rubric evidence in the existing result/details views.                                               |

`Candidate`, `JobOffer`, MongoDB repositories, Qdrant retrieval, candidate ingestion, and
persistence schemas remain unchanged.

## 2.1 Matching Configuration

Extend the existing `CandidateMatchingProperties` configuration, which currently reads
`candidate.matching.max-results`, `candidate.matching.pool-cap`, and
`candidate.matching.chunk-size`, with:

| `application.yaml` key                                     | Default | Validation                                                                          | Meaning                                                          |
|-------------------------------------------------------------|--------:|-------------------------------------------------------------------------------------|------------------------------------------------------------------|
| `candidate.matching.temperature`                           |     `0` | Number from `0` through `2`, inclusive. Invalid values fail application startup.   | Temperature applied to each OpenAI ranking chunk call.          |
| `candidate.matching.top-p`                                  |     `1` | Number from `0` through `1`, inclusive. Invalid values fail application startup.   | Nucleus sampling value applied to each ranking chunk call.      |
| `candidate.matching.seed`                                    | unset  | Optional integer; invalid values fail application startup.                         | Optional seed applied to each ranking chunk call.               |
| `candidate.matching.rubric-weights.required-skills`         |    `35` | Non-negative decimal; all configured rubric weights must sum to `100`.              | Default required-skills weight when request weights are omitted. |
| `candidate.matching.rubric-weights.years-of-experience`     |    `15` | Non-negative decimal; all configured rubric weights must sum to `100`.              | Default years-of-experience weight when request weights are omitted. |
| `candidate.matching.rubric-weights.professional-experience` |    `30` | Non-negative decimal; all configured rubric weights must sum to `100`.              | Default professional-experience weight when request weights are omitted. |
| `candidate.matching.rubric-weights.certifications`          |    `20` | Non-negative decimal; all configured rubric weights must sum to `100`.              | Default certifications weight when request weights are omitted.  |

Set the defaults in `src/main/resources/application.yaml`. The resolver reads and validates the
configured defaults when request weights are omitted. The aggregator sorts by weighted total and configured tie-breaks, then applies the result limit.

## 3. Request and Effective Weights

### 3.1 Request shape

Add a match request DTO whose optional `criterionWeights` object contains exactly the four
requirement criterion keys and percentage values:

```json
{
  "criterionWeights": {
    "requiredSkills": 40,
    "yearsOfExperience": 15,
    "professionalExperience": 30,
    "certifications": 15
  }
}
```

The controller accepts this body as optional. Existing callers that send no body remain compatible.
No job-offer form or persistence changes are made. An omitted object uses the selected default
weights. A supplied object must contain all four keys, with finite non-negative numeric percentages
whose sum is exactly 100. Reject unknown keys, missing keys, negative values, non-finite values,
and a non-100 total. Do not normalize or substitute defaults for malformed supplied weights.

Validate weights immediately after loading the position and before semantic retrieval. The
position-not-found behavior stays unchanged. Invalid weights return a controlled client error with
the existing `{code, message}` error shape, a stable invalid-request code, and a generic message;
the match exception advice remains scoped to `CandidateMatchController`. Ranking/provider and
storage failures continue to use the existing controlled matching-unavailable error.

### 3.2 Weight propagation

Create one immutable effective-weight value for the request. Pass the same validated values through
the service, prompt builder/ranker, aggregation, and response mapping. Do not
read weights from model output as authoritative. The prompt input includes the effective weights so
the model can label each criterion and calculate expected arithmetic consistently.

## 4. Ranking Input and Prompt

For every existing ranking chunk, provide the structured position fields and effective weights,
plus each candidate's stable ID, skills, supplied `yearsOfExperience`, certifications, and
structured work experiences. `yearsOfExperience` remains the ingestion-derived value; ranking does
not calculate it again. Position criteria descriptions are drawn from the existing position fields.
Other position fields are supplementary context only.

Update `prompts/rank-candidates.st` to request every candidate exactly once, with exactly these four
criteria and an evidence citation per criterion. Missing evidence must produce raw score `0` and the
exact citation `No evidence provided.` The model response contains candidate ID, a rubric breakdown, and concise explanation. It does not assign a rank because
final rank is global and application-owned.

Each criterion response contains `weight`, `rawScore`, `weightedScore`, and `citation`. The response
may include the `weightedTotalScore` as specified in FR07; the application always calculates the
authoritative score and verifies supplied arithmetic rather than trusting it. The JSON response
schema has no extra criteria or item fields. Criteria weights must equal the effective request
weights exactly.

Do not pass candidate email, original resume documents, Qdrant payloads, similarity values, or
embedding data to the prompt. Existing chunking and Virtual Thread execution remain intact.

## 5. Validation and Calculation

Use Spring AI `ChatClient` structured output to deserialize the required `items` object into typed
ranking data. No separate response validator is implemented. The typed response contract includes the
following item fields:

- candidate ID, weighted total score, rubric breakdown, and explanation;
- one typed criterion score for each of the four required criteria, with weight, integer raw score,
  weighted score, and citation.

The prompt specifies effective weights, score bounds, arithmetic, citation rules, and exact response
shape. These semantic constraints are model instructions; structured output provides typed
deserialization rather than a separate application validator. The application calculates returned
scores from typed raw scores and effective weights; model-supplied weighted values are not
authoritative. Do not expose raw model content in errors or logs.

Calculate each criterion as `(rawScore / 5) * weight`, rounded to one decimal using decimal
half-up rounding. Sum those rounded criterion values and round the total to one decimal. Store each
typed raw score, effective weight, calculated weighted score, and citation in the rubric breakdown
so downstream sorting and DTO mapping use consistent application-calculated values.

Any invalid chunk response or worker failure fails the complete request. Cancel outstanding chunk
work where possible and return no partial results, preserving Feature 05 failure handling.

## 6. Global Aggregation

Update the aggregation input to associate each candidate with its validated rubric result and
explanation. Once every chunk completes:

1. Sort entries by `weightedTotalScore` descending.
2. Break exact totals by `requiredSkills.rawScore` descending, then
   `yearsOfExperience.rawScore` descending, then candidate ID ascending lexical order.
3. Assign contiguous one-based ranks after sorting.
4. Apply the configured existing `max-results` limit after ranks are assigned in that order.

Do not use chunk-local ranks or retrieval ordering/scores to order or break ties.
If retrieval resolves no candidates, skip the LLM and return the successful empty response.

## 7. Match API Contract

Keep `POST /api/job-offers/{positionId}/matches`, the `{positionId, items}` response envelope,
candidate summary, rank, and explanation. Extend each item with `weightedTotalScore`, the derived
lowercase `matchBand`, and:

```json
{
  "weightedTotalScore": 84.0,
  "matchBand": "good match",
  "rubricBreakdown": {
    "requiredSkills": {
      "weight": 40,
      "rawScore": 5,
      "weightedScore": 40.0,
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
      "citation": "Backend Engineer; responsibilities: built APIs"
    },
    "certifications": {
      "weight": 15,
      "rawScore": 3,
      "weightedScore": 9.0,
      "citation": "Certifications: AWS Certified Developer"
    }
  }
}
```

The example uses BR02 defaults solely to demonstrate the configured default distribution.
Do not include email, source resumes, prompt text, raw LLM output, vector data, or retrieval scores
in match items.

## 8. SPA Presentation

Extend the existing match result renderer in `static/app.js` and the relevant match details markup
and styles:

- In the Matching Candidates list, show only the band label and color derived from
  `weightedTotalScore`: below 51 is no match (red), 51 to below 71 is low match (orange), 71 to
  below 86 is good match (yellow), and 86 or above is strong match (green). The API supplies the
  same derived `matchBand` so the browser does not reimplement score thresholds. Do not show a
  numeric score or percent in the list.
- In the candidate match-details view, render the numeric weighted total and all four criteria with
  weight, raw score, weighted score, and citation, followed by the overall explanation.
- Preserve result ordering, candidate navigation, empty-result modal,
  and error/retry behavior.
- Create all candidate-derived display values as text nodes or `textContent`; do not interpolate
  candidate fields, citations, or explanations as HTML.

Do not add a weight editor or change job-offer creation/editing UI. Custom weights are supplied by
API clients through the optional match request body. The existing browser action can omit the body
and use defaults until a separate UI requirement exists.

## 9. Error Handling, Privacy, and Compatibility

- Keep position lookup, semantic retrieval, MongoDB resolution, chunk worker failure, and generic
  matching error behavior from Feature 05.
- Add a controlled invalid-weight response without leaking submitted values in its message.
- Do not return partial candidate results when any chunk fails validation or execution.
- Do not persist weights, scores, citations, prompts, or LLM responses.
- Log only sanitized matching stage/outcome/failure category, following the existing Feature 05
  privacy boundary. Do not log candidate IDs or data, position text, request weights, prompts, or
  model output.
- Preserve empty success when the candidate pool is empty.

## 10. Verification Mapping

| Acceptance criteria | Design verification                                                                                                                                                                                                                                                                       |
|---------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| AC01–AC02           | Weight resolver tests cover no-body defaults, a valid supplied set, missing/extra keys, invalid values, and non-100 sums. Controller/service tests verify invalid weights fail before retrieval with a controlled response. |
| AC03–AC04           | Prompt and ranker tests cover independent rubric fields, typed structured output, evidence citations, and the exact unknown sentinel.                                                                                                                                                       |
| AC05                | Calculation tests verify one-decimal half-up criterion rounding, total calculation, bounds, and rejection of inconsistent model arithmetic.                                                                                                                                               |
| AC06                | Aggregator tests cover global sorting across chunks, each tie-break, candidate ID fallback, contiguous ranks, and independence from retrieval/chunk order.                                                                                                                     |
| AC07, AC13          | Configuration tests cover default, valid overrides, and invalid startup values. Aggregator tests cover weighted-total ordering, tie breaks, result limits, and empty successful output.                                                     |
| AC08–AC09           | Validator tests cover complete exact schema and candidate coverage, malformed/incomplete/extra fields, bad scores/weights/citations, and inconsistent arithmetic; service tests verify no partial results.                                                                    |
| AC10                | Controller/DTO serialization tests verify envelope and item fields, and absence of prohibited data.                                                                                                                                                                                       |
| AC11                | Frontend tests verify band-only list badges, score-band colors, omission of numeric scores in the list, and safe rendering; match-details tests verify the numeric weighted total and four-criterion details.                                                               |
| AC12                | Controller/UI tests verify invalid weights and model/worker failures use generic error presentation without partial results, while the existing Find Matches retry remains available.                                                                                                     |

## 11. Design Boundaries

- Do not alter semantic candidate retrieval, candidate pool resolution, pool/chunk/result limits,
  candidate deduplication, or ingestion-derived experience.
- Do not persist rubric configuration or results, add a rubric editor, or add new candidate
  eligibility rules.
- Do not add a separate match percentage field or cutoff; weighted total is the sole match score.
- Do not change candidate or job-offer storage models for this feature.

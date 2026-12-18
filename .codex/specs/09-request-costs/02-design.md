# Technical Design: Request Costs

- **Status:** [ ] Draft | [x] Approved for Implementation
- **Reference Spec:** `01-requirements.md`

## 1. Architecture

Extend the existing request-scoped matching flow and the Open Positions SPA. Each successful
`POST /api/job-offers/{positionId}/matches` response will carry both the ranked match items and a
request-information summary produced by instrumentation scoped to that invocation. No usage history
is persisted.

Instrument the actual RAG and LLM operations used by matching. Capture duration around each
operation
and capture token counts only from provider/operation usage metadata. Do not estimate token counts
from text. Aggregate each operation once at the matching request boundary; parallel chunk calls
remain separately timed and their durations are summed, as specified in BR05.

| Component                                             | Responsibility                                                                                                                        |
|-------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------|
| `CandidateMatchService`                               | Establish request scope; coordinate matching and usage aggregation; return the summary with results only after successful completion. |
| Matching RAG adapter / retriever                      | Record measured duration and available token usage for each RAG operation belonging to the request.                                   |
| `CandidateMatchRanker`                                | Record measured duration and provider token usage for each LLM chunk call, including calls executed in parallel.                      |
| Request cost aggregation                              | Aggregate per-operation measurements, calculate totals and configured LLM costs, and preserve unavailable values.                     |
| `CandidateMatchResponse` and request-information DTOs | Expose only matching results and aggregate usage, duration, and cost fields.                                                          |
| Matching SPA section                                  | Render request information and matching results as independently collapsible sections.                                                |

Use request-scoped measurement context passed explicitly through matching components, or an
equivalent
mechanism that remains isolated for concurrent requests and virtual-thread workers. Do not use
shared
mutable singleton fields or thread-local state that is not propagated to worker threads. Workers
must
return their measurements with their ranking result so the request coordinator can aggregate them
once after joining all workers. Retrieval measurements are attached to that same request scope.

## 2. Configuration

Add the following price settings to `src/main/resources/application.yaml` under the existing
`candidate.matching` namespace:

| Property                                            | Default | Meaning                                                 |
|-----------------------------------------------------|--------:|---------------------------------------------------------|
| `candidate.matching.pricing.input-per-million-usd`  |  `0.10` | USD per one million LLM input tokens for `gpt-6-luna`.  |
| `candidate.matching.pricing.output-per-million-usd` |  `0.50` | USD per one million LLM output tokens for `gpt-6-luna`. |

Bind prices as decimal values and validate at startup. Values must be present after defaults are
applied, parse as finite decimal numbers, and be greater than or equal to zero. Invalid values fail
startup with the property name and a safe configuration error. Prices are static configuration for
the configured matching model; provider pricing is not fetched dynamically. The model is the
existing
configured chat model, and the stated defaults apply to `gpt-6-luna`.

## 3. Measurement and Aggregation Model

### 3.1 Per-operation measurement

Represent a measured operation using:

- category: `RAG` or `LLM`;
- input and output token counts when supplied by usage metadata;
- measured elapsed duration;
- availability state for token and duration measurements.

A category's token availability is complete only when the required input and output values are
available for the operations being aggregated. Do not add known values while silently treating
missing operation values as zero. Expose the affected RAG or LLM measurement as unavailable when
any required component is missing. Use only the provider's input and output values; ignore any
provider total-token value. If input or output is missing, treat the operation's token usage as
unavailable.

For Qdrant retrieval, call the configured `EmbeddingModel` with
`embedForResponse(List.of(semanticQuery))` so the provider's embedding usage metadata is retained.
Pass the returned embedding vector to `VectorStore.similaritySearch(float[], SearchRequest)` to
avoid embedding the query a second time. Map the provider's prompt token count to RAG input tokens
and zero completion tokens to RAG output tokens. Do not calculate a token total. Accept the
counts only when both input and output values are present and non-negative. Do not synthesize RAG
token counts from query text, embedding dimensions, or vector-store requests. If the provider
returns no usage metadata, mark RAG token counts unavailable while still showing LLM usage if
available. Keep RAG and LLM measurements separate; do not calculate cross-category token totals.

Duration availability is tracked independently from token availability. Sum durations for all
operations in each category, including concurrent LLM chunk calls. If any in-scope operation has no
measurable duration, that category's aggregate duration is unavailable rather than a partial sum.

### 3.2 Request summary DTO

Extend `CandidateMatchResponse` with a `requestInformation` object. Keep the existing `positionId`
and `items` fields and their semantics. The logical JSON contract is:

```json
{
  "positionId": "position-id",
  "items": [],
  "requestInformation": {
    "rag": {
      "inputTokens": null,
      "outputTokens": null,
      "durationMillis": 125
    },
    "llm": {
      "inputTokens": 2300,
      "outputTokens": 480,
      "durationMillis": 2100,
      "inputCostUsd": 0.00023,
      "outputCostUsd": 0.00024,
      "totalCostUsd": 0.00047
    }
  }
}
```

`null` denotes unavailable, not zero. Use integer input/output token counts and elapsed milliseconds.
Do not calculate or return token totals. Use decimal USD values for costs; serialize without
converting through binary floating point. RAG and LLM counts and durations remain separate. The
response contract does not include prompts, operation payloads, model responses,
candidate attributes, position text, vector values, or per-candidate measurements.

For a successful empty candidate pool, return the normal empty `items` array and a summary
containing
measurements collected through that successful search (for example, RAG duration and available RAG
usage). LLM measurements are zero only when the matching flow completed without making any LLM
calls; if LLM calls were attempted but their usage metadata is missing, the LLM usage and associated
cost are unavailable. Duration is zero when a category performed no calls and the request completed
successfully.

If the matching request fails, return the existing controlled error response and discard partial
measurements. Do not return a success-shaped summary or partial results.

## 4. Price Calculation

Calculate with decimal arithmetic:

```text
inputCostUsd  = inputTokens  * inputPricePerMillionUsd  / 1,000,000
outputCostUsd = outputTokens * outputPricePerMillionUsd / 1,000,000
totalCostUsd  = inputCostUsd + outputCostUsd
```

Do not round intermediate calculations. Serialize decimal values with sufficient scale to preserve
the exact computed value. When either required LLM token count is unavailable, mark the dependent
cost fields unavailable. The total cost is unavailable if either input or output cost is
unavailable.
A configured price of zero is valid and produces a zero cost when usage is available.

## 5. API and Error Contract

Keep the existing endpoint, request body, matching result shape, and error codes from Feature 05.
Add `requestInformation` to the successful response only. Empty successful responses include the
summary as well. Existing error responses remain unchanged; no partial usage is returned on failure.

The existing `CandidateMatchController` remains the API boundary. Match error handling remains
scoped to the matching controller. No new endpoint or persistence collection is introduced.

## 6. SPA Flow and Layout

Update the Matching Candidates area in `static/index.html`, `static/app.js`, and the existing
stylesheet:

1. Keep the matching-results section hidden before a successful search and while a search is
   running, following the existing Feature 05 UI lifecycle.
2. After success, show the existing matching area with two independently collapsible sections.
   Place **Request Information** first and **Matching Candidates** second.
3. Each section header keeps its title left aligned and its button at the far right on the same
   line.
   Use an up/down arrow indicator. Implement each control as a semantic button with `aria-expanded`
   and `aria-controls`; hide/collapse only the controlled content.
4. Initialize Request Information collapsed and Matching Candidates expanded for each newly
   rendered successful search. The controls operate independently.
5. Render separate RAG and LLM input/output token counts, without token-total columns. Render RAG
   and LLM elapsed durations with millisecond or human-readable time units. Render LLM input, output,
  and total costs in a separate LLM cost table, with an explicit `US$`/USD label. Style both
  tables with the same monospaced font at exactly 14px. Render null measurements as “Unavailable”.
  Do not render a RAG cost row.
6. Preserve the current matching candidate cards, band labels, candidate detail navigation, and
   empty-results modal behavior. The **Matching Candidates** title is the section header and must
   not
   be duplicated as another label.
   Style the Request Information and Matching Candidates titles at 18px. In the selected position
   heading, preserve the existing Job Title typography and place the company name below it at 16px
   with normal weight.
7. On a new search, clear the previous request-information summary together with prior results.
   Render a new summary only after the current search succeeds. Do not show partial measurements on
   matching failure.
8. Render all server values as text. Do not interpolate them as HTML.

The matching panel remains hidden before a successful response, consistent with Feature 05. For an
empty successful result, show Feature 05's “No matching candidates found.” modal, keep the titled
results region hidden, and keep Request Information visible in the matching area in its collapsed
default state. After dismissing the modal, the recruiter can expand Request Information to inspect
the completed search measurements. No candidate result list is rendered.

## 7. Privacy and Logging

Usage summaries may contain only token counts, durations, costs, and category labels. Do not log or
return candidate values, position contents, prompts, model inputs/outputs, retrieval text, vector
payloads, or per-operation content. Existing matching log behavior remains governed by Feature 05;
this feature adds no payload logging. Configuration errors may identify a property name but must not
expose secrets.

## 8. Verification Mapping

| Requirement / acceptance criteria | Design verification                                                                                                                                                                          |
|-----------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| FR01–FR02, AC01–AC02              | Measurement and service tests verify input/output usage capture, exactly-once aggregation, missing usage representation, and durations across sequential and parallel calls; the response has no token-total field. |
| FR03, AC03                        | Cost tests verify decimal input/output/total formulas, unavailable dependent values, and zero-price behavior.                                                                                |
| FR04, AC04–AC05                   | Configuration tests verify defaults, overrides, malformed and negative values, and startup validation.                                                                                       |
| FR05–FR07, AC06–AC08              | UI tests verify displayed fields/units, no RAG cost, default collapse states, independent controls, and accessible expanded state.                                                           |
| FR08, AC09–AC10                   | Service/UI tests verify request reset, current-search association, no partial summary on failure, and empty-success modal plus expandable request information.                              |
| NFR03, AC10                       | API/UI tests and log inspection verify summaries omit protected content and rendering uses text nodes.                                                                                       |

## 9. Design Boundaries

- Do not change candidate retrieval, ranking, result ordering, matching criteria, or candidate
  detail
  response contracts.
- Do not persist request measurements or add historical analytics.
- Do not infer token counts or duration from content.
- Do not calculate or expose token totals.
- Do not calculate or display monetary RAG cost.
- Keep changes within the matching request/response flow, configuration, and matching UI.

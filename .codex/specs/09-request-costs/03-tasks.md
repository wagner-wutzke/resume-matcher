# Implementation Tasks: 09 — Request Costs

- **Status:** [ ] Draft | [ ] Approved for Implementation | [ ] In Progress | [ ] Completed
- **Reference:** `01-requirements.md`, `02-design.md`

Tasks are sequential. Complete and verify each task before starting the next.

## T01 — Request-scoped measurement, pricing, and API summary

- [x] Add and validate decimal input/output price configuration with the specified defaults.
- [x] Capture operation durations and available provider token usage for RAG and every LLM
  invocation in one match request, including parallel ranking calls.
- [x] Aggregate input/output usage for each category, preserve unavailable values, and calculate
  LLM costs without creating token-total fields.
- [x] Include the request-information summary in successful match responses, including successful
  empty matches; preserve existing error behavior without partial summaries.
- [x] Add focused automated tests for configuration, measurement aggregation, missing usage,
  decimal cost arithmetic, service response inclusion, and failure behavior.
- [x] Verify each changed production class reaches 90% JaCoCo line coverage; record any gap.

## T02 — Request Information and collapsible matching UI

- [x] Render the request summary in a Request Information section before the Matching Candidates
  results section.
- [x] Implement independent accessible disclosure controls, with Request Information collapsed and
  Matching Candidates expanded after each successful search.
- [x] Clear stale summary data on a new search, render unavailable values clearly, preserve existing
  result, empty, loading, and error behavior, and render server values as text.
- [x] Add or update automated UI tests for fields, defaults, independent toggles, reset behavior,
  empty results, and unavailable values.

## T03 — Preserve RAG embedding usage metadata

- [x] Request the RAG query embedding as an `EmbeddingResponse` and retain its provider usage.
- [x] Search Qdrant with the returned vector so the query is embedded exactly once.
- [x] Aggregate embedding input/output tokens and retrieval duration into the RAG summary,
  leaving usage unavailable when provider metadata is absent.
- [x] Add focused tests for available and missing embedding usage and verify no duplicate embedding.
- [x] Confirm no cross-category totals are introduced and changed production classes meet coverage.

## T04 — Remove token totals and implement empty-result presentation

- [x] Remove token-total fields from the API, measurement model, and Request Information table.
- [x] For empty successful searches, show the existing no-match modal while keeping Request
  Information available and the Matching Candidates list hidden.
- [x] Test the empty-success state, summary visibility, default collapse state, and disclosure after
  the modal is dismissed.
- [x] Confirm the price default is documented as `gpt-6-luna` and there are no token-total fields.

## T05 — Feature review and completion

- [ ] Verify implementation against all requirements and acceptance criteria (independent review).
- [ ] Verify test coverage for each acceptance criterion and report any coverage gap.
- [ ] Record spec compliance, coverage, gaps, and improvement suggestions in `04-review.md`.
- [ ] Mark task and feature status complete only when review criteria are satisfied.

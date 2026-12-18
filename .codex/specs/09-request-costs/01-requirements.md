# Feature Specification: 09 — Request Costs

- **Status:** [ ] Draft | [ ] Approved for Design | [ ] In Implementation | [ ] Completed
- **Author/Agent:** @architect
- **Date:** 2026-12-18

## 1. Objective

After a candidate matching search completes, show the token usage and elapsed time attributable to
RAG and LLM work separately, with input and output token counts. Show the estimated US dollar cost
of LLM token usage using configurable per-million-token prices. Present this information alongside
the matching results in the Matching Candidates area.

## 2. Context

Feature 05 performs matching using retrieval-augmented generation (RAG) and LLM calls. A single
search may make multiple calls, so usage and duration must be aggregated across all work belonging
to that search. RAG and LLM usage must remain distinguishable. Cost is calculated for LLM token
usage only; RAG cost is not part of this feature.

The current Matching Candidates area also presents matching results. This feature adds a
Request Information section and defines the collapsible presentation of both sections while
preserving existing matching behavior and result content.

## 3. Scope

### In Scope

- Collect and aggregate input and output token usage for RAG and LLM work performed by one
  matching search.
- Aggregate elapsed response time separately for RAG and LLM work performed by that search.
- Calculate estimated LLM input, output, and total cost from configurable prices per one million
  tokens.
- Show Request Information and matching results in separately collapsible sections.
- Display Request Information collapsed by default and Matching Candidates expanded by default.

### Out of Scope

- Charging for RAG operations or reporting monetary RAG cost.
- Persisting or reporting historical usage across separate searches.
- Changing candidate retrieval, ranking, filtering, result limits, or match explanations.
- Changing model pricing automatically from a remote provider or pricing service.

## 4. Business Rules

- **BR01 — Search scope:** Usage and elapsed time are aggregated per matching search. A new search
  starts a new measurement scope; usage from prior searches is excluded.
- **BR02 — Separate categories:** RAG and LLM input tokens, output tokens, and elapsed time are
  reported separately. Do not calculate or report token totals.
- **BR03 — Token source:** Token counts come from usage metadata supplied by the relevant operation
  or provider. They must not be inferred from prompts, responses, or text length. If a usage value is
  unavailable, represent it as unavailable; do not fabricate a value.
- **BR05 — Elapsed time:** Response time is the aggregate elapsed wall-clock duration of all RAG
  operations and all LLM calls in the search, reported separately. It is not inferred from token
  counts. Parallel operations may overlap; aggregate time is the sum of operation durations, not
  the end-to-end search duration.
- **BR06 — LLM cost:** Calculate input cost as `LLM input tokens × input price per million / 1,000,000`
  and output cost as `LLM output tokens × output price per million / 1,000,000`. Total LLM cost is
  their sum. No RAG cost is calculated or shown.
- **BR07 — Pricing configuration:** Configure input and output prices per one million tokens in
  `application.yaml`. Defaults for model `gpt-6-luna` are USD 0.10 per million input tokens and USD
  0.50 per million output tokens. Values are decimal USD amounts; locale-specific punctuation in
  this document is not part of the configured numeric format.
- **BR08 — Search lifecycle:** Request Information is associated with the current completed search.
  Starting another search clears or replaces the prior request information so stale measurements
  are not shown as belonging to the new search.
- **BR09 — Result presentation:** Matching results retain their existing content and behavior except
  for the explicit panel title and collapse behavior in this specification.
- **BR10 — Matching area headings:** Request Information and Matching Candidates titles use 18px
  type. The selected job title retains its current typography, with the company name directly below
  it in 16px normal-weight type.

## 5. Functional Requirements

### FR01 — Collect search usage

For each matching search, collect input and output token usage and elapsed duration for the
RAG and LLM operations performed as part of that search. Include all calls and operations in the
search, including multiple retrievals or model calls. Use operation/provider usage metadata for
counts and measured operation durations for elapsed time.

### FR02 — Aggregate and expose request information

Return or otherwise make available a request-information summary associated with the matching
search. It must provide separate RAG and LLM input and output token counts, plus RAG and LLM
aggregate elapsed times. It must identify unavailable measurements according to BR03. It must not
provide token totals.

### FR03 — Calculate LLM cost

Calculate LLM input, output, and total costs using the configured per-million-token prices and the
usage values defined in BR06. Do not calculate or display a monetary RAG cost. If required LLM usage
or pricing is unavailable, identify the affected cost as unavailable rather than reporting a
misleading zero.

### FR04 — Configure prices

Provide externally configurable input and output prices per million tokens for `gpt-6-luna` in
`application.yaml`, with the defaults in BR07. The design document defines property names and
validation behavior. Invalid configured prices must be reported clearly during application startup.

### FR05 — Display request information

Display a **Request Information** section in the Matching Candidates area. Show separate RAG and LLM
input and output token counts, RAG and LLM aggregate response times, and LLM input,
output, and total estimated cost in a separate LLM cost table. Both tables use the same monospaced
font at 14px. Label units and currency clearly. Do not display RAG monetary cost.

### FR06 — Display matching results section

Display matching results in a section titled **Matching Candidates**. Preserve the existing result
list content and behavior. The section title is displayed as the section header, not as an additional
label elsewhere in the panel.

### FR07 — Collapse and expand sections

Both **Request Information** and **Matching Candidates** sections have a header with the title aligned
left and an up/down arrow control aligned at the far right on the same line. The Request Information
section is collapsed by default. The Matching Candidates section is expanded by default. Activating
either control toggles only its section's content and exposes the expanded/collapsed state
accessibly. Both section titles use 18px type. In the selected Job Offer Details header, keep the Job
Title typography unchanged and display the company name directly beneath it in 16px normal-weight
type.

### FR08 — Search state and failure behavior

While a matching search is running, do not present prior request measurements as belonging to the
in-progress search. On successful completion, show the new search's information and results. On
failure, do not show partial usage or costs as a completed successful search; retain the existing
matching failure behavior.

## 6. Non-Functional Requirements

- **NFR01 — Accurate accounting:** Aggregation includes every in-scope operation exactly once and
  does not infer unavailable usage.
- **NFR02 — Precision:** Perform monetary calculations using decimal arithmetic. Display enough
  decimal precision to represent the calculated estimate without rounding the underlying value
  before aggregation.
- **NFR03 — Privacy:** Request information contains usage, duration, and cost measurements only; it
  does not expose prompts, model responses, candidate data, resume text, or vector payloads.
- **NFR04 — Accessibility:** Section controls are keyboard-operable and expose their expanded state
  to assistive technology. Section content is associated with its controlling header.
- **NFR05 — Testability:** Per-search aggregation, missing usage handling, cost calculations,
  configuration validation, lifecycle reset, and collapse defaults/toggling are independently
  testable.
- **NFR06 — Request information typography:** The token/duration table and separate LLM cost table
  use the same monospaced font at 14px.

## 7. Acceptance Criteria

### AC01 — Per-search usage and duration

- **Given** a matching search performs one or more RAG operations and LLM calls
- **When** the search completes successfully
- **Then** the request information includes aggregated RAG and LLM input and output token
  counts and their aggregate elapsed times.
- **And** no token-total field is calculated or returned.
- **And** multiple operations are included exactly once.

### AC02 — Token usage and unavailable values

- **Given** usage metadata is available for an operation
- **When** its request information is calculated
- **Then** input and output counts are sourced from that metadata.
- **Given** usage metadata is unavailable
- **When** the request information is displayed
- **Then** the unavailable measurement is identified and is not inferred or shown as a fabricated
  zero.

### AC03 — LLM cost

- **Given** LLM input and output token counts and valid configured prices
- **When** the request information is calculated
- **Then** input cost, output cost, and total LLM cost follow BR06.
- **And** costs are expressed in USD and no RAG monetary cost is shown.
- **Given** required usage or pricing is unavailable
- **Then** the affected cost is identified as unavailable.

### AC04 — Default and configured prices

- **Given** no price overrides are configured
- **When** the application starts
- **Then** the defaults are USD 0.10 per million input tokens and USD 0.50 per million output
  tokens for `gpt-6-luna`.
- **Given** valid price overrides are configured in `application.yaml`
- **When** the application starts and processes a search
- **Then** the cost uses those configured prices.

### AC05 — Invalid pricing configuration

- **Given** an input or output price is negative, malformed, or otherwise invalid
- **When** the application starts
- **Then** startup fails with a clear configuration error.

### AC06 — Request Information presentation

- **Given** a matching search succeeds
- **When** its results are displayed
- **Then** a Request Information section shows separate RAG and LLM input/output token amounts and response
  times in one table, plus input, output, and total LLM costs in a separate table.
- **And** both tables use the same monospaced font at 14px and label currency and units clearly.
- **And** Request Information is collapsed by default.
- **And** its title is on the left of the header and its up/down arrow control is at the far right.
- **And** the Request Information and Matching Candidates section titles use 18px type.

### AC07 — Matching Candidates presentation

- **Given** a matching search succeeds
- **When** matching results are displayed
- **Then** they appear under a **Matching Candidates** section title.
- **And** the section is expanded by default and has a right-aligned up/down arrow in the same header
  row as its title.
- **And** activating the control collapses or expands the results content accessibly.

### AC08 — Independent section controls

- **Given** either section is expanded or collapsed
- **When** its arrow control is activated
- **Then** that section toggles and its accessible expanded state is updated.
- **And** the other section's state is unchanged.

### AC09 — Subsequent search and failure

- **Given** request information is displayed for a completed search
- **When** another search begins
- **Then** the previous measurements are cleared or replaced and are not presented as belonging to
  the new search.
- **And** a failed search does not show partial measurements or costs as completed results.

### AC10 — Empty successful search

- **Given** a matching search completes successfully with no matching candidates
- **When** the result is presented
- **Then** show the existing “No matching candidates found.” modal and keep the Matching Candidates
  results list hidden.
- **And** keep Request Information available in the matching area, collapsed by default, so the user
  can expand it and inspect the completed search measurements.

### AC11 — Privacy

- **Given** request information is displayed
- **Then** it contains no prompts, model responses, candidate data, resume text, or vector payloads.

### AC12 — Selected position heading

- **Given** a job offer is selected
- **When** its details are displayed
- **Then** the Job Title retains its existing typography and the company name appears directly below
  it in 16px normal-weight type.

## 8. Error Cases

- Token usage metadata is missing for an operation: mark affected usage unavailable; do not infer
  usage from text.
- A required token count is unavailable: mark the affected input or output count and dependent LLM cost unavailable as
  applicable.
- Elapsed time cannot be measured for an operation: mark the affected category's duration
  unavailable; do not substitute zero.
- Pricing is malformed, negative, or otherwise invalid: fail startup with a clear configuration
  error.
- An operation or matching request fails: follow existing matching failure behavior and do not
  report partial request information as a successful search summary.

## 9. Out of Scope

- Charging or estimating monetary cost for RAG operations.
- Storing usage history or building cross-search analytics.
- Changing matching algorithm, result ranking, candidate limits, or result details.
- Automatically fetching or updating model prices from a provider.

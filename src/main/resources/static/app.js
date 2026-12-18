const positionList = document.querySelector("#position-list");
const positionTitle = document.querySelector("#position-title");
const positionCompany = document.querySelector("#position-company");
const positionDetailsContent = document.querySelector("#position-details-content");
const positionDetailsControls = document.querySelector("#position-details-controls");
const togglePositionDetailsButton = document.querySelector("#toggle-position-details");
const candidateMatches = document.querySelector("#candidate-matches");
const matchLoadingOverlay = document.querySelector("#match-loading-overlay");
const matchLoadingPanel = document.querySelector(".match-loading-panel");
const matchLoadingGear = document.querySelector(".match-loading-gear");
const closeMatchLoadingButton = document.querySelector("#close-match-loading");
const findMatchesButton = document.querySelector("#find-matches");
const matchStatus = document.querySelector("#match-status");
const matchEmpty = document.querySelector("#match-empty");
const matchEmptyModal = document.querySelector("#match-empty-modal");
const closeMatchEmptyModalButton = document.querySelector("#close-match-empty-modal");
const retryMatchesButton = document.querySelector("#retry-matches");
const matchResultsRegion = document.querySelector("#match-results-region");
const requestInformationRegion = document.querySelector("#request-information-region");
const requestInformationContent = document.querySelector("#request-information-content");
const toggleRequestInformationButton = document.querySelector("#toggle-request-information");
const matchResultsContent = document.querySelector("#match-results-content");
const toggleMatchResultsButton = document.querySelector("#toggle-match-results");
const matchResultsList = document.querySelector("#match-results");
const matchDetailsPanel = document.querySelector("#match-details");
const backToMatchResultsButton = document.querySelector("#back-to-match-results");
const matchDetailsContent = document.querySelector("#match-details-content");
const matchDetailsStatus = document.querySelector("#match-details-status");
const matchDetailsError = document.querySelector("#match-details-error");
const retryMatchDetailsButton = document.querySelector("#retry-match-details");
const editButton = document.querySelector("#edit-job-offer");
const deleteButton = document.querySelector("#delete-job-offer");
const deleteError = document.querySelector("#job-offer-delete-error");
const newButton = document.querySelector("#new-job-offer");
const modalElement = document.querySelector("#job-offer-modal");
const offerForm = document.querySelector("#job-offer-form");
const modalTitle = document.querySelector("#job-offer-modal-title");
const formError = document.querySelector("#job-offer-save-error");
const discardPrompt = document.querySelector("#discard-confirmation");
const offerFields = [
  document.querySelector("#job-company"),
  document.querySelector("#job-name"),
  document.querySelector("#job-description"),
  document.querySelector("#required-qualifications"),
  document.querySelector("#years-of-experience"),
  document.querySelector("#job-location"),
  document.querySelector("#job-allocation"),
];
const fieldErrors = [
  document.querySelector("#job-company-error"),
  document.querySelector("#job-name-error"),
  document.querySelector("#job-description-error"),
  document.querySelector("#required-qualifications-error"),
  document.querySelector("#years-of-experience-error"),
  document.querySelector("#job-location-error"),
  document.querySelector("#job-allocation-error"),
];
const cancelButton = document.querySelector("#cancel-job-offer");
const closeButton = document.querySelector("#close-job-offer-modal");
const continueEditingButton = document.querySelector("#continue-editing");
const discardChangesButton = document.querySelector("#discard-changes");
const candidateList = document.querySelector("#candidate-list");
const candidateListStatus = document.querySelector("#candidate-list-status");
const candidateListError = document.querySelector("#candidate-list-error");
const retryCandidateList = document.querySelector("#retry-candidate-list");
const candidatePagination = document.querySelector("#candidate-pagination");
const candidatePreviousPage = document.querySelector("#candidate-previous-page");
const candidateNextPage = document.querySelector("#candidate-next-page");
const candidatePageIndicator = document.querySelector("#candidate-page-indicator");
const candidateDetailsContent = document.querySelector("#candidate-details-content");
const candidateDetailsPanel = document.querySelector("#candidate-details");
const candidateDetailsStatus = document.querySelector("#candidate-details-status");
const candidateDetailsError = document.querySelector("#candidate-details-error");
const retryCandidateDetails = document.querySelector("#retry-candidate-details");
const candidatesTab = document.querySelector("#candidates-tab");
let selectedPosition = null;
let positions = [];
let formMode = "create";
let originalFormValues = [];
let candidatePage = 0;
let candidateTotalPages = 0;
let selectedCandidateId = null;
let matchRequestGeneration = 0;
let matchRequestInFlight = false;
let currentMatchResults = [];
let matchPositionId = null;
let matchDetailsRequestGeneration = 0;
let selectedMatch = null;
const CANDIDATE_PAGE_SIZE = 15;
const EMPTY_VALUE = "—";

const detailFields = [
  ["Company", "company"],
  ["Job description", "jobDescription", true],
  ["Required qualifications", "requiredQualifications", true],
  ["Years of experience", "yearsOfExperience"],
  ["Location", "location"],
  ["Allocation", "allocation"],
];

function setText(element, value) {
  element.textContent = value == null ? "" : String(value);
}

function appendFormattedInline(container, text) {
  const markerPattern = /(\*\*[^*\n]+\*\*|\*[^*\n]+\*)/g;
  let start = 0;
  for (const match of text.matchAll(markerPattern)) {
    const offset = match.index;
    if (offset > start) {
      const plainText = document.createElement("span");
      setText(plainText, text.slice(start, offset));
      container.append(plainText);
    }
    const isBold = match[0].startsWith("**");
    const formattedText = document.createElement(isBold ? "strong" : "em");
    setText(formattedText, match[0].slice(isBold ? 2 : 1, isBold ? -2 : -1));
    container.append(formattedText);
    start = offset + match[0].length;
  }
  if (start < text.length) {
    const plainText = document.createElement("span");
    setText(plainText, text.slice(start));
    container.append(plainText);
  }
}

function renderFormattedPositionText(element, value) {
  const lines = value == null ? [] : String(value).split(/\r?\n/);
  let index = 0;
  while (index < lines.length) {
    if (/^\s*-\s+/.test(lines[index])) {
      const list = document.createElement("ul");
      while (index < lines.length && /^\s*-\s+/.test(lines[index])) {
        const item = document.createElement("li");
        appendFormattedInline(item, lines[index].replace(/^\s*-\s+/, ""));
        list.append(item);
        index += 1;
      }
      element.append(list);
      continue;
    }
    if (lines[index] === "") {
      element.append(document.createElement("br"));
      index += 1;
      continue;
    }
    const paragraph = document.createElement("p");
    appendFormattedInline(paragraph, lines[index]);
    element.append(paragraph);
    index += 1;
  }
}

function candidateValue(value) {
  const text = value == null ? "" : String(value).trim();
  return text || EMPTY_VALUE;
}

function clearCandidateDetails() {
  selectedCandidateId = null;
  candidateDetailsPanel.setAttribute("aria-busy", "false");
  candidateDetailsContent.replaceChildren();
  candidateDetailsStatus.textContent = "";
  candidateDetailsError.textContent = "";
  candidateDetailsError.hidden = true;
  retryCandidateDetails.hidden = true;
}

function renderCandidateSummaries(items) {
  candidateList.replaceChildren();
  items.slice(0, CANDIDATE_PAGE_SIZE).forEach((candidate) => {
    const item = document.createElement("div");
    item.setAttribute("role", "listitem");
    const entry = document.createElement("button");
    entry.type = "button";
    entry.className = "position-entry candidate-entry";
    entry.setAttribute("aria-pressed", "false");
    entry.dataset.candidateId = String(candidate.id ?? "");
    setText(
      entry,
      `${candidateValue(candidate.fullname)} - ${candidateValue(candidate.position)}`,
    );
    entry.addEventListener("click", () => selectCandidate(candidate, entry));
    item.append(entry);
    candidateList.append(item);
  });
}

function renderCandidatePagination() {
  const hasPages = candidateTotalPages > 0;
  candidatePagination.hidden = !hasPages;
  candidatePageIndicator.textContent = hasPages
    ? `Page ${candidatePage + 1} of ${candidateTotalPages}`
    : "";
  candidatePreviousPage.disabled = candidatePage <= 0;
  candidateNextPage.disabled = candidatePage >= candidateTotalPages - 1;
}

async function loadCandidatePage(page = candidatePage) {
  candidateList.setAttribute("aria-busy", "true");
  candidateListStatus.textContent = "Loading candidates…";
  candidateListError.hidden = true;
  retryCandidateList.hidden = true;
  candidateList.replaceChildren();
  clearCandidateDetails();

  try {
    const response = await fetch(`/api/candidates?page=${page}`);
    let result = null;
    try {
      result = await response.json();
    } catch {
      result = null;
    }
    if (!response.ok) {
      if (result?.code === "CANDIDATE_PAGE_OUT_OF_RANGE" && page !== 0) {
        candidatePage = 0;
        return await loadCandidatePage(0);
      }
      throw new Error("Candidate list unavailable");
    }
    if (!result || !Array.isArray(result.items)) throw new Error("Candidate list unavailable");

    candidatePage = Number.isInteger(result.page) ? result.page : page;
    candidateTotalPages = Number.isInteger(result.totalPages) ? result.totalPages : 0;
    renderCandidateSummaries(result.items);
    renderCandidatePagination();
    candidateListStatus.textContent = result.items.length === 0 ? "No candidates available." : "";
  } catch {
    candidateList.replaceChildren();
    candidatePagination.hidden = true;
    candidatePageIndicator.textContent = "";
    candidateListStatus.textContent = "";
    candidateListError.textContent = "Unable to load candidates.";
    candidateListError.hidden = false;
    retryCandidateList.hidden = false;
  } finally {
    candidateList.setAttribute("aria-busy", "false");
  }
}

function selectCandidate(candidate, selectedEntry) {
  selectedCandidateId = String(candidate.id ?? "");
  candidateList.querySelectorAll(".candidate-entry").forEach((entry) => {
    const selected = entry === selectedEntry;
    entry.classList.toggle("selected", selected);
    entry.setAttribute("aria-pressed", String(selected));
  });
  candidateDetailsContent.replaceChildren();
  return loadCandidateDetails(selectedCandidateId);
}

function appendCandidateField(list, label, value) {
  const field = document.createElement("div");
  field.className = "detail-field";
  const term = document.createElement("dt");
  setText(term, label);
  const description = document.createElement("dd");
  setText(description, candidateValue(value));
  field.append(term, description);
  list.append(field);
}

function appendCertifications(container, certifications) {
  const heading = document.createElement("h3");
  heading.className = "h5 mt-4";
  setText(heading, "Certifications");
  container.append(heading);
  const values = Array.isArray(certifications)
    ? certifications.map((value) => String(value).trim()).filter(Boolean)
    : [];
  if (values.length === 0) {
    const empty = document.createElement("p");
    setText(empty, "No reported certifications.");
    container.append(empty);
    return;
  }
  const list = document.createElement("ul");
  values.forEach((value) => {
    const item = document.createElement("li");
    setText(item, value);
    list.append(item);
  });
  container.append(list);
}

function renderCandidateDetails(candidate) {
  candidateDetailsContent.replaceChildren();
  const title = document.createElement("h2");
  title.className = "detail-title";
  setText(title, candidateValue(candidate.fullname));
  candidateDetailsContent.append(title);

  const fields = document.createElement("dl");
  [
    ["Email", candidate.email],
    ["Full name", candidate.fullname],
    ["Country", candidate.country],
    ["City", candidate.city],
    ["Position", candidate.position],
    ["Skills", candidate.skills],
    ["Allocation", candidate.allocation],
    ["Years of experience", candidate.yearsOfExperience],
  ].forEach(([label, value]) => appendCandidateField(fields, label, value));
  candidateDetailsContent.append(fields);
  appendCertifications(candidateDetailsContent, candidate.certifications);

  const experienceHeading = document.createElement("h3");
  experienceHeading.className = "h5 mt-4";
  setText(experienceHeading, "Work experience");
  candidateDetailsContent.append(experienceHeading);
  const experiences = Array.isArray(candidate.experiences) ? candidate.experiences : [];
  if (experiences.length === 0) {
    const emptyMessage = document.createElement("p");
    setText(emptyMessage, "No reported experience.");
    candidateDetailsContent.append(emptyMessage);
    return;
  }

  const experienceList = document.createElement("ul");
  experienceList.className = "candidate-experiences";
  experiences.forEach((experience) => {
    const item = document.createElement("li");
    item.className = "candidate-experience";
    const experienceTitle = document.createElement("h4");
    experienceTitle.className = "h6";
    setText(experienceTitle, candidateValue(experience.title));
    const experienceFields = document.createElement("dl");
    [
      ["Company", experience.company],
      ["Period", experience.period],
      ["Responsibilities", experience.responsibilities],
      ["Achievements", experience.achievements],
    ].forEach(([label, value]) => appendCandidateField(experienceFields, label, value));
    item.append(experienceTitle, experienceFields);
    experienceList.append(item);
  });
  candidateDetailsContent.append(experienceList);
}

function clearCandidateSelection() {
  selectedCandidateId = null;
  candidateList.querySelectorAll(".candidate-entry").forEach((entry) => {
    entry.classList.toggle("selected", false);
    entry.setAttribute("aria-pressed", "false");
  });
  candidateDetailsContent.replaceChildren();
  candidateDetailsStatus.textContent = "";
  candidateDetailsError.textContent = "";
  candidateDetailsError.hidden = true;
  retryCandidateDetails.hidden = true;
}

async function loadCandidateDetails(candidateId) {
  candidateDetailsPanel.setAttribute("aria-busy", "true");
  candidateDetailsStatus.textContent = "Loading candidate details…";
  candidateDetailsError.hidden = true;
  retryCandidateDetails.hidden = true;
  candidateDetailsContent.replaceChildren();

  try {
    const response = await fetch(`/api/candidates/${encodeURIComponent(candidateId)}`);
    let candidate = null;
    try {
      candidate = await response.json();
    } catch {
      candidate = null;
    }
    if (response.status === 404 || candidate?.code === "CANDIDATE_NOT_FOUND") {
      if (selectedCandidateId === candidateId) {
        clearCandidateSelection();
        await loadCandidatePage(candidatePage);
      }
      return;
    }
    if (!response.ok || !candidate) throw new Error("Candidate details unavailable");
    if (selectedCandidateId !== candidateId) return;

    renderCandidateDetails(candidate);
    candidateDetailsStatus.textContent = "";
  } catch {
    if (selectedCandidateId !== candidateId) return;
    candidateDetailsContent.replaceChildren();
    candidateDetailsStatus.textContent = "";
    candidateDetailsError.textContent = "Unable to load candidate details.";
    candidateDetailsError.hidden = false;
    retryCandidateDetails.hidden = false;
  } finally {
    if (selectedCandidateId === candidateId || selectedCandidateId === null) {
      candidateDetailsPanel.setAttribute("aria-busy", "false");
    }
  }
}

function positionLabel(position) {
  return position.jobTitle ?? position.jobName ?? "";
}

function positionListLabel(position) {
  return `${positionLabel(position)} - ${position.company ?? ""} - ${position.jobId ?? ""}`;
}

function findPositionEntry(positionId) {
  const entries = positionList.querySelectorAll(".position-entry");
  for (let index = 0; index < entries.length; index += 1) {
    if (entries[index].dataset.jobOfferId === String(positionId)) return entries[index];
  }
  return null;
}

function setSelectionActions(hasSelection) {
  editButton.hidden = !hasSelection;
  deleteButton.hidden = !hasSelection;
  findMatchesButton.hidden = !hasSelection;
}

function clearMatchResults() {
  matchRequestGeneration += 1;
  matchDetailsRequestGeneration += 1;
  matchRequestInFlight = false;
  currentMatchResults = [];
  matchPositionId = null;
  selectedMatch = null;
  findMatchesButton.disabled = false;
  matchResultsList.setAttribute("aria-busy", "false");
  matchResultsList.hidden = false;
  matchResultsRegion.hidden = true;
  requestInformationRegion.hidden = true;
  requestInformationContent.replaceChildren();
  setRequestInformationExpanded(false);
  setMatchResultsExpanded(true);
  matchResultsList.replaceChildren();
  matchStatus.textContent = "";
  matchLoadingOverlay.hidden = true;
  matchLoadingPanel.classList.remove("is-error");
  matchLoadingGear.hidden = false;
  retryMatchesButton.hidden = true;
  retryMatchesButton.disabled = false;
  matchDetailsPanel.hidden = true;
  matchDetailsPanel.setAttribute("aria-busy", "false");
  matchDetailsContent.replaceChildren();
  matchDetailsStatus.textContent = "";
  matchDetailsError.textContent = "";
  matchDetailsError.hidden = true;
  retryMatchDetailsButton.hidden = true;
  setPositionDetailsExpanded(true);
  positionDetailsControls.hidden = true;
  positionTitle.textContent = "";
  positionCompany.textContent = "";
  positionDetailsContent.replaceChildren();
}

function setPositionDetailsExpanded(expanded) {
  positionDetailsContent.hidden = !expanded;
  togglePositionDetailsButton.textContent = expanded
    ? "Collapse Job Offer Details"
    : "Expand Job Offer Details";
  togglePositionDetailsButton.setAttribute("aria-expanded", String(expanded));
}

function setMatchResultsExpanded(expanded) {
  matchResultsContent.hidden = !expanded;
  toggleMatchResultsButton.textContent = expanded ? "⌃" : "⌄";
  toggleMatchResultsButton.setAttribute(
    "aria-label", `${expanded ? "Collapse" : "Expand"} Matching Candidates`,
  );
  toggleMatchResultsButton.setAttribute("aria-expanded", String(expanded));
}

function setRequestInformationExpanded(expanded) {
  requestInformationContent.hidden = !expanded;
  toggleRequestInformationButton.textContent = expanded ? "⌃" : "⌄";
  toggleRequestInformationButton.setAttribute(
    "aria-label", `${expanded ? "Collapse" : "Expand"} Request Information`,
  );
  toggleRequestInformationButton.setAttribute("aria-expanded", String(expanded));
}

function renderRequestInformation(information) {
  requestInformationContent.replaceChildren();
  const summary = information || {};
  const table = document.createElement("table");
  table.className = "request-information-table";
  const header = document.createElement("tr");
  ["Category", "Input tokens", "Output tokens", "Response time"].forEach((label) => {
    const cell = document.createElement("th");
    cell.scope = "col";
    cell.textContent = label;
    header.append(cell);
  });
  table.append(header);
  ["rag", "llm"].forEach((category) => {
    const value = summary[category] || {};
    const row = document.createElement("tr");
    [category.toUpperCase(), value.inputTokens, value.outputTokens,
      value.durationMillis == null ? null : `${value.durationMillis} ms`]
      .forEach((field) => {
        const cell = document.createElement("td");
        cell.textContent = field == null ? "Unavailable" : String(field);
        row.append(cell);
      });
    table.append(row);
  });
  requestInformationContent.append(table);
  const llm = summary.llm || {};
  const costTable = document.createElement("table");
  costTable.className = "request-information-table request-cost-table";
  const costHeader = document.createElement("tr");
  ["LLM cost", "Estimated cost (USD)"].forEach((label) => {
    const cell = document.createElement("th");
    cell.scope = "col";
    cell.textContent = label;
    costHeader.append(cell);
  });
  costTable.append(costHeader);
  [["Input", llm.inputCostUsd], ["Output", llm.outputCostUsd], ["Total", llm.totalCostUsd]]
    .forEach(([label, value]) => {
      const row = document.createElement("tr");
      [label, formatCost(value)].forEach((field) => {
        const cell = document.createElement("td");
        cell.textContent = field;
        row.append(cell);
      });
      costTable.append(row);
    });
  requestInformationContent.append(costTable);
  setRequestInformationExpanded(false);
}

function formatCost(value) {
  return value == null ? "Unavailable" : `US$ ${value}`;
}

function renderMatchResults(items) {
  matchResultsList.replaceChildren();
  items.forEach((match) => {
    const item = document.createElement("li");
    item.className = "match-result";
    const summary = match.candidate ?? {};
    const heading = document.createElement("h3");
    heading.className = "h5 match-result-heading";
    const detailsButton = document.createElement("button");
    detailsButton.type = "button";
    detailsButton.className = "match-result-link";
    const matchBand = matchBandPresentation(match.matchBand);
    detailsButton.setAttribute(
      "aria-label",
      `View match details for ${candidateValue(summary.fullname)}, ${matchBand.label}`,
    );
    setText(detailsButton, `${candidateValue(summary.fullname)} - ${candidateValue(summary.position)}`);
    detailsButton.addEventListener("click", () => loadMatchCandidateDetails(match));
    const scoreBadge = document.createElement("span");
    scoreBadge.className = `match-score-badge ${matchBand.colorClass}`;
    setText(scoreBadge, matchBand.label);
    heading.append(detailsButton);
    heading.append(scoreBadge);
    const explanation = document.createElement("p");
    explanation.className = "match-explanation";
    setText(explanation, match.explanation);
    item.append(heading, explanation);
    matchResultsList.append(item);
  });
}

function matchBandPresentation(label) {
  const presentations = {
    "no match": { label, colorClass: "match-score-red" },
    "low match": { label, colorClass: "match-score-orange" },
    "good match": { label, colorClass: "match-score-yellow" },
    "strong match": { label, colorClass: "match-score-green" },
  };
  return (
    presentations[label] ?? { label: "no match", colorClass: "match-score-red" }
  );
}

function renderMatchCandidateDetails(candidate, match, position) {
  matchDetailsContent.replaceChildren();
  const title = document.createElement("h2");
  title.className = "detail-title";
  setText(title, candidateValue(candidate.fullname));

  const positionContext = document.createElement("p");
  setText(positionContext, `Match for ${positionLabel(position)} · ${candidateValue(position.company)}`);
  matchDetailsContent.append(title, positionContext);

  const scoreSummary = document.createElement("p");
  scoreSummary.className = "match-score-summary";
  setText(
    scoreSummary,
    `Weighted total: ${candidateValue(match.weightedTotalScore)}/100`,
  );
  matchDetailsContent.append(scoreSummary);

  appendRubricBreakdown(matchDetailsContent, match.rubricBreakdown);

  const explanationHeading = document.createElement("h3");
  explanationHeading.className = "h5";
  setText(explanationHeading, "Match explanation");
  const explanation = document.createElement("p");
  setText(explanation, match.explanation);
  matchDetailsContent.append(explanationHeading, explanation);

  const fields = document.createElement("dl");
  [
    ["Email", candidate.email],
    ["Full name", candidate.fullname],
    ["Country", candidate.country],
    ["City", candidate.city],
    ["Position", candidate.position],
    ["Skills", candidate.skills],
    ["Allocation", candidate.allocation],
    ["Years of experience", candidate.yearsOfExperience],
  ].forEach(([label, value]) => appendCandidateField(fields, label, value));
  matchDetailsContent.append(fields);
  appendCertifications(matchDetailsContent, candidate.certifications);

  const experienceHeading = document.createElement("h3");
  experienceHeading.className = "h5 mt-4";
  setText(experienceHeading, "Work experience");
  matchDetailsContent.append(experienceHeading);
  const experiences = Array.isArray(candidate.experiences) ? candidate.experiences : [];
  if (experiences.length === 0) {
    const emptyMessage = document.createElement("p");
    setText(emptyMessage, "No reported experience.");
    matchDetailsContent.append(emptyMessage);
    return;
  }

  const experienceList = document.createElement("ul");
  experienceList.className = "candidate-experiences";
  experiences.forEach((experience) => {
    const item = document.createElement("li");
    item.className = "candidate-experience";
    const experienceTitle = document.createElement("h4");
    experienceTitle.className = "h6";
    setText(experienceTitle, candidateValue(experience.title));
    const experienceFields = document.createElement("dl");
    [
      ["Company", experience.company],
      ["Period", experience.period],
      ["Responsibilities", experience.responsibilities],
      ["Achievements", experience.achievements],
    ].forEach(([label, value]) => appendCandidateField(experienceFields, label, value));
    item.append(experienceTitle, experienceFields);
    experienceList.append(item);
  });
  matchDetailsContent.append(experienceList);
}

function appendRubricBreakdown(container, rubricBreakdown) {
  const heading = document.createElement("h3");
  heading.className = "h5 mt-4";
  setText(heading, "Rubric breakdown");
  container.append(heading);

  const criteria = [
    ["Required skills", rubricBreakdown?.requiredSkills],
    ["Years of experience", rubricBreakdown?.yearsOfExperience],
    ["Professional experience", rubricBreakdown?.professionalExperience],
    ["Certifications", rubricBreakdown?.certifications],
  ];
  criteria.forEach(([label, criterion]) => {
    const section = document.createElement("section");
    section.className = "match-rubric-criterion";
    const criterionHeading = document.createElement("h4");
    criterionHeading.className = "h6";
    setText(criterionHeading, label);
    const details = document.createElement("dl");
    details.className = "match-rubric-fields";
    [
      ["Weight", `${candidateValue(criterion?.weight)}%`],
      ["Raw score", candidateValue(criterion?.rawScore)],
      ["Weighted score", candidateValue(criterion?.weightedScore)],
      ["Citation", candidateValue(criterion?.citation)],
    ].forEach(([fieldLabel, value]) => appendCandidateField(details, fieldLabel, value));
    section.append(criterionHeading, details);
    container.append(section);
  });
}

function isCurrentMatchDetailsRequest(requestGeneration, positionId, match) {
  return requestGeneration === matchDetailsRequestGeneration
    && selectedMatch === match
    && selectedPosition
    && String(selectedPosition.id ?? "") === positionId
    && matchPositionId === positionId;
}

async function loadMatchCandidateDetails(match) {
  if (!selectedPosition || matchPositionId !== String(selectedPosition.id ?? "")) return;
  const candidateId = String(match.candidate?.id ?? "");
  if (!candidateId) return;

  selectedMatch = match;
  const position = selectedPosition;
  const positionId = String(position.id ?? "");
  const requestGeneration = ++matchDetailsRequestGeneration;
  matchResultsList.hidden = true;
  matchDetailsPanel.hidden = false;
  matchDetailsPanel.setAttribute("aria-busy", "true");
  matchDetailsStatus.textContent = "Loading candidate details…";
  matchDetailsError.textContent = "";
  matchDetailsError.hidden = true;
  retryMatchDetailsButton.hidden = true;
  matchDetailsContent.replaceChildren();

  try {
    const response = await fetch(`/api/candidates/${encodeURIComponent(candidateId)}`);
    let candidate = null;
    try {
      candidate = await response.json();
    } catch {
      candidate = null;
    }
    if (!response.ok
        || !candidate
        || candidate.code === "CANDIDATE_NOT_FOUND"
        || String(candidate.id ?? "") !== candidateId) {
      throw new Error("Candidate details unavailable");
    }
    if (!isCurrentMatchDetailsRequest(requestGeneration, positionId, match)) return;
    renderMatchCandidateDetails(candidate, match, position);
    matchDetailsStatus.textContent = "";
  } catch {
    if (!isCurrentMatchDetailsRequest(requestGeneration, positionId, match)) return;
    matchDetailsContent.replaceChildren();
    matchDetailsStatus.textContent = "";
    matchDetailsError.textContent = "Unable to load candidate details. Please retry.";
    matchDetailsError.hidden = false;
    retryMatchDetailsButton.hidden = false;
  } finally {
    if (isCurrentMatchDetailsRequest(requestGeneration, positionId, match)) {
      matchDetailsPanel.setAttribute("aria-busy", "false");
    }
  }
}

function returnToMatchResults() {
  matchDetailsRequestGeneration += 1;
  selectedMatch = null;
  matchDetailsPanel.hidden = true;
  matchDetailsPanel.setAttribute("aria-busy", "false");
  matchDetailsContent.replaceChildren();
  matchDetailsStatus.textContent = "";
  matchDetailsError.textContent = "";
  matchDetailsError.hidden = true;
  retryMatchDetailsButton.hidden = true;
  matchResultsList.hidden = false;
}

async function loadMatches(isRetry = false) {
  if (!selectedPosition || matchRequestInFlight) return;

  const positionId = String(selectedPosition.id ?? "");
  const requestGeneration = ++matchRequestGeneration;
  matchRequestInFlight = true;
  currentMatchResults = [];
  matchPositionId = positionId;
  matchResultsRegion.hidden = true;
  requestInformationRegion.hidden = true;
  requestInformationContent.replaceChildren();
  setRequestInformationExpanded(false);
  setMatchResultsExpanded(true);
  matchResultsList.replaceChildren();
  matchResultsList.setAttribute("aria-busy", "true");
  matchStatus.textContent = "Finding matching candidates…";
  matchLoadingOverlay.hidden = false;
  matchLoadingPanel.classList.remove("is-error");
  matchLoadingGear.hidden = false;
  retryMatchesButton.hidden = true;
  retryMatchesButton.disabled = true;
  matchEmpty.hidden = true;
  matchDetailsPanel.hidden = true;
  positionDetailsControls.hidden = true;
  setPositionDetailsExpanded(true);
  matchDetailsRequestGeneration += 1;
  selectedMatch = null;
  matchResultsList.hidden = false;
  matchDetailsContent.replaceChildren();
  matchDetailsStatus.textContent = "";
  matchDetailsError.textContent = "";
  matchDetailsError.hidden = true;
  retryMatchDetailsButton.hidden = true;
  findMatchesButton.disabled = true;
  let keepLoadingPanelOpen = false;

  try {
    const response = await fetch(
      `/api/job-offers/${encodeURIComponent(positionId)}/matches`,
      { method: "POST" },
    );
    let result = null;
    try {
      result = await response.json();
    } catch {
      result = null;
    }
    if (!response.ok || !result || !Array.isArray(result.items)) {
      throw new Error("Candidate matching unavailable");
    }
    if (requestGeneration !== matchRequestGeneration
        || !selectedPosition
        || String(selectedPosition.id ?? "") !== positionId) return;

    currentMatchResults = result.items;
    renderRequestInformation(result.requestInformation);
    requestInformationRegion.hidden = false;
    matchPositionId = positionId;
    matchStatus.textContent = "";
    matchLoadingPanel.classList.remove("is-error");
    retryMatchesButton.hidden = true;
    if (currentMatchResults.length === 0) {
      matchResultsRegion.hidden = true;
      requestInformationRegion.hidden = false;
      matchEmpty.hidden = false;
      bootstrap.Modal.getOrCreateInstance(matchEmptyModal).show();
    } else {
      matchResultsRegion.hidden = false;
      renderMatchResults(currentMatchResults);
    }
    positionDetailsControls.hidden = false;
    setPositionDetailsExpanded(false);
  } catch {
    if (requestGeneration !== matchRequestGeneration
        || !selectedPosition
        || String(selectedPosition.id ?? "") !== positionId) return;
    currentMatchResults = [];
    matchPositionId = null;
    matchResultsList.replaceChildren();
    matchStatus.textContent = "Unable to find matches.";
    matchLoadingPanel.classList.add("is-error");
    matchLoadingGear.hidden = true;
    retryMatchesButton.hidden = false;
    keepLoadingPanelOpen = true;
  } finally {
    if (requestGeneration === matchRequestGeneration) {
      matchRequestInFlight = false;
      findMatchesButton.disabled = false;
      retryMatchesButton.disabled = false;
      matchResultsList.setAttribute("aria-busy", "false");
      matchLoadingOverlay.hidden = !keepLoadingPanelOpen;
    }
  }
}

function showPosition(position, selectedEntry) {
  if (selectedPosition?.id !== position.id) clearMatchResults();
  selectedPosition = position;
  candidateMatches.hidden = false;
  setSelectionActions(true);
  positionList.querySelectorAll(".position-entry").forEach((entry) => {
    const selected = entry === selectedEntry;
    entry.classList.toggle("selected", selected);
    entry.setAttribute("aria-selected", String(selected));
  });

  setText(positionTitle, positionLabel(position));
  setText(positionCompany, position.company);
  positionDetailsContent.replaceChildren();

  const details = document.createElement("dl");
  detailFields.forEach(([label, property, supportsFormatting]) => {
    const field = document.createElement("div");
    field.className = "detail-field";

    const term = document.createElement("dt");
    term.textContent = label;
    const description = document.createElement("dd");
    if (supportsFormatting) renderFormattedPositionText(description, position[property]);
    else setText(description, position[property]);

    field.append(term, description);
    details.append(field);
  });
  positionDetailsContent.append(details);
}

function renderPositions(nextPositions) {
  clearMatchResults();
  setSelectionActions(false);
  candidateMatches.hidden = true;
  positions = nextPositions;
  positionList.replaceChildren();
  positions.forEach((position) => {
    const entry = document.createElement("div");
    entry.className = "position-entry";
    entry.setAttribute("role", "option");
    entry.setAttribute("aria-selected", "false");
    entry.tabIndex = 0;
    entry.dataset.jobOfferId = String(position.id ?? "");
    entry.setAttribute("aria-label", positionListLabel(position));
    const summary = document.createElement("span");
    summary.className = "position-entry-summary";
    setText(summary, `${positionLabel(position)} - ${position.company ?? ""}`);
    const positionId = document.createElement("span");
    positionId.className = "position-entry-id";
    setText(positionId, position.jobId);
    entry.append(summary, positionId);
    entry.addEventListener("click", () => showPosition(position, entry));
    entry.addEventListener("keydown", (event) => {
      if (event.key === "Enter" || event.key === " ") {
        event.preventDefault();
        showPosition(position, entry);
      }
      if (event.key === "ArrowDown" || event.key === "ArrowUp") {
        event.preventDefault();
        const entries = [...positionList.querySelectorAll(".position-entry")];
        const offset = event.key === "ArrowDown" ? 1 : -1;
        entries[(entries.indexOf(entry) + offset + entries.length) % entries.length]?.focus();
      }
    });
    positionList.append(entry);
  });
}

function openNewOfferForm() {
  formMode = "create";
  offerFields.forEach((field) => { field.value = ""; });
  clearValidation();
  clearFormError();
  clearDiscardPrompt();
  originalFormValues = getFormValues();
  modalTitle.textContent = "New Job Offer";
  bootstrap.Modal.getOrCreateInstance(modalElement).show();
}

function openEditOfferForm() {
  if (!selectedPosition) return;
  formMode = "edit";
  modalTitle.textContent = "Edit Job Offer";
  offerFields.forEach((field) => {
    const value = field.name === "jobName"
      ? positionLabel(selectedPosition)
      : selectedPosition[field.name];
    field.value = value == null ? "" : String(value);
  });
  clearValidation();
  clearFormError();
  clearDiscardPrompt();
  originalFormValues = getFormValues();
  bootstrap.Modal.getOrCreateInstance(modalElement).show();
}

function clearValidation() {
  offerFields.forEach((field, index) => {
    field.classList.remove("is-invalid");
    field.removeAttribute("aria-invalid");
    fieldErrors[index].hidden = true;
    fieldErrors[index].textContent = "Required.";
  });
}

function validateOfferForm() {
  let valid = true;
  offerFields.forEach((field, index) => {
    const value = field.value == null ? "" : String(field.value);
    const blank = value.trim() === "";
    const invalidNumber = field.name === "yearsOfExperience" && value !== ""
      && !Number.isInteger(Number(value));
    const unsupportedAllocation = field.name === "allocation"
      && !blank
      && !["Remote", "Hybrid", "On-site"].includes(value);
    const errorMessage = blank ? "Required." : invalidNumber ? "Enter a whole number."
      : unsupportedAllocation ? "Choose a supported allocation." : "";
    field.classList.toggle("is-invalid", Boolean(errorMessage));
    if (errorMessage) {
      valid = false;
      field.setAttribute("aria-invalid", "true");
      fieldErrors[index].textContent = errorMessage;
      fieldErrors[index].hidden = false;
    } else {
      field.removeAttribute("aria-invalid");
      fieldErrors[index].hidden = true;
    }
  });
  return valid;
}

function offerFormValues() {
  return Object.fromEntries(offerFields.map((field) => [
    field.name,
    field.name === "yearsOfExperience" && field.value !== ""
      ? Number(field.value)
      : field.value,
  ]));
}

async function saveNewOffer(event) {
  event.preventDefault();
  if (!validateOfferForm()) return;

  const response = await fetch("/api/job-offers", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(offerFormValues()),
  });
  if (!response.ok) throw new Error(await responseErrorMessage(response));

  const savedPosition = await response.json();
  positions = [...positions, savedPosition];
  renderPositions(positions);
  const entries = positionList.querySelectorAll(".position-entry");
  const createdEntry = entries[entries.length - 1];
  showPosition(savedPosition, createdEntry);
  bootstrap.Modal.getOrCreateInstance(modalElement).hide();
}

async function saveEditedOffer(event) {
  event.preventDefault();
  if (!validateOfferForm() || !selectedPosition) return;

  const response = await fetch(`/api/job-offers/${encodeURIComponent(selectedPosition.id)}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(offerFormValues()),
  });
  if (!response.ok) throw new Error(await responseErrorMessage(response));

  const updatedPosition = await response.json();
  positions = positions.map((position) => position.id === updatedPosition.id ? updatedPosition : position);
  renderPositions(positions);
  const updatedEntry = findPositionEntry(updatedPosition.id);
  showPosition(updatedPosition, updatedEntry);
  bootstrap.Modal.getOrCreateInstance(modalElement).hide();
}

async function deleteSelectedOffer() {
  if (!selectedPosition) return;
  const response = await fetch(`/api/job-offers/${encodeURIComponent(selectedPosition.id)}`, {
    method: "DELETE",
  });
  if (!response.ok) throw new Error(await responseErrorMessage(response));

  positions = positions.filter((position) => position.id !== selectedPosition.id);
  selectedPosition = null;
  renderPositions(positions);
  positionTitle.textContent = "";
  positionDetailsContent.replaceChildren();
  deleteError.hidden = true;
  deleteError.textContent = "";
}

function saveOffer(event) {
  const save = formMode === "edit" ? saveEditedOffer : saveNewOffer;
  return save(event).catch((error) => showFormError(error.message));
}

async function responseErrorMessage(response) {
  try {
    const error = await response.json();
    if (error && typeof error.message === "string") return error.message;
  } catch {
    return "The job offer could not be saved.";
  }
  return "The job offer could not be saved.";
}

function clearFormError() {
  formError.textContent = "";
  formError.hidden = true;
}

function getFormValues() {
  return offerFields.map((field) => field.value == null ? "" : String(field.value));
}

function requestCloseForm() {
  const changed = getFormValues().some((value, index) => value !== originalFormValues[index]);
  if (changed) {
    discardPrompt.hidden = false;
    return;
  }
  bootstrap.Modal.getOrCreateInstance(modalElement).hide();
}

function clearDiscardPrompt() {
  discardPrompt.hidden = true;
}

function showFormError(message) {
  formError.textContent = message || "The job offer could not be saved.";
  formError.hidden = false;
}

newButton.addEventListener("click", openNewOfferForm);
closeMatchEmptyModalButton.addEventListener("click", () =>
  bootstrap.Modal.getOrCreateInstance(matchEmptyModal).hide());
closeMatchLoadingButton.addEventListener("click", () => {
  matchRequestGeneration += 1;
  matchRequestInFlight = false;
  findMatchesButton.disabled = false;
  retryMatchesButton.disabled = false;
  retryMatchesButton.hidden = true;
  matchLoadingPanel.classList.remove("is-error");
  matchLoadingGear.hidden = false;
  matchStatus.textContent = "";
  matchResultsList.setAttribute("aria-busy", "false");
  matchLoadingOverlay.hidden = true;
});
findMatchesButton.addEventListener("click", loadMatches);
retryMatchesButton.addEventListener("click", () => loadMatches(true));
toggleMatchResultsButton.addEventListener("click", () => {
  setMatchResultsExpanded(matchResultsContent.hidden);
});
toggleRequestInformationButton.addEventListener("click", () => {
  setRequestInformationExpanded(requestInformationContent.hidden);
});
togglePositionDetailsButton.addEventListener("click", () => {
  setPositionDetailsExpanded(positionDetailsContent.hidden);
});
backToMatchResultsButton.addEventListener("click", returnToMatchResults);
retryMatchDetailsButton.addEventListener("click", () =>
  selectedMatch ? loadMatchCandidateDetails(selectedMatch) : undefined);
editButton.addEventListener("click", openEditOfferForm);
deleteButton.addEventListener("click", () => {
  return deleteSelectedOffer().catch((error) => {
    deleteError.textContent = error.message || "The job offer could not be deleted.";
    deleteError.hidden = false;
  });
});
cancelButton.addEventListener("click", requestCloseForm);
closeButton.addEventListener("click", requestCloseForm);
continueEditingButton.addEventListener("click", clearDiscardPrompt);
discardChangesButton.addEventListener("click", () => {
  clearDiscardPrompt();
  bootstrap.Modal.getOrCreateInstance(modalElement).hide();
});
offerForm.addEventListener("submit", saveOffer);
candidatePreviousPage.addEventListener("click", () => {
  if (candidatePage > 0) loadCandidatePage(candidatePage - 1);
});
candidateNextPage.addEventListener("click", () => {
  if (candidatePage < candidateTotalPages - 1) loadCandidatePage(candidatePage + 1);
});
retryCandidateList.addEventListener("click", () => loadCandidatePage(candidatePage));
retryCandidateDetails.addEventListener("click", () =>
  selectedCandidateId ? loadCandidateDetails(selectedCandidateId) : undefined);
candidatesTab.addEventListener("shown.bs.tab", () => loadCandidatePage(0));

async function loadPositions() {
  try {
    const response = await fetch("/api/job-offers");
    if (!response.ok) throw new Error("Job-offer request failed");
    const positions = await response.json();
    renderPositions(Array.isArray(positions) ? positions : []);
  } catch {
    positionList.textContent = "Unable to load open positions";
    positionList.classList.add("load-error");
  }
}

loadPositions();
loadCandidatePage(0);

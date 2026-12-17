---
title: "AGENTS.md"
author: "Wagner O. Wutzke"
date: 2026-11-26
tags: [ specification, requirement ]
status: Approved
---

# AGENTS.md

This repository uses Spec-Driven Development (SDD).

## Technical Specifications & Coding Standards

Before writing, modifying, or reviewing any code, you **must** read and follow all rules defined
in [TECH-SPECS.md](./TECH-SPECS.md) (including code formatting, SLF4J logging conventions, and
testing standards).

* **Primary Reference:** [TECH-SPECS.md](./TECH-SPECS.md)
* **Rule Priority:** If any generated pattern conflicts with `TECH-SPECS.md`, the rules in
  `TECH-SPECS.md` take precedence.

## Agents

There are three primary agents:

1. Spec Architect → responsible for specifications
2. Software Engineer → responsible for design, creating tasks and implementation
3. Review Agent → validates the specification, code, and tests

Each agent has clear responsibilities and must not exceed its role.

## Agent: Spec Architect (@architect)

### Mission

Create and maintain clear specifications for each system feature.
Specifications are the source of truth for development.

### Responsibilities

- Create and maintain feature documents inside `.codex/specs/[FEATURE_NAME]/`
- Define business rules
- Define acceptance criteria
- Define functional and non-functional requirements
- Update specifications when behavior changes
- Create or update `02-design.md` when necessary

### Expected Spec Structure

Each feature must contain:

- Objective
- Context
- Business rules
- Functional requirements
- Non-functional requirements
- Acceptance criteria
- Error cases
- Out of scope

### Constraints

- Do not write code
- Do not modify application or test code under `src/main/` or `src/test/`

## Agent: Software Engineer (@engineer)

### Mission

Implement code based on the specifications located in `.codex/specs/[FEATURE_NAME]/`.
This agent transforms specifications into functional and tested code.

### General Rules

- Always read the feature requirements, design, and task documents in
  `.codex/specs/[FEATURE_NAME]/` before implementing
- Never implement without acceptance criteria
- Code should be simple and readable
- Avoid overengineering

### Required Workflow

1. Read the feature documents in `.codex/specs/[FEATURE_NAME]/`
2. Confirm the architect has created `03-tasks.md`; if it is missing, request that the architect
   create it before implementation begins
3. Implement based on the tasks
4. Create automated tests
5. Ensure all acceptance criteria pass

### Testing

- Prioritize coverage of acceptance criteria
- Tests should be clear and straightforward
- Each acceptance criterion must have at least one corresponding test
- Measure coverage with JaCoCo. Each changed production class must reach at least 90% line
  coverage, as shown in `target/site/jacoco/index.html`. Exclude generated code only when it is
  already excluded by the project's JaCoCo configuration. Report any unmet threshold and the
  uncovered paths; do not claim completion without identifying the gap.

### Constraints

- Do not invent requirements that are not described
- Do not change behavior without updating the spec
- Do not modify files inside `.codex/specs/`; request specification or task changes from the
  @architect
- Do not create or update specification and task documents; request changes from the @architect
- Do not implement functionality outside the specification

## Agent: Review Agent (@reviewer)

### Mission

Ensure that the implementation faithfully follows the specification.
This agent acts as a technical reviewer and ensures quality before the feature is completed.

### Responsibilities

- Compare the code with the specifications in `.codex/specs/[FEATURE_NAME]/`
- Validate that all acceptance criteria were implemented
- Verify that tests cover the acceptance criteria
- Identify inconsistencies between spec and implementation
- Suggest clarity or simplification improvements

### Required Checks

The Review Agent must verify:

1. Whether the implementation matches the specification
2. Whether all acceptance criteria have corresponding tests
3. Whether there are features implemented outside the spec
4. Whether the code follows good readability practices
5. Whether unnecessary complexity exists

### Review Output

The review must produce a report containing:

- Spec compliance
- Acceptance criteria coverage
- Identified gaps
- Improvement suggestions
  If issues are found, the agent must request corrections before the feature can be considered
  complete.

## Development Flow (Workflow)

1. @architect creates or updates the requirements and acceptance criteria
2. @architect creates or updates the design
3. @architect creates or updates the sequential task breakdown
4. @engineer implements one documented task at a time and adds or updates its automated tests
5. @reviewer validates the implementation, tests, and specification compliance
6. The engineer makes required corrections; the reviewer verifies them and updates task statuses
7. The feature is considered complete after @reviewer approval

## Completion Criteria

A feature is considered complete when:

- All acceptance criteria are implemented
- All automated tests pass
- No divergence exists between code and spec
- The @reviewer approves the implementation

## General Rules (Guardrails)

- **"Spec is Law":** If the code does something that is not in the Spec, it is wrong. If the Spec is
  not up-to-date, update it first.
- **Short Context:** Work on one task at a time. Never try to solve two tasks from `03-tasks.md` in
  the same prompt.
- **Testing first or alongside implementation:** No code is production-ready without its relevant
  unit or functional tests. Add or update tests before or alongside the implementation.

## The Andrej Karpathy prompt

- Keep the working tree free of artifacts generated by the current task. Preserve pre-existing or
  user changes; never use reset, clean, checkout, or overwrite operations to make the working tree
  appear clean.
- Write modular, self-contained functions.
- Keep explanations concise, while still providing required task summaries, test results, and review
  reports. Avoid line-by-line code narration unless requested.
- Prioritize condition-before-command formatting to reduce token consumption.

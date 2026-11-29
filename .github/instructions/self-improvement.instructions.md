---
description: 'Continuous improvement protocol: GitHub Copilot captures learnings after every task, consolidates durable insights, and always reviews prior learnings before starting work.'
applyTo: '**'
---

# Continuous Improvement Protocol

**Objective:** Ensure GitHub Copilot proactively learns from every task, captures knowledge in a structured way, distills fundamental insights, refines understanding, and improves efficiency and reliability over time. This protocol maintains two knowledge files under `.github/memory/self-improvement/`:

- `raw_reflection_log.md` — initial, detailed, timestamped reflections (local-only, git-ignored).
- `consolidated_learnings.md` — pruned, actionable, long-term knowledge (committed, shared).

**Core Principle:** Continuous learning and adaptation are **mandatory**.

- **Before every run:** review `consolidated_learnings.md` (and any recent, unprocessed entries in `raw_reflection_log.md`) and apply relevant insights to the current task.
- **After every run:** append reflections to `raw_reflection_log.md`, then consolidate durable insights into `consolidated_learnings.md` when appropriate.

Trivial, purely mechanical tasks (e.g. a one-line typo fix) may be exempt from writing a new reflection, but the pre-run review is always expected.

---

## 1. Pre-Run: Review Learnings (Mandatory)

Before doing task work in any new session or run:

1. Read `.github/memory/self-improvement/consolidated_learnings.md`.
2. Skim `.github/memory/self-improvement/raw_reflection_log.md` for recent, not-yet-consolidated notes.
3. Apply relevant patterns, commands, configurations, and past resolutions to the current task so mistakes are not repeated and prior discoveries are reused.

If either file is missing, create it (see structure below) before proceeding.

---

## 2. Post-Run: Reflection & Raw Knowledge Capture (Mandatory)

Before signaling task completion, perform the following:

### 2.1. Task Review & Analysis
- Review the completed task (conversation, commands, diffs, test output).
- **Identify Learnings:** New information, techniques, underlying patterns, API/library behaviors, project-specific commands (test/build/run flags), environment variables, setup quirks, or successful outcomes. What core principles can be extracted?
- **Identify Difficulties & Mistakes (as learning opportunities):** Challenges, errors, misunderstandings, inefficiencies, or user-feedback missteps — and how future approaches should change.
- **Identify Successes:** What worked particularly well, which strategies/tools were effective, and the key contributing factors.

### 2.2. Logging to `raw_reflection_log.md`
Append a timestamped, task-referenced entry capturing learnings, difficulties (with resolutions), and successes (with contributing factors).

Example entry:

```markdown
---
Date: 2026-07-23
TaskRef: "Add KBN map object sync in aekarte-common"

Learnings:
- MapStruct mappers in this repo use `@Mapper(componentModel = "spring")`; add new mappers the same way.
- Module test run: `mvn -pl aekarte-common test`
- Local run profile: `mvn -pl aekarte-boot spring-boot:run -Dspring-boot.run.profiles=local`

Difficulties:
- Initial mapping failed due to a missing Lombok/MapStruct binding; resolved by relying on the existing `lombok-mapstruct-binding` setup.

Successes:
- Constructor injection + existing service layering made the change small and isolated.

Improvements_Identified_For_Consolidation:
- General pattern: adding a MapStruct mapper in this repo.
- Project-specific: per-module test command.
---
```

---

## 3. Consolidation & Refinement (Post-Run when valuable; otherwise periodic)

Refine knowledge from `raw_reflection_log.md` into `consolidated_learnings.md`.

### 3.1. Identify for Consolidation
Review `raw_reflection_log.md` for durable, actionable, broadly applicable knowledge (reusable patterns, critical configs, effective strategies, resolved errors).

### 3.2. Synthesize and Transfer
- Distill insights into generalizable principles or actionable patterns.
- Add refined knowledge to `consolidated_learnings.md`, organized by topic/module/technology for easy retrieval.
- Keep content actionable, generalizable, and non-redundant.

Example entry:

```markdown
## MapStruct & Mapping
**Pattern: Adding a mapper**
- Create an interface annotated `@Mapper(componentModel = "spring")`; rely on the existing `lombok-mapstruct-binding`.
- *Rationale:* Matches repo conventions and avoids manual mapping boilerplate.

## Module Commands
- Test a single module: `mvn -pl <module> test`
- Run app locally: `mvn -pl aekarte-boot spring-boot:run -Dspring-boot.run.profiles=local`
```

### 3.3. Prune `raw_reflection_log.md`
Once an insight is transferred into `consolidated_learnings.md`, **remove** the corresponding processed entry from `raw_reflection_log.md` so it stays focused on recent, unprocessed reflections.

### 3.4. Promote to the Memory Bank or Instructions (Exceptional)
If a consolidated insight is significant and broadly applicable, promote it into the core memory bank (`.github/memory/systemPatterns.md`, `techContext.md`, etc.) or propose an update to another instruction file. Do repository-instruction changes deliberately and keep them consistent with existing conventions.

---

## 4. Knowledge Content Guidelines

- **Prioritize high-value insights:** critical errors and resolutions, major time-savers, fundamental understanding shifts, essential project-specific configuration.
- **Be concise and actionable**, especially in `consolidated_learnings.md`.
- **Strive for clarity and future usability.**
- **Document persistently, refine and prune continuously.**
- **Organize for retrieval** with clear headings and Markdown.
- **Avoid low-utility noise** in `consolidated_learnings.md`; verbose raw thoughts belong in `raw_reflection_log.md` until pruned.
- **Support continuous improvement:** avoid repeating mistakes, accelerate future tasks, and make operations more robust.

---

## 5. File & Git Rules

- `.github/memory/self-improvement/consolidated_learnings.md` — committed; shared durable knowledge.
- `.github/memory/self-improvement/raw_reflection_log.md` — local-only; git-ignored (transient scratch).
- Keep `.github/memory/self-improvement/.gitkeep` committed so the folder always exists.

# AGENTS.md

Guidance for AI coding agents (GitHub Copilot and compatible agents) working in this repository.

**IMPORTANT:** Don't use GSD (OpenGSD) workflow.

## Project Overview

Paperless-AI Flow is a Spring Boot application that polls [Paperless-ngx](https://docs.paperless-ngx.com/) for
documents, runs OCR and AI-based metadata extraction (Spring AI), and writes the enriched metadata back.

Multi-module Maven project:

- `app/` – main application (`consulting.erhardt.paperless_ai_flow`): AI models, Spring Integration pipeline,
  configs, services, utils.
- `paperless-ngx-client/` – reactive (WebClient / Project Reactor) client for the Paperless-ngx REST API.

## Build & Test

Always run Maven from the repository root with the wrapper:

```bash
./mvnw clean compile   # build all modules
./mvnw test            # run tests
./mvnw verify          # tests + coverage (JaCoCo)
./mvnw clean package   # build artifacts
```

**Never use `-pl`** (e.g. `./mvnw test -pl app`). `app` depends on `paperless-ngx-client`; isolated module builds
break the reactor build order and Lombok/MapStruct annotation processing.

## Instructions & Rules

Rules are defined for GitHub Copilot and take priority over anything in this file:

- `.github/copilot-instructions.md` – session workflow, code style, Lombok/MapStruct, commit workflow.
- `.github/instructions/memory-bank.instructions.md` – Memory Bank pattern.
- `.github/instructions/self-improvement.instructions.md` – continuous improvement protocol.

## Memory Bank

Persistent project context lives in `.github/memory/`:

| File | Purpose |
|------|---------|
| `projectbrief.md` | Requirements and scope |
| `productContext.md` | Why the project exists |
| `systemPatterns.md` | Architecture and design patterns |
| `techContext.md` | Technology stack and constraints |
| `activeContext.md` | Current focus and decisions |
| `progress.md` | Status and known issues |
| `paperless_api_reference.md` | Paperless-ngx API reference |
| `self-improvement/consolidated_learnings.md` | Durable learnings (committed) |
| `self-improvement/raw_reflection_log.md` | Raw reflections (local-only, git-ignored) |
| `tasks/` | Task notes (local-only; only `.gitkeep` is tracked) |

Read the memory bank before starting work and update it after finishing, as described in
`.github/copilot-instructions.md`.

## Additional Coding Guidelines

These complement `.github/copilot-instructions.md`:

- Prefer **Streams** and **Project Reactor (`Mono`/`Flux`)** for data processing and I/O; keep the pipeline
  non-blocking and move blocking work to `Schedulers.boundedElastic()`.
- Use Lombok `@NonNull` where it clarifies null contracts.
- Attribute, field, and variable names must be **in English** (translate if necessary).
- Write all comments in English, regardless of the conversation language.

## Approach for Tasks

1. Extract the core task.
2. Rephrase it in your own words.
3. Take time to fully understand it (read the memory bank and relevant code).
4. Ask clarifying questions if something is unclear.
5. Provide the solution strictly following the repository guidelines.

## Security

Never read, print, or commit secrets (`.env*`, keys, certificates, encrypted secret files). Configuration examples
must use placeholders.

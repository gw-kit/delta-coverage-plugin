# ADR: Per-project Delta Coverage Tasks with Root Aggregation

Each project gets its own delta coverage tasks. The root project orchestrates them and aggregates coverage
through Gradle variants.

- **Status:** Proposed
- **Date:** 2026-12-22

## Contents

- [Context](#context)
- [Decision](#decision)
  - [Tasks](#tasks)
  - [Data Exchange](#data-exchange)
  - [Violation Rules](#violation-rules)
  - [Manual Views](#manual-views)
- [Consequences](#consequences)
  - [Breaking Change](#breaking-change)
- [Current State](#current-state)

## Context

The plugin registers all tasks in the root project. Each `deltaCoverage<View>` task reads sources, classes,
and coverage binaries from every project. No project can check its own coverage in isolation.

The DSL stays the same, and the plugin is still applied to the root project only.

## Decision

### Tasks

| Task | Scope | Type |
|---|---|---|
| `:project:deltaCoverage` | Project | Lifecycle for the project's calculations |
| `:project:deltaCoverage<View>` | Project | Calculation |
| `:deltaCoverageAll` | Build | Lifecycle for everything, including aggregation |
| `:deltaCoverageAll<View>` | Build | Lifecycle for one view in all projects |
| `:deltaCoverageAggregated` | Build | Calculation over all views and projects |

- Project tasks exist in every `java` project, including the root.
- `deltaCoverageAggregated` is always registered. It is skipped when the build has only one calculation,
  unless the `aggregated` view sets `enabled` explicitly.
- `deltaCoverageAggregated` does not depend on other delta coverage tasks.

### Data Exchange

- Each project publishes consumable configurations with sources, class directories, and coverage binaries.
  An attribute identifies the view.
- The root project adds every `java` project as a dependency of its resolvable configurations.
- Class directory artifacts carry the dependency on compilation.
- Coverage binary artifacts have no `builtBy`, so a coverage task does not run tests.

### Violation Rules

- Per-project tasks check the rules of their view.
- `deltaCoverageAggregated` checks the rules of the `aggregated` view.

In a multi-module build, tests in module `B` can cover code in module `A`. The per-project check in `A`
reports that code as uncovered and can fail the build.

### Manual Views

A manual view has `coverageBinaryFiles` and no `Test` task. It gets one root task, `deltaCoverage<View>`,
that matches the binaries against the code of all projects. `deltaCoverageAll` triggers it.

## Consequences

- Each project can check and report its own coverage.
- Per-project reports are written to the `build` directory of each project.
- No task checks the rules of one view across the whole build.
- Ordering between `Test` tasks and the aggregated task uses `mustRunAfter`. This remains a cross-project
  reference and limits compatibility with isolated projects.

### Breaking Change

The new structure ships in a major version with a migration guide.

| Before | After |
|---|---|
| `./gradlew deltaCoverage` also runs aggregation | Run `./gradlew deltaCoverageAll` |
| `deltaCoverage<View>` covers all projects | It covers one project |
| Root summary `<view>-summary.json` covers all projects | It covers the root project only |

## Current State

Not implemented:

- Lazy registration of manual view tasks. They still use `afterEvaluate` and eager creation.
- A single application of view-level `excludeClasses`. Per-project tasks apply it twice.
- Migration guide and user documentation.
- Functional test updates. Functional tests have not run against the new structure.

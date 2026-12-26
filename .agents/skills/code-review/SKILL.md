---
name: code-review
description: >-
  Conducts thorough, structured static code reviews for pull requests, Git diffs, staged changes, or specific files focusing on Clean Architecture, Kotlin/Spring Boot idioms, reliability, performance, and test coverage.
  Use this skill whenever the user asks for a code review, pull request (PR) inspection, diff analysis, architecture compliance check, or code quality assessment. (For security audits, use the `security-review` skill instead.)
---

# Code Review Skill

This skill provides a systematic, multi-dimensional code review workflow tailored for Clean Architecture, Kotlin/Spring Boot standards, reliability, performance, and high code quality.

> **Scope Note**: Security audits and vulnerability reviews are handled separately by the `security-review` skill and `security-reviewer` agent. Build and test execution are handled by `build-tester`.

---

## 1. Review Objectives & Guiding Principles

- **Architectural Purity**: Enforce clean hexagonal boundaries between Domain, Infrastructure/Persistence, and Controller layers.
- **Reliability & Correctness**: Detect logical bugs, unhandled edge cases, concurrency hazards, transaction issues, and null-safety violations.
- **Performance & Scalability**: Catch N+1 queries, unbounded pagination, missing indexes, and resource leaks.
- **Maintainability & Idioms**: Promote idiomatic Kotlin, clean naming conventions, single-responsibility use cases, and proper test coverage.
- **Actionable & Constructive Feedback**: Provide exact file links, severity ratings, explanation of "why", and copy-pasteable diff/code suggestions.

---

## 2. Review Process & Workflow

Follow these sequential steps when conducting a code review:

### Step 1: Identify Review Scope & Context
1. Determine the target files or changes:
   - **Working Tree / Uncommitted Changes**: Inspect `git status` and `git diff`.
   - **Branch / Commit Diff**: Compare current branch against base branch (e.g. `git diff main...HEAD`).
   - **Specific Files / Features**: Inspect requested file(s) and their immediate dependencies.
2. Read related domain models, use cases, and configuration to understand business context.

### Step 2: Deep Multi-Dimensional Analysis (Static Inspection Only)
Evaluate changes across the 5 core dimensions without running builds or unit tests:

1. **🏗️ Architecture & Layering (Clean / Hexagonal)**:
   - Ensure the **Domain layer** remains pure (no Spring Web, JPA, HTTP, or infrastructure dependencies).
   - Verify that data access logic stays within **Repository/Adapter** implementations.
   - Check that DB entities (`*Db`) are mapped to Domain entities (`User`, etc.) using dedicated mappers before reaching use cases.
   - Ensure controllers only handle HTTP deserialization, delegation to use cases, and HTTP response mapping.

2. **☕ Kotlin & Framework Idioms**:
   - Leverage Kotlin null-safety (`?`, `let`, `takeIf`, `?:`) without reckless `!!` force unwrap.
   - Use immutable data structures (`val`, `List`, data classes with `.copy()`) where appropriate.
   - Ensure correct Spring annotations (`@Service`, `@Repository`, `@Transactional`, `@RestController`).
   - Ensure proper exception handling: business domain exceptions translated into standard `ResponseStatusException` (e.g., 400, 401, 403, 404).

3. **⚡ Database & Performance**:
   - Identify potential N+1 queries, unindexed queries on large tables, or missing transaction boundaries.
   - Verify pagination parameters (`page`, `limit`) and sensible bounds.
   - Prevent connection leaks, long blocking calls, or unconstrained resource allocation.

4. **🧪 Test Quality & Edge Cases (Static Inspection)**:
   - Check for unit/integration tests covering positive, negative, and boundary scenarios by reading test files.
   - Verify edge cases: null/blank inputs, expired states, duplicate keys, invalid states.

5. **📝 Documentation & API Contracts**:
   - Verify updated API request/response payloads match specs and documentation (e.g. `AGENTS.md`).
   - Verify clear and maintainable comments, naming, and logging structure.

*For a full itemized checklist across all dimensions, see [Review Checklist](./references/checklist.md).*

---

## 3. Review Report Format

Format the review output in a clear, consistent structure:

````markdown
## 📋 Code Review Summary

**Overall Verdict**: [ ✅ Approved / ⚠️ Approved with Comments / ❌ Changes Requested ]
**Scope**: [Summary of reviewed files, commits, or features]

### 🎯 Key Highlights & Strengths
- [Highlight good practices, clean patterns, or solid test coverage observed]

---

### 🚨 Critical / Major Issues (Must Fix)
*(Logic bugs, crash/NPE hazards, data corruption, architectural violations, breaking API contracts)*

#### 1. [Issue Title]
- **Location**: [filename.kt:L12-L18](file:///path/to/filename.kt#L12-L18)
- **Severity**: Critical / Major
- **Description**: Clear explanation of what is wrong and the potential risk/impact.
- **Recommendation**:
```diff
- problematic_line()
+ corrected_line()
```

---

### 💡 Suggestions & Improvements (Should Fix / Nice to Have)
*(Refactoring, performance optimizations, naming clarity, idiomatic Kotlin improvements)*

#### 1. [Suggestion Title]
- **Location**: [filename.kt:L45](file:///path/to/filename.kt#L45)
- **Severity**: Minor / Nitpick
- **Description**: Suggested improvement with rationale.
- **Proposed Solution**:
```kotlin
// Example clean code
```
````

---

## 4. Severity Definitions

- **🚨 Critical**: Data corruption, service crash, fatal logic/compilation bug, breaking API contract, or severe architectural violation. Blocks merge.
- **⚠️ Major**: Incorrect business logic, broken error handling, unhandled edge cases, missing transaction boundaries, or performance regressions. Requires resolution.
- **💡 Minor**: Suboptimal performance, minor code duplication, missing test case, non-idiomatic pattern. Recommended to address.
- **🎨 Nitpick**: Naming style, formatting, minor comment updates. Optional.

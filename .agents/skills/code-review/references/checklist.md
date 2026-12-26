# Comprehensive Code Review Checklist

Use this checklist during static code reviews to systematically inspect changed files.

> **Note**: Security & authentication checks are intentionally excluded here and handled by the `security-review` skill (`security-reviewer` agent).

---

## 1. 🏗️ Clean Architecture & Layering

- [ ] **Domain Purity**:
  - Does the `domain/` package contain zero dependencies on Spring Web, JPA annotations, or external database drivers?
  - Are domain exceptions (`UnAuthorizedException`, `IllegalArgumentException`, etc.) defined independently of HTTP status codes?
- [ ] **Port & Adapter Boundaries**:
  - Do use cases depend only on domain repository interfaces (Ports), not persistence implementations?
  - Are persistence adapters located strictly within `repository/`?
- [ ] **Data Mapping**:
  - Are JPA DB entities (`UserDB`, etc.) mapped to domain models (`User`, `Role`) using dedicated mapper classes (e.g. `UserDbMapperImpl`)?
  - Is database state never leaked directly into HTTP controllers?
- [ ] **Controller Boundaries**:
  - Do controllers restrict their responsibility to extracting HTTP request data, validating raw input syntax, calling use cases, and mapping domain outcomes to HTTP status codes (`ResponseStatusException`)?

---

## 2. ☕ Kotlin & Spring Boot Idioms

- [ ] **Null Safety**:
  - Are Kotlin nullable types (`?`) handled safely using safe calls (`?.`), Elvis operator (`?:`), or `let`/`takeIf`?
  - Avoid unsafe force unwraps (`!!`) unless an invariant was previously proven.
- [ ] **Immutability & Data Classes**:
  - Are domain entities modeled as immutable `data class` with `val` properties?
  - Are state transitions performed via `.copy(...)` rather than mutable property setters?
- [ ] **Spring Annotations & Dependency Injection**:
  - Are components properly annotated with `@Service`, `@Repository`, `@RestController`, or `@Component`?
  - Is constructor injection or `@Autowired` used consistently?
  - Are transactions marked with `@Transactional` where atomic database operations occur?
- [ ] **Error Handling**:
  - Are exceptions caught cleanly and converted to meaningful HTTP status codes (`400 BAD_REQUEST`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `404 NOT_FOUND`, `409 CONFLICT`)?

---

## 3. ⚡ Database & Performance

- [ ] **Query Efficiency**:
  - Are database queries indexed on filtered/sorted columns (e.g. `email`)?
  - Are paginated endpoints utilizing `Pageable` / `page` & `limit` with sensible upper bounds?
  - Are N+1 query patterns or unnecessary database round-trips avoided?
- [ ] **Data Integrity**:
  - Are unique constraints enforced at the database level (`@Column(unique = true)`) as well as in business logic?
  - Are cascade operations and foreign keys handled properly to prevent orphaned records?

---

## 4. 🧪 Testing & Validation (Static Inspection)

- [ ] **Test Coverage**:
  - Are there unit tests for newly added or modified use cases, repositories, and controllers?
  - Are edge cases (null/blank inputs, expired states, duplicate email, invalid state transitions) covered in the test code?
- [ ] **Test Quality**:
  - Are Mockito matchers null-safe for Kotlin 1.3.72 and are assertions meaningful (verifying both return values and key interactions)?

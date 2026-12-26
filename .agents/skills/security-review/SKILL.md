---
name: security-review
description: >-
  Conducts focused static security code reviews and vulnerability audits for pull requests, Git diffs, staged changes, or specific files.
  Use this skill whenever performing security audits, auth/authz checks, cryptographic reviews, OTP lifecycle verification, injection defense analysis, or OWASP compliance reviews.
---

# Security Review Skill

This skill provides a systematic, static **Application Security Review** workflow tailored for authentication and user identity microservices built with Kotlin, Spring Boot, Spring Security, PostgreSQL, and Redis.

---

## 1. Security Review Objectives & Guiding Principles

- **Static Inspection Only**: Perform security analysis purely by reading source code and read-only Git diffs. Never run builds, unit tests, or modify project source code.
- **Defense in Depth**: Verify authentication, authorization, cryptography, session/token lifecycles, and input sanitization across every boundary (HTTP filter, controller, use case, repository, and templates).
- **Zero Trust on Client Input**: Treat all headers, query/form params, tokens, JSON bodies, and external identity provider tokens as untrusted until validated.
- **Actionable Remediation**: For every finding, document the exact file/line, OWASP/CWE reference, exploitation scenario or future risk, and a concrete Kotlin/Spring remediation snippet.

---

## 2. Security Review Process & Workflow

Follow these sequential steps when conducting a security review:

### Step 1: Identify Security Attack Surface & Scope
1. Determine target files or changes:
   - **Working Tree / Uncommitted Changes**: Inspect via read-only `git status` and `git diff`.
   - **Branch / Commit Diff**: Compare against base branch (e.g., `git diff main...HEAD`).
   - **Specific Files / Endpoints**: Inspect requested files along with their security filters, token utilities, use cases, repositories, and configuration (`application.properties`, `ApiSecurityConfig`, `ApiKeyFilter`).
2. Identify trust boundaries, exposed endpoints, sensitive data flows (passwords, tokens, OTPs, PII), and privilege levels (`Public`, `USER`, `ADMIN`).

### Step 2: Deep Multi-Dimensional Security Analysis
Evaluate the code across 6 core security domains (refer to [Security Audit Guide](./references/security-audit.md) for the complete itemized audit checklist):

1. **🔑 API-Key, Web & Transport Security**:
   - Validate `API-KEY` enforcement via `ApiKeyFilter` on `/api/**`.
   - Review `ApiSecurityConfig` (stateless session policy, CORS `ALLOW_ORIGIN`, CSRF policy, public vs protected routes).
   - Check for timing attacks on secret/key comparisons (constant-time comparison).

2. **🪪 Authentication, JWT & OAuth2**:
   - Validate `HS256` signature verification using `JWT_SECRET` and strict `expireDate` checking.
   - Verify strict token type isolation (`ACCESS` vs `REFRESH`).
   - Verify Google ID Token validation (`GoogleUtilImpl`: audience `GOOGLE_AUTH_CLIENT_ID`, signature, issuer, `email_verified`).

3. **🛡️ Authorization & Access Control (BOLA / IDOR / Privilege Escalation)**:
   - Verify `user.role == Role.ADMIN` on all administrative endpoints.
   - Verify `Role.USER` isolation so users can only view/modify their own account.
   - Verify `user.isBlocked == true` is checked and rejected across all operations (login, refresh, profile, password, verification).

4. **🔐 Cryptography & Secret Management**:
   - Verify password hashing with `BCryptPasswordEncoder` (never store or log plaintext passwords).
   - Audit `AES-GCM` usage (`AESGCMEncryptorImpl`): 128-bit key (`AES_SECRET_KEY`), 96-bit nonce (`AES_NOUNCE_KEY`), **static nonce/IV reuse risks**, and authentication tag integrity.
   - Ensure zero hardcoded secrets, keys, or credentials in code or config files.

5. **⏱️ OTP Lifecycle, Brute-Force & Enumeration Defense**:
   - Verify 6-digit OTP generation uses `SecureRandom` (`SecureRandomUtils`).
   - Verify Redis TTL (3 minutes) and immediate deletion (*single-use*) upon successful verification to prevent replay attacks.
   - Check for brute-force protections (rate limiting / attempt limits) and account/email enumeration leaks.

6. **💉 Input Validation, Injection & Information Disclosure**:
   - Check for SQL/JPA injection (ensure parameterized Spring Data JPA queries).
   - Check for XSS / SSTI in Thymeleaf email templates (`displayName`, verification/reset URLs).
   - Check for sensitive data leakage (passwords, OTPs, JWTs, stack traces, internal error details) in HTTP responses and logs.

---

## 3. Severity Classification

Classify every security finding into 3 severity tiers:

- **🚨 Critical (Harus Diperbaiki / Fatal)**: Exploitable security vulnerabilities or severe security defects that must be fixed immediately — e.g., auth/authorization bypass, missing `isBlocked` or `Role.ADMIN` checks, JWT signature/expiry bypass, token type confusion, OTP replay vulnerability (not deleted after use), hardcoded secrets/plaintext passwords, SQL/template injection, or broken cryptography (e.g., catastrophic key/nonce misuse).
- **⚠️ Warning (Berjalan Sementara, Berpotensi Masalah di Masa Depan)**: Security weaknesses or missing hardening controls that currently operate without immediate crash but introduce future exploit risk — e.g., missing rate limiting/brute-force protection on OTP/login, user/email enumeration via differing error messages, non-constant-time secret comparison, overly permissive CORS, or weak password/input validation constraints.
- **💡 Low Priority (Prioritas Rendah / Tidak Menyebabkan Kerusakan)**: Security hygiene and defense-in-depth improvements with low direct exploitability — e.g., minor hardening headers, redundant defensive checks, clarifying security comments, or tightening non-sensitive error wording.

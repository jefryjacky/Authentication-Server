# Security Audit & Vulnerability Guide

This reference document outlines specific security review guidelines for the **Authentication-Server** microservice.

---

## 1. API-Key, Web & Spring Security Configuration

- **API-Key Filter (`ApiKeyFilter`)**:
  - Verify every `/api/**` endpoint enforces the `API-KEY` header against `API_KEY`.
  - Verify secret comparison uses constant-time comparison (`MessageDigest.isEqual`) to prevent timing side-channel attacks.
  - Ensure missing or blank `API_KEY` environment configuration fails closed (never accepts empty/blank keys).
- **Spring Security & CORS (`ApiSecurityConfig`)**:
  - Verify stateless session management (`SessionCreationPolicy.STATELESS`).
  - Verify CORS `ALLOW_ORIGIN` does not allow wildcard (`*`) combined with credentials.
  - Ensure security-sensitive endpoints are not accidentally whitelisted or bypassed by path traversal/trailing slash mismatches.

---

## 2. Authentication & Session Security

### 2.1 Token Verification (JWT)
- **JWT Signature**: Ensure HMAC-SHA256 (`HS256`) signature is validated against `JWT_SECRET` with constant-time verification and algorithm confusion (`alg: none` or unexpected alg) is rejected.
- **Expiration Check**: Verify `expireDate` against the current timestamp `System.currentTimeMillis()`. Tokens past their expiration must be rejected immediately.
- **Token Type Isolation**:
  - `ACCESS` tokens (15 min lifespan) must never be accepted at refresh token endpoints.
  - `REFRESH` tokens (~84 days lifespan) must never be accepted at protected resource endpoints.
- **Revocation / Block Check**: Always verify `user.isBlocked` before executing operations for a valid token payload.

### 2.2 External OAuth2 (Google Sign-In)
- **ID Token Verification (`GoogleUtilImpl`)**:
  - Verify token signature via Google's official verifier (`GoogleIdTokenVerifier`).
  - Verify `aud` claim matches `GOOGLE_AUTH_CLIENT_ID`.
  - Verify `email_verified == true` before auto-registering or logging in a user (prevent account takeover via unverified email).

### 2.3 OTP (One-Time Password) Lifecycle
- **Entropy**: Generated using cryptographically secure PRNG (`SecureRandom` via `SecureRandomUtils`).
- **Lifespan**: Strictly limited to 3 minutes (`EMAIL_OTP_EXPIRED_DURATION_MINUTES` / `CHANGE_PASSWORD_OTP_EXPIRED_DURATION_MINUTES`) both in Redis TTL and domain validation.
- **Single Use & Invalidation**: Once verified or upon issuing a new OTP, the existing Redis OTP record (`email_otp:<email>`, `change_password_otp:<email>`) must be deleted/overwritten immediately to prevent replay attacks.
- **Brute-Force & Rate Limiting**: Check whether OTP generation and verification endpoints are protected against brute-force guessing (6-digit space = 1,000,000 combinations) and email flooding.

---

## 3. Cryptographic Best Practices & Secret Management

- **Password Storage**:
  - Passwords must always be hashed with `BCryptPasswordEncoder` before persistence.
  - Never return `hashPassword` in DTOs/API responses and never log plaintext passwords, OTPs, or tokens in application logs.
  - Check password complexity/length validation (including BCrypt's 72-byte input truncation caveat).
- **AES-GCM Encryption (Email Verification & Password Reset Tokens)**:
  - Key size: 128-bit (`AES_SECRET_KEY`).
  - Nonce / IV: 96-bit (12 bytes, `AES_NOUNCE_KEY`).
  - **Nonce Reuse Hazard**: Flag reuse of a static nonce/IV with the same AES-GCM key across multiple encryptions (compromises confidentiality and authentication tag integrity; recommend random per-message 12-byte IV prepended to ciphertext).
  - GCM authentication tag validation must be enforced (prevent ciphertext tampering).
  - Expiration timestamp inside decrypted payload (e.g., 10 min for password reset) must be strictly validated.
- **Secret Hygiene**:
  - No hardcoded secrets, JWT keys, AES keys, DB/Redis/SMTP passwords, or API keys in source code or `application.properties`.

---

## 4. Authorization & Access Control (BOLA / IDOR)

- **User Isolation**: Normal users (`Role.USER`) must only access or modify their own profile data. Check endpoints accepting optional `userId` (e.g., `/api/user/get`).
- **Admin Endpoints**: Endpoints that list users, query arbitrary `userId`, block/unblock accounts, or modify privileges must explicitly check `caller.role == Role.ADMIN`.
- **Blocked State**: When `isBlocked == true`, block all actions including login, Google login, token refresh, profile retrieval, profile update, email verification, and password reset/update.
- **Account State Integrity**: Unverified accounts (`emailVerified == false`) must not bypass verification checks or overwrite existing verified accounts during re-registration.

---

## 5. Input Validation, Injection & Information Disclosure

- **Email & Input Validation**: Validate email format, input lengths, and pagination bounds (`page`, `limit`) against abuse/DoS.
- **SQL / JPA Injection**: Always use parameterized queries or Spring Data JPA repository methods. Flag raw SQL/JPQL string concatenation.
- **XSS / Template Injection (SSTI)**: Sanitize or properly escape untrusted user inputs (e.g., `displayName`, email links) rendered in Thymeleaf HTML email templates (`th:text` vs unsafe `th:utext`).
- **User Enumeration**: Check whether endpoints (`/api/user/register`, `/api/password/reset`, OTP request endpoints) leak account existence via distinct error messages or response timing.
- **Error Handling & Logging**: Ensure exceptions do not leak stack traces, database errors, tokens, or sensitive internal state in HTTP responses or logs.

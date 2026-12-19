# Testing Guide

## 1. Backend Automated Tests (Vitest + Supertest + Socket.IO Client)

Run the full backend verification pipeline (TypeScript check, production compile, and integration tests):

```bash
npm --prefix backend run typecheck
npm --prefix backend run build
npm --prefix backend test
```

### Covered Backend Scenarios
- **`backend/src/__tests__/api.security.test.ts`**:
  - User registration, login, single-use refresh token rotation, and full session-family revocation on token replay.
  - Malformed / invalid JWT rejection (`401`).
  - Cross-workspace tenant isolation (`403`) and RBAC enforcement (Guest cannot mutate tasks; Admin/Member permissions).
  - Kanban optimistic concurrency conflict handling (`409 CONFLICT`) on stale task `version`.
  - Attachment MIME validation (`400` on disallowed types like `.exe`/executables) and tenant-scoped signed URL download verification (`403` across tenants).
  - Real computed workspace analytics summary verification.
- **`backend/src/__tests__/realtime.test.ts`**:
  - Socket.IO JWT handshake authentication failure for unauthenticated clients.
  - Authenticated client room authorization (preventing unauthorized subscription to foreign workspaces) and live chat broadcast verification.

---

## 2. Android Unit & Robolectric Compose UI Tests

Run all local JVM unit tests and Robolectric UI tests without requiring an external emulator:

```bash
./gradlew :app:testDebugUnitTest
```

### Covered Android Scenarios
- **`TaskFlowValidationAndViewModelTest`**:
  - Email & password complexity rules (`Validators`).
  - `SecureTokenStore` session persistence, encryption wrapper fallback, and session clearing.
  - `AuthViewModel` validation short-circuiting and login success state transitions.
  - `TaskRepository` optimistic Kanban status update, offline `PendingSyncOpEntity` queuing on network errors, and state rollback upon `409 CONFLICT`.
- **`TaskFlowComposeUiTest`**:
  - `OnboardingScreen` multi-page slide traversal and completion callback.
  - `LoginScreen` validation error display using interactive `testTag` nodes.
  - `OfflineBanner` pending counter visibility and `EmptyStateView` primary CTA interaction.

---

## 3. Continuous Integration

GitHub Actions (`.github/workflows/ci.yml`) automatically runs both backend and Android verification suites on every push and pull request targeting `main` and `develop`.

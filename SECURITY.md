# TaskFlow Security Architecture & Threat Model

## 1. Security Assumptions & Trust Boundaries

1. **Untrusted Clients**: Android clients and any external API callers are untrusted. Every protected REST endpoint and Socket.IO room join verifies a signed JWT access token and performs server-side workspace/resource authorization.
2. **Multi-Tenant Isolation**: Every workspace-scoped resource (`Project`, `Task`, `Label`, `Attachment`, `Conversation`, `ActivityLog`) checks that the authenticated `userId` holds an active `WorkspaceMember` record in that exact `workspaceId` (preventing IDOR).
3. **Secrets & Credentials**: Secrets (`JWT_ACCESS_SECRET`, `JWT_REFRESH_SECRET`, `DATABASE_URL`, `S3_SECRET_KEY`, `FIREBASE_SERVICE_ACCOUNT_JSON`) reside exclusively in environment variables (never hardcoded or committed).

## 2. Threat Model & Mitigations

| Threat | Attack Surface | Mitigation Implemented |
| --- | --- | --- |
| **Credential Stuffing / Brute Force** | `/api/v1/auth/login`, `/forgot-password` | Argon2id password hashing (via Node `crypto` / `argon2` with fallback-free strong parameters), strict per-IP & per-account rate limiting (`express-rate-limit`), generic failure messages preventing account enumeration. |
| **Token Theft & Replay** | Refresh tokens & JWTs | Short-lived JWT access tokens (15m) + rotating opaque refresh tokens stored as SHA-256 hashes in PostgreSQL. Reuse of a rotated refresh token immediately revokes the entire token family. On Android, tokens are stored using Android Keystore AES-GCM encryption. |
| **IDOR / Cross-Tenant Data Access** | `/projects/:id`, `/tasks/:id`, `/attachments/:id`, Socket.IO rooms | Resource lookup joins `workspaceId` and verifies active `WorkspaceMember` + role permission before returning or mutating data. Socket.IO `join:*` events verify membership in DB before `socket.join()`. |
| **Privilege Escalation** | Member updating roles or deleting workspaces | Explicit RBAC permission guard (`OWNER > ADMIN > MANAGER > MEMBER > GUEST`). `GUEST` is read/comment-only; `OWNER` actions (ownership transfer, workspace delete) cannot be invoked by `ADMIN` or `MEMBER`. |
| **Concurrent Overwrite (Kanban Race)** | Simultaneous `PATCH /tasks/:taskId` | Optimistic concurrency via integer `version` column. Stale updates return `409 Conflict` with the latest server version so the client prompts/reconciles instead of silently overwriting. |
| **Malicious File Upload / Unauthorized Download** | `/api/v1/attachments` | Strict MIME allowlist + magic-byte/extension verification, 15 MB size limit, randomized UUID storage keys (no path traversal), private bucket/storage served only via short-lived HMAC-signed URLs after authorization check. |
| **Injection & XSS** | All REST bodies/queries, Prisma queries | Zod schema validation on `body`, `query`, and `params`; parameterized Prisma ORM queries; Helmet security headers; strict CORS allowlist. |
| **Sensitive Log Leakage** | Pino logger | Pino `redact` configured for `req.headers.authorization`, `*.password`, `*.token`, `*.refreshToken`, `*.secret`. |

## 3. Remaining Operational Risks & Hardening Checklist

- Terminate TLS 1.3 at the reverse proxy / load balancer (Nginx, Cloud Run, or AWS ALB) in production and set `TRUST_PROXY=true`.
- Enable PostgreSQL SSL connections (`?sslmode=require`) and Redis TLS (`rediss://`) in production.
- Configure S3 bucket public-access block (`BlockPublicAcls`, `BlockPublicPolicy`) and lifecycle policies for deleted attachments.
- Configure Android Network Security Config (`usesCleartextTraffic=false` in release builds) and certificate pinning if deploying to high-assurance enterprise environments.

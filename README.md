# TaskFlow — Enterprise Project, Task & Team Collaboration Platform

TaskFlow is a multi-workspace project execution and team collaboration platform built with a native **Kotlin + Jetpack Compose** Android client and a **Node.js + TypeScript + PostgreSQL + Redis + Socket.IO** backend.

---

## Core Capabilities

- **Multi-Workspace Isolation & RBAC**: Owners, Admins, Members, and Guests scoped strictly per workspace with signed invitation links, role management, and member removal.
- **Authentication & Security**:
  - `bcryptjs` password hashing (`cost = 12`), short-lived JWT access tokens, and rotating refresh tokens stored as SHA-256 hashes in PostgreSQL with reuse-detection family revocation.
  - Device session management (`GET /api/v1/auth/sessions`, single-session revoke, logout-all, and account deletion).
  - Helmet security headers, strict CORS allowlists, Zod request validation, rate limiting, and secret-redacting Pino logs.
- **Projects, Kanban Boards & Rich Tasks**:
  - Kanban, List, Calendar, and Overview views with optimistic UI updates and `version`-based optimistic concurrency (`409 CONFLICT` rollback).
  - Subtasks, checklists, dependencies, labels, assignees, watchers, time estimates/logs, comment threads, and emoji reactions.
- **Offline-First Sync Engine**:
  - Room local SQLite cache paired with a `PendingSyncOpEntity` mutation queue and WorkManager `SyncWorker` triggered automatically upon connectivity restoration.
- **Protected Attachments & Media**:
  - Zero-permission Android Photo Picker & Document Picker upload via multipart form-data with MIME/extension allowlists and tenant-scoped short-lived HMAC-signed download URLs (with S3/R2 or local private storage).
- **Realtime Updates & Team Chat**:
  - Project channels and direct messages backed by Socket.IO (authenticated JWT handshake, workspace/project/conversation room authorization checks, Redis pub/sub scaling adapter) plus typing indicators and read tracking.
- **Workspace Analytics & Global Search**:
  - Real PostgreSQL/Prisma aggregations for My Tasks, Active Projects, Overdue, Due Soon, status distribution, team workload, and project progress.

---

## Repository Layout

```text
.
├── app/                          # Native Android app (Kotlin, Compose, Room, WorkManager, Retrofit, Socket.IO)
├── backend/                      # Node.js + TypeScript Express/Socket.IO API, Prisma schema & migrations, Vitest suite
├── .github/workflows/ci.yml      # Automated CI pipeline for backend & Android
├── ARCHITECTURE.md               # System design, Mermaid architecture diagram, and module boundaries
├── DATABASE_DESIGN.md            # PostgreSQL ERD, Prisma model notes, and Room cache tables
├── API_DOCUMENTATION.md          # Complete /api/v1 REST and Socket.IO event contracts
├── SECURITY.md                   # Threat model, token rotation, RBAC, and storage security rules
├── DEVELOPMENT_SETUP.md          # Local PostgreSQL, Redis, backend, and Android emulator setup guide
├── DEPLOYMENT.md                 # Docker, container deployment, TLS, and production checklist
├── TESTING.md                    # Backend Vitest/Supertest & Android Robolectric test guide
└── CONTRIBUTING.md               # Coding standards, PR checks, and branch workflow
```

---

## Quick Start

1. Follow **[DEVELOPMENT_SETUP.md](./DEVELOPMENT_SETUP.md)** to boot PostgreSQL + Redis, migrate & seed the backend, and run the API on port `4000`.
2. Open the Android app in Android Studio (or build via `./gradlew :app:assembleDebug`). The default emulator API URL is `http://10.0.2.2:4000/`, configurable at runtime from the Login screen server icon or **Settings → Backend Server URL**.
3. Run the verification suites documented in **[TESTING.md](./TESTING.md)**.

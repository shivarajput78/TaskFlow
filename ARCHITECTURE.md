# TaskFlow System Architecture

## 1. Executive Overview

**TaskFlow** is an enterprise-grade, multi-tenant project, task, and team collaboration platform consisting of:

1. **Android Native Client** (`app/`): Built with Kotlin, Jetpack Compose (Material 3), Clean Architecture + MVVM, Room local cache + offline mutation queue, WorkManager background sync, Retrofit/OkHttp REST client, Socket.IO realtime client, Coil image loading, and Android Keystore-backed encrypted token storage.
2. **Backend Modular Monolith** (`backend/`): Built with Node.js, TypeScript, Express.js (`/api/v1`), Prisma ORM + PostgreSQL, Redis (cache, rate-limiting, Socket.IO adapter), Socket.IO realtime server, S3-compatible signed object storage, Pino structured logging, Zod validation, and Swagger/OpenAPI documentation.

## 2. System Architecture Diagram

```mermaid
flowchart TB
    subgraph Android["Android Client (Kotlin + Jetpack Compose)"]
        UI["Compose Screens (M3 Adaptive UI)"]
        VM["ViewModels (StateFlow / UiState)"]
        UC["Domain Use Cases & Models"]
        REPO["Repositories (Offline-First Sync)"]
        ROOM[("Room SQLite Cache & Pending Ops")]
        WM["WorkManager Sync Worker"]
        KS["Android Keystore Encrypted Token Store"]
        NET["Retrofit + OkHttp (JWT Refresh Interceptor)"]
        SIO_C["Socket.IO Android Client"]
        FCM["Firebase Cloud Messaging Service"]
    end

    subgraph Backend["TaskFlow Backend (Node.js + TypeScript Modular Monolith)"]
        GW["Express API (/api/v1) + Helmet + CORS + Rate Limiter"]
        AUTH_MW["Auth & RBAC Tenant Isolation Middleware"]
        MODS["Domain Modules\n(auth, users, workspaces, invitations,\nmembers, projects, tasks, comments,\nattachments, chat, notifications, analytics)"]
        SIO_S["Socket.IO Server (Authenticated Rooms)"]
        JOBS["Background Jobs (Due-Soon / Notification Retry)"]
        STORAGE["Storage Service (S3 Signed URLs / Local Safe Fallback)"]
    end

    subgraph Infra["Infrastructure & External Services"]
        PG[("PostgreSQL (Prisma ORM)")]
        REDIS[("Redis (Cache & Socket.IO Adapter)")]
        S3[("AWS S3 / MinIO Object Storage")]
        FCM_S["Firebase Cloud Messaging"]
        SMTP["SMTP Email Service"]
    end

    UI --> VM --> UC --> REPO
    REPO --> ROOM
    REPO --> NET
    REPO --> KS
    WM --> REPO
    UI <--> SIO_C
    FCM --> UI

    NET -->|HTTPS REST + Bearer JWT| GW
    SIO_C <-->|WSS / WebSocket + JWT| SIO_S
    GW --> AUTH_MW --> MODS
    MODS --> PG
    MODS --> REDIS
    MODS --> STORAGE
    SIO_S --> REDIS
    SIO_S --> PG
    JOBS --> PG
    JOBS --> FCM_S
    MODS --> SMTP
    STORAGE --> S3
    FCM_S -.->|Push Notifications| FCM
```

## 3. Architectural Boundaries & Module Plans

### 3.1 Backend Module Plan (`backend/src/`)

Each module follows `routes -> controller -> service -> repository` with strict separation:
- `config/`: Environment parsing via Zod, Prisma client, Redis client, S3 client, Firebase Admin initializer, Logger (Pino with redaction).
- `common/`: Typed `AppError` hierarchy, API envelope helpers, RBAC permission matrix, cursor/offset pagination helpers.
- `middleware/`: `authenticate` (JWT verification), `requireWorkspaceRole`, `requireProjectAccess`, `validateRequest` (Zod), `rateLimiter`, `errorHandler`, `requestId`.
- `modules/`:
  - `auth/`: Registration, email verification, login, rotating refresh tokens, logout, logout-all, forgot/reset password, change password, session listing, Google OAuth token verification.
  - `users/`: Profile read/update, avatar upload URL, account soft-delete.
  - `workspaces/`: Workspace CRUD, settings, ownership transfer, leave workspace.
  - `members/`: Role management (`OWNER`, `ADMIN`, `MANAGER`, `MEMBER`, `GUEST`), member removal, tenant access checks.
  - `invitations/`: Email invitations, token acceptance/rejection, pending invite revocation.
  - `projects/`: Project CRUD, archiving, cover image, status/priority, member assignment, activity timeline, progress aggregation.
  - `tasks/`: Task CRUD, multi-assignee management, labels/tags, subtasks (progress rollup), dependencies, watchers, recurring rules, duplicate, archive, bulk updates, optimistic concurrency (`version` field) for Kanban drag-and-drop.
  - `comments/`: Threaded comments, `@mentions`, edit/delete, emoji reactions, activity audit log writes.
  - `attachments/`: Signed upload/download URLs, MIME/size validation, attachment metadata for tasks/comments/projects, secure local S3-emulated fallback for local dev.
  - `chat/`: 1:1 DMs, group conversations, project channels, message persistence, edit/delete, read receipts, search, unread counts.
  - `notifications/`: Notification inbox, read/mark-all-read, notification preferences, device token registration (`FCM`), scheduled due-soon checks.
  - `analytics/`: Real-time workspace/project dashboard KPIs, status/priority distributions, team workload, overdue/upcoming counts, global search.
- `realtime/`: Socket.IO server with JWT handshake verification, room authorization (`workspace:{id}`, `project:{id}`, `conversation:{id}`, `user:{id}`), Redis adapter support, presence tracking, typing indicators.

### 3.2 Android Module Plan (`app/src/main/java/com/example/`)

Organized cleanly by `core/` and `feature/` layers under `com.example`:
- `core/common/`: `AppResult`, `DispatcherProvider`, date/time formatters, validators, network status monitor.
- `core/security/`: `SecureTokenStore` using Android Keystore AES-GCM encryption over `SharedPreferences` (storing access token, refresh token, active workspace ID, server base URL).
- `core/network/`: Retrofit API services, `AuthInterceptor`, `TokenRefreshAuthenticator` (synchronized single-flight refresh with retry cap), `SocketManager` (Socket.IO lifecycle + reconnect + room subscriptions), `NetworkConfig`.
- `core/database/`: Room `TaskFlowDatabase` caching workspaces, projects, tasks, subtasks, comments, conversations, messages, notifications, and `PendingSyncOperationEntity` for offline mutations.
- `core/sync/`: `SyncWorker` (WorkManager) + `SyncCoordinator` that flushes pending offline mutations when connectivity returns and handles version conflicts explicitly.
- `core/designsystem/`: Material 3 theme (`Color.kt`, `Type.kt`, `Shape.kt`, `Theme.kt`), bundled Google Fonts (`Plus Jakarta Sans`, `Inter`, `JetBrains Mono`), reusable buttons, text fields, status/priority chips, metric cards, empty/loading/error states, confirmation dialogs.
- `core/navigation/`: Type-safe `@Serializable` Navigation Compose routes + adaptive navigation shell (NavigationBar on Compact, NavigationRail on Medium/Expanded).
- `domain/`: Pure Kotlin domain models, repository interfaces, and business use cases.
- `data/`: Repository implementations coordinating Remote API + Room local cache + Pending Sync Queue.
- `feature/`:
  - `splash/` & `onboarding/`
  - `auth/` (Login, Register, Forgot Password, Email Verification)
  - `dashboard/` (My tasks, KPIs, status & priority charts, active projects, recent activity)
  - `workspace/` (Workspace switcher, creation, members, invitations, settings)
  - `project/` (Project list, create/edit project, project details with tabs: List, Kanban Board, Calendar, Overview)
  - `task/` (Create/edit task, task details, subtasks, dependencies, watchers, comments & reactions, attachments)
  - `chat/` (Channels & DMs list, conversation screen with typing/read receipts)
  - `notifications/` (Notification inbox + preferences)
  - `search/` (Global search across tasks, projects, members, messages)
  - `profile/` & `settings/` (Profile edit, password change, sessions, theme & server connection settings, file attachment viewer)

## 4. Missing Credentials & External Dependencies

All external integrations are implemented with clean environment-variable configuration and graceful behavior when credentials are omitted in local development:
- **PostgreSQL & Redis**: Provided out-of-the-box via `docker-compose.yml` for local development; configured via `DATABASE_URL` and `REDIS_URL`.
- **AWS S3 / MinIO**: Configured via `S3_ENDPOINT`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_REGION`. Local Docker Compose includes MinIO, and backend supports a signed-token local disk fallback when S3 env vars are absent.
- **Firebase Cloud Messaging (FCM)**: Configured via `FIREBASE_SERVICE_ACCOUNT_JSON` (or `GOOGLE_APPLICATION_CREDENTIALS`) on the backend and `app/google-services.json` on Android. Push dispatch skips cleanly with structured warning logs when unconfigured while preserving full in-app notifications and Socket.IO realtime alerts.
- **SMTP Email**: Configured via `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASS`, `SMTP_FROM`. Logs verification/reset links safely in `development` mode if SMTP is not configured.
- **Google OAuth**: Configured via `GOOGLE_CLIENT_ID` (backend verification of Google ID tokens).

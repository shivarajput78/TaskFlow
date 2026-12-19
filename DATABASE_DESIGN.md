# TaskFlow Database Design

## 1. Overview

TaskFlow uses **PostgreSQL** managed via **Prisma ORM**. All tenant-owned records are anchored to `Workspace` directly or transitively via `Project` / `Task` / `Conversation`, ensuring strict workspace-level tenant isolation.

## 2. Entity-Relationship Overview

```mermaid
erDiagram
    User ||--o{ RefreshToken : owns
    User ||--o{ DeviceToken : registers
    User ||--o{ WorkspaceMember : joins
    User ||--o{ Notification : receives
    User ||--o| NotificationPreference : configures

    Workspace ||--o{ WorkspaceMember : has
    Workspace ||--o{ WorkspaceInvitation : issues
    Workspace ||--o{ Project : contains
    Workspace ||--o{ Label : defines
    Workspace ||--o{ Conversation : hosts
    Workspace ||--o{ ActivityLog : records
    Workspace ||--o{ AuditLog : tracks

    Project ||--o{ ProjectMember : assigns
    Project ||--o{ Task : contains
    Project ||--o{ Attachment : stores

    Task ||--o{ Task : "subtasks (parentTaskId)"
    Task ||--o{ TaskAssignee : assigned_to
    Task ||--o{ TaskLabel : tagged_with
    Task ||--o{ TaskDependency : depends_on
    Task ||--o{ TaskWatcher : watched_by
    Task ||--o{ TaskComment : discusses
    Task ||--o{ Attachment : attaches

    TaskComment ||--o{ TaskComment : "replies (parentCommentId)"
    TaskComment ||--o{ CommentReaction : reacts
    TaskComment ||--o{ Attachment : attaches

    Conversation ||--o{ ConversationMember : includes
    Conversation ||--o{ Message : contains
    Message ||--o{ MessageReadReceipt : read_by
    Message ||--o{ Attachment : attaches
```

## 3. Core Entities & Constraints

| Model | Key Fields & Constraints | Purpose |
| --- | --- | --- |
| `User` | `id (uuid)`, `email (unique)`, `passwordHash`, `fullName`, `avatarUrl`, `emailVerified`, `deletedAt` | Core user identity; supports soft delete. |
| `RefreshToken` | `id`, `userId`, `tokenHash (unique)`, `familyId`, `deviceName`, `ipAddress`, `expiresAt`, `revokedAt` | Rotating refresh token family tracking to detect reuse/theft. |
| `DeviceToken` | `id`, `userId`, `token (unique)`, `platform`, `lastSeenAt` | FCM push notification tokens per device. |
| `Workspace` | `id`, `name`, `slug (unique)`, `description`, `ownerId`, `settingsJson`, `deletedAt` | Multi-tenant workspace boundary. |
| `WorkspaceMember` | `id`, `workspaceId`, `userId`, `role (OWNER/ADMIN/MANAGER/MEMBER/GUEST)`, `@@unique([workspaceId, userId])` | Tenant membership & RBAC role. |
| `WorkspaceInvitation` | `id`, `workspaceId`, `email`, `role`, `tokenHash (unique)`, `status`, `expiresAt`, `@@unique([workspaceId, email, status])` | Email invitation workflow with hashed tokens. |
| `Project` | `id`, `workspaceId`, `ownerId`, `name`, `description`, `colorHex`, `icon`, `coverUrl`, `status`, `priority`, `startDate`, `endDate`, `archivedAt` | Project container with status & schedule. |
| `ProjectMember` | `id`, `projectId`, `userId`, `role`, `@@unique([projectId, userId])` | Project-level membership. |
| `Task` | `id`, `workspaceId`, `projectId`, `parentTaskId`, `creatorId`, `title`, `description`, `status`, `priority`, `position`, `version`, `startDate`, `dueDate`, `estimatedMinutes`, `actualMinutes`, `recurrenceRule`, `archivedAt` | Core work item; `version` enables optimistic concurrency on Kanban moves; `parentTaskId` supports subtasks. |
| `TaskAssignee` | `taskId`, `userId`, `@@unique([taskId, userId])` | Multi-assignee mapping. |
| `Label` & `TaskLabel` | `Label: @@unique([workspaceId, name])`; `TaskLabel: @@unique([taskId, labelId])` | Workspace-scoped color labels. |
| `TaskDependency` | `taskId`, `dependsOnTaskId`, `@@unique([taskId, dependsOnTaskId])` | Blocking dependency graph. |
| `TaskWatcher` | `taskId`, `userId`, `@@unique([taskId, userId])` | Notification watchers. |
| `TaskComment` | `id`, `taskId`, `authorId`, `parentCommentId`, `body`, `editedAt`, `deletedAt` | Threaded comments with `@mentions`. |
| `CommentReaction` | `commentId`, `userId`, `emoji`, `@@unique([commentId, userId, emoji])` | Deduplicated emoji reactions. |
| `Attachment` | `id`, `workspaceId`, `uploaderId`, `projectId?`, `taskId?`, `commentId?`, `messageId?`, `fileName`, `mimeType`, `sizeBytes`, `storageKey` | Private object storage metadata with polymorphic parent links. |
| `ActivityLog` | `id`, `workspaceId`, `projectId?`, `taskId?`, `actorId`, `action`, `metadataJson`, `createdAt` | User-visible activity timeline. |
| `AuditLog` | `id`, `workspaceId?`, `actorId?`, `event`, `targetType`, `targetId`, `ipAddress`, `metadataJson`, `createdAt` | Security & compliance audit trail. |
| `Conversation` | `id`, `workspaceId`, `projectId?`, `type (DIRECT/GROUP/CHANNEL)`, `name` | Team chat channels, groups, and 1:1 DMs. |
| `ConversationMember` | `conversationId`, `userId`, `lastReadAt`, `@@unique([conversationId, userId])` | Membership & unread cursor. |
| `Message` | `id`, `conversationId`, `senderId`, `body`, `editedAt`, `deletedAt`, `createdAt` | Persistent chat messages. |
| `MessageReadReceipt` | `messageId`, `userId`, `readAt`, `@@unique([messageId, userId])` | Per-user read receipts. |
| `Notification` | `id`, `userId`, `workspaceId?`, `type`, `title`, `body`, `entityType`, `entityId`, `isRead`, `createdAt` | In-app notification inbox. |
| `NotificationPreference` | `userId (unique)`, `pushEnabled`, `emailEnabled`, `taskAssigned`, `mentions`, `comments`, `dueSoon`, `chatMessages` | Per-user notification settings. |

## 4. Indexing, Pagination & Transactions

- **Indexes**: Composite indexes on `(workspaceId, status)`, `(projectId, status, position)`, `(taskId, createdAt)`, `(conversationId, createdAt)`, `(userId, isRead, createdAt)`, and `(email)` for fast lookups without N+1 scans.
- **Cursor Pagination**: Used for `messages`, `activityLogs`, `notifications`, and `tasks` (with `cursor` + `limit`), preventing offset drift on live feeds.
- **Transactions**: Used for workspace creation (workspace + owner membership + default `#general` channel), task creation/duplication (task + assignees + labels + activity log), refresh token rotation (revoke old + issue new atomically), and ownership transfer.
- **Cascading**: Deleting a `Project` cascades to `Task` and `Attachment` metadata; deleting a `User` anonymizes/soft-deletes user references while preserving workspace audit integrity.

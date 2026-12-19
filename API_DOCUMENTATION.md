# TaskFlow API Documentation (`/api/v1`)

## 1. Conventions

- **Base URL**: `/api/v1`
- **Success Envelope**:
  ```json
  {
    "success": true,
    "data": { },
    "meta": { "nextCursor": "...", "total": 42 }
  }
  ```
- **Error Envelope**:
  ```json
  {
    "success": false,
    "error": {
      "code": "FORBIDDEN",
      "message": "You do not have permission to perform this action.",
      "requestId": "req_01J..."
    }
  }
  ```
- **Swagger / OpenAPI**: Served interactively at `/api/docs` and JSON spec at `/api/docs.json`.

## 2. Endpoint Modules

### Auth (`/api/v1/auth`)
- `POST /register` — Register account, send email verification token, issue session tokens.
- `POST /login` — Verify credentials (rate-limited), issue JWT access + rotating refresh token.
- `POST /google` — Verify Google ID token and issue TaskFlow session tokens.
- `POST /verify-email` — Confirm email verification token.
- `POST /forgot-password` — Request time-limited password reset token.
- `POST /reset-password` — Reset password and revoke existing refresh tokens.
- `POST /refresh` — Rotate refresh token (detects token reuse and revokes token family).
- `POST /logout` — Revoke current session refresh token.
- `POST /logout-all` — Revoke all active refresh tokens for authenticated user.
- `GET /sessions` — List active sessions for authenticated user.
- `DELETE /sessions/:sessionId` — Revoke a specific session.
- `POST /change-password` — Verify current password, update hash, rotate sessions.

### Users (`/api/v1/users`)
- `GET /me` — Current user profile + notification preferences.
- `PATCH /me` — Update display name, job title, timezone, avatarUrl.
- `DELETE /me` — Soft-delete account and revoke sessions.

### Workspaces, Members & Invitations (`/api/v1/workspaces`)
- `GET /` — List workspaces where user is an active member.
- `POST /` — Create workspace (assigns caller as `OWNER` and creates default channel).
- `GET /:workspaceId` — Get workspace details & caller's effective role.
- `PATCH /:workspaceId` — Update workspace name/description/settings (`OWNER`, `ADMIN`).
- `DELETE /:workspaceId` — Delete workspace (`OWNER`).
- `POST /:workspaceId/leave` — Leave workspace (prevented if sole `OWNER`).
- `POST /:workspaceId/transfer-ownership` — Atomically transfer `OWNER` role (`OWNER`).
- `GET /:workspaceId/members` — List workspace members + presence status.
- `PATCH /:workspaceId/members/:userId` — Update member role (`OWNER`, `ADMIN`).
- `DELETE /:workspaceId/members/:userId` — Remove member (`OWNER`, `ADMIN`).
- `GET /:workspaceId/invitations` — List pending invitations (`OWNER`, `ADMIN`, `MANAGER`).
- `POST /:workspaceId/invitations` — Send email invitation (`OWNER`, `ADMIN`, `MANAGER`).
- `DELETE /:workspaceId/invitations/:invitationId` — Revoke invitation (`OWNER`, `ADMIN`).
- `GET /invitations/mine` — List pending invitations for authenticated user's email.
- `POST /invitations/:token/accept` — Accept workspace invitation.
- `POST /invitations/:token/reject` — Reject workspace invitation.

### Projects (`/api/v1/workspaces/:workspaceId/projects` & `/api/v1/projects`)
- `GET /workspaces/:workspaceId/projects` — List projects with filter/search/status and progress summary.
- `POST /workspaces/:workspaceId/projects` — Create project (`OWNER`, `ADMIN`, `MANAGER`).
- `GET /projects/:projectId` — Project detail, members, task counts, progress %.
- `PATCH /projects/:projectId` — Update project metadata, status, priority, dates, cover.
- `DELETE /projects/:projectId` — Soft-delete/archive project (`OWNER`, `ADMIN`, `MANAGER`).
- `GET /projects/:projectId/activity` — Cursor-paginated project activity timeline.
- `POST /projects/:projectId/members` — Add/update project member.
- `DELETE /projects/:projectId/members/:userId` — Remove project member.

### Tasks (`/api/v1/projects/:projectId/tasks` & `/api/v1/tasks`)
- `GET /projects/:projectId/tasks` — Filter (`status`, `priority`, `assigneeId`, `labelId`, `search`, `archived`), sort, paginate.
- `POST /projects/:projectId/tasks` — Create task (with assignees, labels, due date, subtasks).
- `PATCH /projects/:projectId/tasks/bulk` — Bulk update status/priority/assignee/archive.
- `GET /tasks/:taskId` — Full task detail (subtasks, dependencies, watchers, assignees, labels, attachments, comments).
- `PATCH /tasks/:taskId` — Update task fields / Kanban column move with optimistic `version` check (`409 Conflict` on stale version).
- `DELETE /tasks/:taskId` — Delete task.
- `POST /tasks/:taskId/duplicate` — Duplicate task + subtasks.
- `POST /tasks/:taskId/assignees` / `DELETE /tasks/:taskId/assignees/:userId`
- `POST /tasks/:taskId/subtasks` / `PATCH /tasks/:taskId/subtasks/:subtaskId`
- `POST /tasks/:taskId/dependencies` / `DELETE /tasks/:taskId/dependencies/:dependsOnTaskId`
- `POST /tasks/:taskId/watchers` / `DELETE /tasks/:taskId/watchers/:userId`
- `GET /tasks/:taskId/comments` / `POST /tasks/:taskId/comments`
- `PATCH /comments/:commentId` / `DELETE /comments/:commentId`
- `POST /comments/:commentId/reactions`

### Attachments (`/api/v1/attachments`)
- `POST /upload` — Multipart upload (validated MIME & size limit <= 15 MB) linked to workspace/project/task/comment/message.
- `GET /:attachmentId/download-url` — Returns short-lived signed download URL after verifying workspace membership.
- `GET /signed/:token` — Serves private object if signed HMAC token is valid & unexpired.
- `DELETE /:attachmentId` — Delete attachment (`uploader`, `ADMIN`, `OWNER`).

### Chat (`/api/v1/workspaces/:workspaceId/conversations` & `/api/v1/conversations`)
- `GET /workspaces/:workspaceId/conversations` — List user's DMs, groups, and channels with unread counts.
- `POST /workspaces/:workspaceId/conversations` — Create DM, group, or project channel.
- `GET /conversations/:conversationId/messages` — Cursor-paginated messages & read receipts.
- `POST /conversations/:conversationId/messages` — Send message (persists to DB + emits Socket.IO event).
- `PATCH /messages/:messageId` / `DELETE /messages/:messageId`
- `POST /conversations/:conversationId/read` — Update read receipts & unread cursor.

### Notifications, Analytics & Global Search
- `GET /notifications` — Cursor-paginated user notifications + unread count.
- `PATCH /notifications/:notificationId/read` / `POST /notifications/read-all`
- `GET /notifications/preferences` / `PATCH /notifications/preferences`
- `POST /notifications/devices` / `DELETE /notifications/devices` — Register/unregister FCM device token.
- `GET /workspaces/:workspaceId/analytics` — Dashboard KPIs (my tasks, upcoming, overdue, completed, status/priority distribution, team workload, project progress).
- `GET /workspaces/:workspaceId/search?q=...` — Unified search across projects, tasks, members, and messages.

## 3. Realtime Socket.IO Contract

- **Handshake**: `auth: { token: "<JWT>" }` verified before connection succeeds.
- **Rooms**:
  - `user:{userId}` (auto-joined)
  - `workspace:{workspaceId}` (verified membership before join)
  - `project:{projectId}` (verified project/workspace membership before join)
  - `conversation:{conversationId}` (verified conversation membership before join)
- **Server-to-Client Events**:
  - `task:created`, `task:updated`, `task:deleted`, `task:moved`
  - `comment:created`, `comment:updated`, `comment:deleted`
  - `project:updated`
  - `chat:message`, `chat:message_updated`, `chat:message_deleted`, `chat:typing`, `chat:read`
  - `presence:update`, `notification:new`

import { WorkspaceRoleType } from '../common/rbac';

export type ProjectStatusType = 'PLANNING' | 'ACTIVE' | 'ON_HOLD' | 'COMPLETED' | 'ARCHIVED';
export type PriorityType = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';
export type TaskStatusType = 'BACKLOG' | 'TODO' | 'IN_PROGRESS' | 'IN_REVIEW' | 'BLOCKED' | 'DONE';
export type InvitationStatusType = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'REVOKED' | 'EXPIRED';
export type ConversationTypeValue = 'DIRECT' | 'GROUP' | 'CHANNEL';
export type NotificationTypeValue =
  | 'TASK_ASSIGNED'
  | 'TASK_DUE_SOON'
  | 'TASK_OVERDUE'
  | 'MENTION'
  | 'COMMENT_RECEIVED'
  | 'PROJECT_INVITATION'
  | 'WORKSPACE_INVITATION'
  | 'TASK_STATUS_CHANGED'
  | 'TASK_COMPLETED'
  | 'NEW_CHAT_MESSAGE';

export interface UserRecord {
  id: string;
  email: string;
  passwordHash: string | null;
  fullName: string;
  jobTitle: string | null;
  timezone: string;
  avatarUrl: string | null;
  googleSub: string | null;
  emailVerified: boolean;
  createdAt: Date;
  updatedAt: Date;
  deletedAt: Date | null;
}

export interface RefreshTokenRecord {
  id: string;
  userId: string;
  tokenHash: string;
  familyId: string;
  deviceName: string;
  ipAddress: string | null;
  expiresAt: Date;
  revokedAt: Date | null;
  createdAt: Date;
}

export interface EmailActionTokenRecord {
  id: string;
  userId: string;
  type: 'VERIFY_EMAIL' | 'RESET_PASSWORD';
  tokenHash: string;
  expiresAt: Date;
  usedAt: Date | null;
  createdAt: Date;
}

export interface DeviceTokenRecord {
  id: string;
  userId: string;
  token: string;
  platform: string;
  lastSeenAt: Date;
  createdAt: Date;
}

export interface WorkspaceRecord {
  id: string;
  name: string;
  slug: string;
  description: string | null;
  ownerId: string;
  settingsJson: Record<string, unknown>;
  createdAt: Date;
  updatedAt: Date;
  deletedAt: Date | null;
}

export interface WorkspaceMemberRecord {
  id: string;
  workspaceId: string;
  userId: string;
  role: WorkspaceRoleType;
  joinedAt: Date;
  updatedAt: Date;
}

export interface WorkspaceInvitationRecord {
  id: string;
  workspaceId: string;
  email: string;
  role: WorkspaceRoleType;
  invitedById: string;
  tokenHash: string;
  status: InvitationStatusType;
  expiresAt: Date;
  createdAt: Date;
  respondedAt: Date | null;
}

export interface ProjectRecord {
  id: string;
  workspaceId: string;
  ownerId: string;
  name: string;
  description: string | null;
  colorHex: string;
  icon: string;
  coverUrl: string | null;
  status: ProjectStatusType;
  priority: PriorityType;
  startDate: Date | null;
  endDate: Date | null;
  archivedAt: Date | null;
  createdAt: Date;
  updatedAt: Date;
}

export interface ProjectMemberRecord {
  id: string;
  projectId: string;
  userId: string;
  role: WorkspaceRoleType;
  addedAt: Date;
}

export interface TaskRecord {
  id: string;
  workspaceId: string;
  projectId: string;
  parentTaskId: string | null;
  creatorId: string;
  title: string;
  description: string | null;
  status: TaskStatusType;
  priority: PriorityType;
  position: number;
  version: number;
  startDate: Date | null;
  dueDate: Date | null;
  completedAt: Date | null;
  estimatedMinutes: number | null;
  actualMinutes: number;
  recurrenceRule: string | null;
  archivedAt: Date | null;
  createdAt: Date;
  updatedAt: Date;
}

export interface LabelRecord {
  id: string;
  workspaceId: string;
  name: string;
  colorHex: string;
  createdAt: Date;
}

export interface TaskCommentRecord {
  id: string;
  taskId: string;
  authorId: string;
  parentCommentId: string | null;
  body: string;
  mentions: string[];
  editedAt: Date | null;
  deletedAt: Date | null;
  createdAt: Date;
}

export interface CommentReactionRecord {
  id: string;
  commentId: string;
  userId: string;
  emoji: string;
  createdAt: Date;
}

export interface AttachmentRecord {
  id: string;
  workspaceId: string;
  uploaderId: string;
  projectId: string | null;
  taskId: string | null;
  commentId: string | null;
  messageId: string | null;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  storageKey: string;
  createdAt: Date;
}

export interface ActivityLogRecord {
  id: string;
  workspaceId: string;
  projectId: string | null;
  taskId: string | null;
  actorId: string;
  action: string;
  metadataJson: Record<string, unknown>;
  createdAt: Date;
}

export interface AuditLogRecord {
  id: string;
  workspaceId: string | null;
  actorId: string | null;
  event: string;
  targetType: string;
  targetId: string;
  ipAddress: string | null;
  metadataJson: Record<string, unknown>;
  createdAt: Date;
}

export interface ConversationRecord {
  id: string;
  workspaceId: string;
  projectId: string | null;
  type: ConversationTypeValue;
  name: string | null;
  createdAt: Date;
  updatedAt: Date;
}

export interface ConversationMemberRecord {
  id: string;
  conversationId: string;
  userId: string;
  lastReadAt: Date | null;
  joinedAt: Date;
}

export interface MessageRecord {
  id: string;
  conversationId: string;
  senderId: string;
  body: string;
  editedAt: Date | null;
  deletedAt: Date | null;
  createdAt: Date;
}

export interface NotificationRecord {
  id: string;
  userId: string;
  workspaceId: string | null;
  type: NotificationTypeValue;
  title: string;
  body: string;
  entityType: string | null;
  entityId: string | null;
  isRead: boolean;
  createdAt: Date;
}

export interface NotificationPreferenceRecord {
  id: string;
  userId: string;
  pushEnabled: boolean;
  emailEnabled: boolean;
  taskAssigned: boolean;
  mentions: boolean;
  comments: boolean;
  dueSoon: boolean;
  chatMessages: boolean;
}

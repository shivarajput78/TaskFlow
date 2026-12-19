import { WorkspaceRoleType } from '../common/rbac';
import {
  ActivityLogRecord,
  AttachmentRecord,
  AuditLogRecord,
  CommentReactionRecord,
  ConversationMemberRecord,
  ConversationRecord,
  ConversationTypeValue,
  DeviceTokenRecord,
  EmailActionTokenRecord,
  InvitationStatusType,
  LabelRecord,
  MessageRecord,
  NotificationPreferenceRecord,
  NotificationRecord,
  NotificationTypeValue,
  PriorityType,
  ProjectMemberRecord,
  ProjectRecord,
  ProjectStatusType,
  RefreshTokenRecord,
  TaskCommentRecord,
  TaskRecord,
  TaskStatusType,
  UserRecord,
  WorkspaceInvitationRecord,
  WorkspaceMemberRecord,
  WorkspaceRecord,
} from './types';

export interface TaskFilterOptions {
  status?: TaskStatusType;
  priority?: PriorityType;
  assigneeId?: string;
  labelId?: string;
  search?: string;
  includeArchived?: boolean;
  sortBy?: 'createdAt' | 'dueDate' | 'priority' | 'position';
  sortOrder?: 'asc' | 'desc';
  cursor?: string;
  limit?: number;
}

export interface TaskWithRelations extends TaskRecord {
  assigneeIds: string[];
  labelIds: string[];
  watcherIds: string[];
  dependsOnTaskIds: string[];
  subtaskCount: number;
  completedSubtaskCount: number;
}

export interface TaskFlowStore {
  // Users
  findUserById(id: string): Promise<UserRecord | null>;
  findUserByEmail(email: string): Promise<UserRecord | null>;
  createUser(input: {
    email: string;
    passwordHash: string | null;
    fullName: string;
    jobTitle?: string | null;
    googleSub?: string | null;
    emailVerified?: boolean;
  }): Promise<UserRecord>;
  updateUser(
    id: string,
    patch: Partial<Pick<UserRecord, 'fullName' | 'jobTitle' | 'timezone' | 'avatarUrl' | 'passwordHash' | 'emailVerified' | 'deletedAt'>>,
  ): Promise<UserRecord>;

  // Tokens & Devices
  createRefreshToken(input: Omit<RefreshTokenRecord, 'id' | 'createdAt' | 'revokedAt'>): Promise<RefreshTokenRecord>;
  findRefreshTokenByHash(tokenHash: string): Promise<RefreshTokenRecord | null>;
  listActiveRefreshTokens(userId: string): Promise<RefreshTokenRecord[]>;
  revokeRefreshToken(id: string): Promise<void>;
  revokeRefreshTokenFamily(familyId: string): Promise<void>;
  revokeAllUserRefreshTokens(userId: string): Promise<void>;

  createEmailActionToken(input: Omit<EmailActionTokenRecord, 'id' | 'createdAt' | 'usedAt'>): Promise<EmailActionTokenRecord>;
  findEmailActionTokenByHash(tokenHash: string): Promise<EmailActionTokenRecord | null>;
  markEmailActionTokenUsed(id: string): Promise<void>;

  upsertDeviceToken(userId: string, token: string, platform: string): Promise<DeviceTokenRecord>;
  deleteDeviceToken(userId: string, token: string): Promise<void>;
  listUserDeviceTokens(userId: string): Promise<DeviceTokenRecord[]>;

  // Workspaces & Members
  createWorkspace(input: { name: string; slug: string; description?: string | null; ownerId: string }): Promise<WorkspaceRecord>;
  findWorkspaceById(id: string): Promise<WorkspaceRecord | null>;
  findWorkspaceBySlug(slug: string): Promise<WorkspaceRecord | null>;
  listUserWorkspaces(userId: string): Promise<Array<{ workspace: WorkspaceRecord; role: WorkspaceRoleType }>>;
  updateWorkspace(
    id: string,
    patch: Partial<Pick<WorkspaceRecord, 'name' | 'description' | 'settingsJson' | 'ownerId' | 'deletedAt'>>,
  ): Promise<WorkspaceRecord>;

  findWorkspaceMember(workspaceId: string, userId: string): Promise<WorkspaceMemberRecord | null>;
  listWorkspaceMembers(workspaceId: string): Promise<Array<WorkspaceMemberRecord & { user: UserRecord }>>;
  upsertWorkspaceMember(workspaceId: string, userId: string, role: WorkspaceRoleType): Promise<WorkspaceMemberRecord>;
  removeWorkspaceMember(workspaceId: string, userId: string): Promise<void>;

  // Invitations
  createInvitation(input: {
    workspaceId: string;
    email: string;
    role: WorkspaceRoleType;
    invitedById: string;
    tokenHash: string;
    expiresAt: Date;
  }): Promise<WorkspaceInvitationRecord>;
  findInvitationById(id: string): Promise<WorkspaceInvitationRecord | null>;
  findInvitationByTokenHash(tokenHash: string): Promise<WorkspaceInvitationRecord | null>;
  listWorkspaceInvitations(workspaceId: string): Promise<WorkspaceInvitationRecord[]>;
  listUserPendingInvitations(email: string): Promise<Array<WorkspaceInvitationRecord & { workspaceName: string }>>;
  updateInvitationStatus(id: string, status: InvitationStatusType): Promise<WorkspaceInvitationRecord>;

  // Projects
  createProject(input: {
    workspaceId: string;
    ownerId: string;
    name: string;
    description?: string | null;
    colorHex?: string;
    icon?: string;
    coverUrl?: string | null;
    status?: ProjectStatusType;
    priority?: PriorityType;
    startDate?: Date | null;
    endDate?: Date | null;
  }): Promise<ProjectRecord>;
  findProjectById(id: string): Promise<ProjectRecord | null>;
  listWorkspaceProjects(workspaceId: string, includeArchived?: boolean): Promise<ProjectRecord[]>;
  updateProject(
    id: string,
    patch: Partial<Omit<ProjectRecord, 'id' | 'workspaceId' | 'ownerId' | 'createdAt' | 'updatedAt'>>,
  ): Promise<ProjectRecord>;
  deleteProject(id: string): Promise<void>;
  listProjectMembers(projectId: string): Promise<Array<ProjectMemberRecord & { user: UserRecord }>>;
  upsertProjectMember(projectId: string, userId: string, role: WorkspaceRoleType): Promise<ProjectMemberRecord>;
  removeProjectMember(projectId: string, userId: string): Promise<void>;

  // Labels
  listWorkspaceLabels(workspaceId: string): Promise<LabelRecord[]>;
  createLabel(workspaceId: string, name: string, colorHex: string): Promise<LabelRecord>;

  // Tasks
  createTask(input: {
    workspaceId: string;
    projectId: string;
    parentTaskId?: string | null;
    creatorId: string;
    title: string;
    description?: string | null;
    status?: TaskStatusType;
    priority?: PriorityType;
    position?: number;
    startDate?: Date | null;
    dueDate?: Date | null;
    estimatedMinutes?: number | null;
    recurrenceRule?: string | null;
    assigneeIds?: string[];
    labelIds?: string[];
  }): Promise<TaskWithRelations>;
  findTaskById(id: string): Promise<TaskWithRelations | null>;
  listProjectTasks(projectId: string, filters: TaskFilterOptions): Promise<{ items: TaskWithRelations[]; nextCursor: string | null }>;
  listWorkspaceTasks(workspaceId: string, filters: TaskFilterOptions): Promise<{ items: TaskWithRelations[]; nextCursor: string | null }>;
  listSubtasks(parentTaskId: string): Promise<TaskWithRelations[]>;
  updateTaskWithVersion(
    id: string,
    expectedVersion: number | undefined,
    patch: Partial<Omit<TaskRecord, 'id' | 'workspaceId' | 'projectId' | 'creatorId' | 'createdAt' | 'updatedAt' | 'version'>>,
  ): Promise<{ conflict: false; task: TaskWithRelations } | { conflict: true; latest: TaskWithRelations }>;
  deleteTask(id: string): Promise<void>;
  setTaskAssignees(taskId: string, userIds: string[]): Promise<void>;
  addTaskAssignee(taskId: string, userId: string): Promise<void>;
  removeTaskAssignee(taskId: string, userId: string): Promise<void>;
  addTaskDependency(taskId: string, dependsOnTaskId: string): Promise<void>;
  removeTaskDependency(taskId: string, dependsOnTaskId: string): Promise<void>;
  addTaskWatcher(taskId: string, userId: string): Promise<void>;
  removeTaskWatcher(taskId: string, userId: string): Promise<void>;
  setTaskLabels(taskId: string, labelIds: string[]): Promise<void>;

  // Comments & Reactions
  createComment(input: {
    taskId: string;
    authorId: string;
    parentCommentId?: string | null;
    body: string;
    mentions?: string[];
  }): Promise<TaskCommentRecord>;
  findCommentById(id: string): Promise<TaskCommentRecord | null>;
  listTaskComments(taskId: string): Promise<Array<TaskCommentRecord & { author: UserRecord; reactions: CommentReactionRecord[] }>>;
  updateComment(id: string, body: string, mentions: string[]): Promise<TaskCommentRecord>;
  softDeleteComment(id: string): Promise<void>;
  toggleCommentReaction(commentId: string, userId: string, emoji: string): Promise<{ added: boolean }>;

  // Attachments
  createAttachment(input: Omit<AttachmentRecord, 'id' | 'createdAt'>): Promise<AttachmentRecord>;
  findAttachmentById(id: string): Promise<AttachmentRecord | null>;
  findAttachmentByStorageKey(storageKey: string): Promise<AttachmentRecord | null>;
  listAttachments(filter: { workspaceId: string; projectId?: string; taskId?: string; commentId?: string; messageId?: string }): Promise<AttachmentRecord[]>;
  deleteAttachment(id: string): Promise<void>;

  // Activity & Audit
  createActivityLog(input: Omit<ActivityLogRecord, 'id' | 'createdAt'>): Promise<ActivityLogRecord>;
  listActivityLogs(filter: { workspaceId: string; projectId?: string; taskId?: string; cursor?: string; limit?: number }): Promise<{ items: Array<ActivityLogRecord & { actor: UserRecord }>; nextCursor: string | null }>;
  createAuditLog(input: Omit<AuditLogRecord, 'id' | 'createdAt'>): Promise<AuditLogRecord>;

  // Chat
  createConversation(input: {
    workspaceId: string;
    projectId?: string | null;
    type: ConversationTypeValue;
    name?: string | null;
    memberIds: string[];
  }): Promise<ConversationRecord>;
  findConversationById(id: string): Promise<ConversationRecord | null>;
  findConversationMember(conversationId: string, userId: string): Promise<ConversationMemberRecord | null>;
  listUserConversations(workspaceId: string, userId: string): Promise<Array<ConversationRecord & { unreadCount: number; memberIds: string[]; lastMessage: MessageRecord | null }>>;
  createMessage(input: { conversationId: string; senderId: string; body: string }): Promise<MessageRecord & { sender: UserRecord }>;
  findMessageById(id: string): Promise<MessageRecord | null>;
  listConversationMessages(conversationId: string, cursor?: string, limit?: number): Promise<{ items: Array<MessageRecord & { sender: UserRecord }>; nextCursor: string | null }>;
  updateMessage(id: string, body: string): Promise<MessageRecord>;
  softDeleteMessage(id: string): Promise<void>;
  markConversationRead(conversationId: string, userId: string): Promise<void>;

  // Notifications
  createNotification(input: Omit<NotificationRecord, 'id' | 'createdAt' | 'isRead'>): Promise<NotificationRecord>;
  listUserNotifications(userId: string, cursor?: string, limit?: number): Promise<{ items: NotificationRecord[]; unreadCount: number; nextCursor: string | null }>;
  markNotificationRead(id: string, userId: string): Promise<NotificationRecord | null>;
  markAllNotificationsRead(userId: string): Promise<void>;
  getNotificationPreference(userId: string): Promise<NotificationPreferenceRecord>;
  updateNotificationPreference(userId: string, patch: Partial<Omit<NotificationPreferenceRecord, 'id' | 'userId'>>): Promise<NotificationPreferenceRecord>;
}

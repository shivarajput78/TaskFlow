import { v4 as uuidv4 } from 'uuid';
import { WorkspaceRoleType } from '../common/rbac';
import { TaskFilterOptions, TaskFlowStore, TaskWithRelations } from './store';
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

export class InMemoryTaskFlowStore implements TaskFlowStore {
  users = new Map<string, UserRecord>();
  refreshTokens = new Map<string, RefreshTokenRecord>();
  emailTokens = new Map<string, EmailActionTokenRecord>();
  deviceTokens = new Map<string, DeviceTokenRecord>();
  workspaces = new Map<string, WorkspaceRecord>();
  workspaceMembers = new Map<string, WorkspaceMemberRecord>();
  invitations = new Map<string, WorkspaceInvitationRecord>();
  projects = new Map<string, ProjectRecord>();
  projectMembers = new Map<string, ProjectMemberRecord>();
  labels = new Map<string, LabelRecord>();
  tasks = new Map<string, TaskRecord>();
  taskAssignees = new Map<string, Set<string>>();
  taskLabels = new Map<string, Set<string>>();
  taskWatchers = new Map<string, Set<string>>();
  taskDependencies = new Map<string, Set<string>>();
  comments = new Map<string, TaskCommentRecord>();
  reactions = new Map<string, CommentReactionRecord>();
  attachments = new Map<string, AttachmentRecord>();
  activityLogs: ActivityLogRecord[] = [];
  auditLogs: AuditLogRecord[] = [];
  conversations = new Map<string, ConversationRecord>();
  conversationMembers = new Map<string, ConversationMemberRecord>();
  messages = new Map<string, MessageRecord>();
  notifications = new Map<string, NotificationRecord>();
  notificationPrefs = new Map<string, NotificationPreferenceRecord>();

  async findUserById(id: string): Promise<UserRecord | null> {
    const user = this.users.get(id);
    return user && !user.deletedAt ? user : null;
  }

  async findUserByEmail(email: string): Promise<UserRecord | null> {
    const norm = email.toLowerCase();
    for (const user of this.users.values()) {
      if (user.email.toLowerCase() === norm && !user.deletedAt) return user;
    }
    return null;
  }

  async createUser(input: {
    email: string;
    passwordHash: string | null;
    fullName: string;
    jobTitle?: string | null;
    googleSub?: string | null;
    emailVerified?: boolean;
  }): Promise<UserRecord> {
    const now = new Date();
    const user: UserRecord = {
      id: uuidv4(),
      email: input.email.toLowerCase(),
      passwordHash: input.passwordHash,
      fullName: input.fullName,
      jobTitle: input.jobTitle ?? null,
      timezone: 'UTC',
      avatarUrl: null,
      googleSub: input.googleSub ?? null,
      emailVerified: input.emailVerified ?? false,
      createdAt: now,
      updatedAt: now,
      deletedAt: null,
    };
    this.users.set(user.id, user);
    return user;
  }

  async updateUser(
    id: string,
    patch: Partial<Pick<UserRecord, 'fullName' | 'jobTitle' | 'timezone' | 'avatarUrl' | 'passwordHash' | 'emailVerified' | 'deletedAt'>>,
  ): Promise<UserRecord> {
    const existing = this.users.get(id)!;
    const updated: UserRecord = { ...existing, ...patch, updatedAt: new Date() };
    this.users.set(id, updated);
    return updated;
  }

  async createRefreshToken(input: Omit<RefreshTokenRecord, 'id' | 'createdAt' | 'revokedAt'>): Promise<RefreshTokenRecord> {
    const rec: RefreshTokenRecord = { ...input, id: uuidv4(), revokedAt: null, createdAt: new Date() };
    this.refreshTokens.set(rec.id, rec);
    return rec;
  }

  async findRefreshTokenByHash(tokenHash: string): Promise<RefreshTokenRecord | null> {
    for (const rec of this.refreshTokens.values()) {
      if (rec.tokenHash === tokenHash) return rec;
    }
    return null;
  }

  async listActiveRefreshTokens(userId: string): Promise<RefreshTokenRecord[]> {
    const now = Date.now();
    return [...this.refreshTokens.values()].filter(
      (t) => t.userId === userId && !t.revokedAt && t.expiresAt.getTime() > now,
    );
  }

  async revokeRefreshToken(id: string): Promise<void> {
    const rec = this.refreshTokens.get(id);
    if (rec && !rec.revokedAt) {
      this.refreshTokens.set(id, { ...rec, revokedAt: new Date() });
    }
  }

  async revokeRefreshTokenFamily(familyId: string): Promise<void> {
    const now = new Date();
    for (const [id, rec] of this.refreshTokens.entries()) {
      if (rec.familyId === familyId && !rec.revokedAt) {
        this.refreshTokens.set(id, { ...rec, revokedAt: now });
      }
    }
  }

  async revokeAllUserRefreshTokens(userId: string): Promise<void> {
    const now = new Date();
    for (const [id, rec] of this.refreshTokens.entries()) {
      if (rec.userId === userId && !rec.revokedAt) {
        this.refreshTokens.set(id, { ...rec, revokedAt: now });
      }
    }
  }

  async createEmailActionToken(input: Omit<EmailActionTokenRecord, 'id' | 'createdAt' | 'usedAt'>): Promise<EmailActionTokenRecord> {
    const rec: EmailActionTokenRecord = { ...input, id: uuidv4(), usedAt: null, createdAt: new Date() };
    this.emailTokens.set(rec.id, rec);
    return rec;
  }

  async findEmailActionTokenByHash(tokenHash: string): Promise<EmailActionTokenRecord | null> {
    for (const rec of this.emailTokens.values()) {
      if (rec.tokenHash === tokenHash) return rec;
    }
    return null;
  }

  async markEmailActionTokenUsed(id: string): Promise<void> {
    const rec = this.emailTokens.get(id);
    if (rec) this.emailTokens.set(id, { ...rec, usedAt: new Date() });
  }

  async upsertDeviceToken(userId: string, token: string, platform: string): Promise<DeviceTokenRecord> {
    const existing = [...this.deviceTokens.values()].find((d) => d.token === token);
    if (existing) {
      const updated = { ...existing, userId, platform, lastSeenAt: new Date() };
      this.deviceTokens.set(existing.id, updated);
      return updated;
    }
    const created: DeviceTokenRecord = {
      id: uuidv4(),
      userId,
      token,
      platform,
      lastSeenAt: new Date(),
      createdAt: new Date(),
    };
    this.deviceTokens.set(created.id, created);
    return created;
  }

  async deleteDeviceToken(userId: string, token: string): Promise<void> {
    for (const [id, rec] of this.deviceTokens.entries()) {
      if (rec.userId === userId && rec.token === token) this.deviceTokens.delete(id);
    }
  }

  async listUserDeviceTokens(userId: string): Promise<DeviceTokenRecord[]> {
    return [...this.deviceTokens.values()].filter((d) => d.userId === userId);
  }

  async createWorkspace(input: { name: string; slug: string; description?: string | null; ownerId: string }): Promise<WorkspaceRecord> {
    const now = new Date();
    const ws: WorkspaceRecord = {
      id: uuidv4(),
      name: input.name,
      slug: input.slug,
      description: input.description ?? null,
      ownerId: input.ownerId,
      settingsJson: {},
      createdAt: now,
      updatedAt: now,
      deletedAt: null,
    };
    this.workspaces.set(ws.id, ws);
    await this.upsertWorkspaceMember(ws.id, input.ownerId, 'OWNER');
    await this.createConversation({
      workspaceId: ws.id,
      type: 'CHANNEL',
      name: 'general',
      memberIds: [input.ownerId],
    });
    return ws;
  }

  async findWorkspaceById(id: string): Promise<WorkspaceRecord | null> {
    const ws = this.workspaces.get(id);
    return ws && !ws.deletedAt ? ws : null;
  }

  async findWorkspaceBySlug(slug: string): Promise<WorkspaceRecord | null> {
    for (const ws of this.workspaces.values()) {
      if (ws.slug === slug && !ws.deletedAt) return ws;
    }
    return null;
  }

  async listUserWorkspaces(userId: string): Promise<Array<{ workspace: WorkspaceRecord; role: WorkspaceRoleType }>> {
    const result: Array<{ workspace: WorkspaceRecord; role: WorkspaceRoleType }> = [];
    for (const m of this.workspaceMembers.values()) {
      if (m.userId === userId) {
        const ws = await this.findWorkspaceById(m.workspaceId);
        if (ws) result.push({ workspace: ws, role: m.role });
      }
    }
    return result;
  }

  async updateWorkspace(
    id: string,
    patch: Partial<Pick<WorkspaceRecord, 'name' | 'description' | 'settingsJson' | 'ownerId' | 'deletedAt'>>,
  ): Promise<WorkspaceRecord> {
    const ws = this.workspaces.get(id)!;
    const updated: WorkspaceRecord = { ...ws, ...patch, updatedAt: new Date() };
    this.workspaces.set(id, updated);
    return updated;
  }

  async findWorkspaceMember(workspaceId: string, userId: string): Promise<WorkspaceMemberRecord | null> {
    return this.workspaceMembers.get(`${workspaceId}:${userId}`) ?? null;
  }

  async listWorkspaceMembers(workspaceId: string): Promise<Array<WorkspaceMemberRecord & { user: UserRecord }>> {
    const list: Array<WorkspaceMemberRecord & { user: UserRecord }> = [];
    for (const m of this.workspaceMembers.values()) {
      if (m.workspaceId === workspaceId) {
        const user = await this.findUserById(m.userId);
        if (user) list.push({ ...m, user });
      }
    }
    return list;
  }

  async upsertWorkspaceMember(workspaceId: string, userId: string, role: WorkspaceRoleType): Promise<WorkspaceMemberRecord> {
    const key = `${workspaceId}:${userId}`;
    const existing = this.workspaceMembers.get(key);
    const now = new Date();
    const rec: WorkspaceMemberRecord = existing
      ? { ...existing, role, updatedAt: now }
      : { id: uuidv4(), workspaceId, userId, role, joinedAt: now, updatedAt: now };
    this.workspaceMembers.set(key, rec);
    return rec;
  }

  async removeWorkspaceMember(workspaceId: string, userId: string): Promise<void> {
    this.workspaceMembers.delete(`${workspaceId}:${userId}`);
  }

  async createInvitation(input: {
    workspaceId: string;
    email: string;
    role: WorkspaceRoleType;
    invitedById: string;
    tokenHash: string;
    expiresAt: Date;
  }): Promise<WorkspaceInvitationRecord> {
    const inv: WorkspaceInvitationRecord = {
      id: uuidv4(),
      workspaceId: input.workspaceId,
      email: input.email.toLowerCase(),
      role: input.role,
      invitedById: input.invitedById,
      tokenHash: input.tokenHash,
      status: 'PENDING',
      expiresAt: input.expiresAt,
      createdAt: new Date(),
      respondedAt: null,
    };
    this.invitations.set(inv.id, inv);
    return inv;
  }

  async findInvitationById(id: string): Promise<WorkspaceInvitationRecord | null> {
    return this.invitations.get(id) ?? null;
  }

  async findInvitationByTokenHash(tokenHash: string): Promise<WorkspaceInvitationRecord | null> {
    for (const inv of this.invitations.values()) {
      if (inv.tokenHash === tokenHash) return inv;
    }
    return null;
  }

  async listWorkspaceInvitations(workspaceId: string): Promise<WorkspaceInvitationRecord[]> {
    return [...this.invitations.values()].filter((i) => i.workspaceId === workspaceId);
  }

  async listUserPendingInvitations(email: string): Promise<Array<WorkspaceInvitationRecord & { workspaceName: string }>> {
    const norm = email.toLowerCase();
    const out: Array<WorkspaceInvitationRecord & { workspaceName: string }> = [];
    for (const inv of this.invitations.values()) {
      if (inv.email === norm && inv.status === 'PENDING' && inv.expiresAt.getTime() > Date.now()) {
        const ws = await this.findWorkspaceById(inv.workspaceId);
        if (ws) out.push({ ...inv, workspaceName: ws.name });
      }
    }
    return out;
  }

  async updateInvitationStatus(id: string, status: InvitationStatusType): Promise<WorkspaceInvitationRecord> {
    const inv = this.invitations.get(id)!;
    const updated: WorkspaceInvitationRecord = { ...inv, status, respondedAt: new Date() };
    this.invitations.set(id, updated);
    return updated;
  }

  async createProject(input: {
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
  }): Promise<ProjectRecord> {
    const now = new Date();
    const p: ProjectRecord = {
      id: uuidv4(),
      workspaceId: input.workspaceId,
      ownerId: input.ownerId,
      name: input.name,
      description: input.description ?? null,
      colorHex: input.colorHex ?? '#2563EB',
      icon: input.icon ?? 'folder',
      coverUrl: input.coverUrl ?? null,
      status: input.status ?? 'ACTIVE',
      priority: input.priority ?? 'MEDIUM',
      startDate: input.startDate ?? null,
      endDate: input.endDate ?? null,
      archivedAt: null,
      createdAt: now,
      updatedAt: now,
    };
    this.projects.set(p.id, p);
    await this.upsertProjectMember(p.id, input.ownerId, 'OWNER');
    return p;
  }

  async findProjectById(id: string): Promise<ProjectRecord | null> {
    return this.projects.get(id) ?? null;
  }

  async listWorkspaceProjects(workspaceId: string, includeArchived = false): Promise<ProjectRecord[]> {
    return [...this.projects.values()].filter(
      (p) => p.workspaceId === workspaceId && (includeArchived || !p.archivedAt),
    );
  }

  async updateProject(
    id: string,
    patch: Partial<Omit<ProjectRecord, 'id' | 'workspaceId' | 'ownerId' | 'createdAt' | 'updatedAt'>>,
  ): Promise<ProjectRecord> {
    const existing = this.projects.get(id)!;
    const updated: ProjectRecord = { ...existing, ...patch, updatedAt: new Date() };
    this.projects.set(id, updated);
    return updated;
  }

  async deleteProject(id: string): Promise<void> {
    this.projects.delete(id);
    for (const [tid, task] of this.tasks.entries()) {
      if (task.projectId === id) this.tasks.delete(tid);
    }
  }

  async listProjectMembers(projectId: string): Promise<Array<ProjectMemberRecord & { user: UserRecord }>> {
    const out: Array<ProjectMemberRecord & { user: UserRecord }> = [];
    for (const m of this.projectMembers.values()) {
      if (m.projectId === projectId) {
        const user = await this.findUserById(m.userId);
        if (user) out.push({ ...m, user });
      }
    }
    return out;
  }

  async upsertProjectMember(projectId: string, userId: string, role: WorkspaceRoleType): Promise<ProjectMemberRecord> {
    const key = `${projectId}:${userId}`;
    const existing = this.projectMembers.get(key);
    const rec: ProjectMemberRecord = existing
      ? { ...existing, role }
      : { id: uuidv4(), projectId, userId, role, addedAt: new Date() };
    this.projectMembers.set(key, rec);
    return rec;
  }

  async removeProjectMember(projectId: string, userId: string): Promise<void> {
    this.projectMembers.delete(`${projectId}:${userId}`);
  }

  async listWorkspaceLabels(workspaceId: string): Promise<LabelRecord[]> {
    return [...this.labels.values()].filter((l) => l.workspaceId === workspaceId);
  }

  async createLabel(workspaceId: string, name: string, colorHex: string): Promise<LabelRecord> {
    const label: LabelRecord = { id: uuidv4(), workspaceId, name, colorHex, createdAt: new Date() };
    this.labels.set(label.id, label);
    return label;
  }

  private hydrateTask(t: TaskRecord): TaskWithRelations {
    const subtasks = [...this.tasks.values()].filter((s) => s.parentTaskId === t.id && !s.archivedAt);
    return {
      ...t,
      assigneeIds: [...(this.taskAssignees.get(t.id) ?? [])],
      labelIds: [...(this.taskLabels.get(t.id) ?? [])],
      watcherIds: [...(this.taskWatchers.get(t.id) ?? [])],
      dependsOnTaskIds: [...(this.taskDependencies.get(t.id) ?? [])],
      subtaskCount: subtasks.length,
      completedSubtaskCount: subtasks.filter((s) => s.status === 'DONE').length,
    };
  }

  async createTask(input: {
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
  }): Promise<TaskWithRelations> {
    const now = new Date();
    const task: TaskRecord = {
      id: uuidv4(),
      workspaceId: input.workspaceId,
      projectId: input.projectId,
      parentTaskId: input.parentTaskId ?? null,
      creatorId: input.creatorId,
      title: input.title,
      description: input.description ?? null,
      status: input.status ?? 'TODO',
      priority: input.priority ?? 'MEDIUM',
      position: input.position ?? 0,
      version: 1,
      startDate: input.startDate ?? null,
      dueDate: input.dueDate ?? null,
      completedAt: input.status === 'DONE' ? now : null,
      estimatedMinutes: input.estimatedMinutes ?? null,
      actualMinutes: 0,
      recurrenceRule: input.recurrenceRule ?? null,
      archivedAt: null,
      createdAt: now,
      updatedAt: now,
    };
    this.tasks.set(task.id, task);
    if (input.assigneeIds?.length) this.taskAssignees.set(task.id, new Set(input.assigneeIds));
    if (input.labelIds?.length) this.taskLabels.set(task.id, new Set(input.labelIds));
    this.taskWatchers.set(task.id, new Set([input.creatorId]));
    return this.hydrateTask(task);
  }

  async findTaskById(id: string): Promise<TaskWithRelations | null> {
    const task = this.tasks.get(id);
    return task ? this.hydrateTask(task) : null;
  }

  private filterTasks(all: TaskRecord[], filters: TaskFilterOptions): { items: TaskWithRelations[]; nextCursor: string | null } {
    let list = all.filter((t) => (filters.includeArchived ? true : !t.archivedAt) && !t.parentTaskId);
    if (filters.status) list = list.filter((t) => t.status === filters.status);
    if (filters.priority) list = list.filter((t) => t.priority === filters.priority);
    if (filters.assigneeId) {
      list = list.filter((t) => this.taskAssignees.get(t.id)?.has(filters.assigneeId!));
    }
    if (filters.labelId) {
      list = list.filter((t) => this.taskLabels.get(t.id)?.has(filters.labelId!));
    }
    if (filters.search) {
      const q = filters.search.toLowerCase();
      list = list.filter(
        (t) =>
          t.title.toLowerCase().includes(q) ||
          (t.description?.toLowerCase().includes(q) ?? false),
      );
    }
    const sortBy = filters.sortBy ?? 'position';
    const order = filters.sortOrder === 'desc' ? -1 : 1;
    list.sort((a, b) => {
      if (sortBy === 'dueDate') {
        return ((a.dueDate?.getTime() ?? Number.MAX_SAFE_INTEGER) - (b.dueDate?.getTime() ?? Number.MAX_SAFE_INTEGER)) * order;
      }
      if (sortBy === 'createdAt') return (a.createdAt.getTime() - b.createdAt.getTime()) * order;
      if (sortBy === 'priority') {
        const rank: Record<PriorityType, number> = { LOW: 1, MEDIUM: 2, HIGH: 3, URGENT: 4 };
        return (rank[a.priority] - rank[b.priority]) * order;
      }
      return (a.position - b.position) * order;
    });

    const limit = filters.limit ?? 50;
    const startIdx = filters.cursor ? Math.max(0, list.findIndex((t) => t.id === filters.cursor) + 1) : 0;
    const slice = list.slice(startIdx, startIdx + limit);
    const nextCursor = startIdx + limit < list.length && slice.length > 0 ? slice[slice.length - 1].id : null;
    return { items: slice.map((t) => this.hydrateTask(t)), nextCursor };
  }

  async listProjectTasks(projectId: string, filters: TaskFilterOptions) {
    const all = [...this.tasks.values()].filter((t) => t.projectId === projectId);
    return this.filterTasks(all, filters);
  }

  async listWorkspaceTasks(workspaceId: string, filters: TaskFilterOptions) {
    const all = [...this.tasks.values()].filter((t) => t.workspaceId === workspaceId);
    return this.filterTasks(all, filters);
  }

  async listSubtasks(parentTaskId: string): Promise<TaskWithRelations[]> {
    return [...this.tasks.values()]
      .filter((t) => t.parentTaskId === parentTaskId && !t.archivedAt)
      .sort((a, b) => a.position - b.position)
      .map((t) => this.hydrateTask(t));
  }

  async updateTaskWithVersion(
    id: string,
    expectedVersion: number | undefined,
    patch: Partial<Omit<TaskRecord, 'id' | 'workspaceId' | 'projectId' | 'creatorId' | 'createdAt' | 'updatedAt' | 'version'>>,
  ): Promise<{ conflict: false; task: TaskWithRelations } | { conflict: true; latest: TaskWithRelations }> {
    const existing = this.tasks.get(id)!;
    if (expectedVersion !== undefined && existing.version !== expectedVersion) {
      return { conflict: true, latest: this.hydrateTask(existing) };
    }
    const updated: TaskRecord = {
      ...existing,
      ...patch,
      version: existing.version + 1,
      updatedAt: new Date(),
    };
    this.tasks.set(id, updated);
    return { conflict: false, task: this.hydrateTask(updated) };
  }

  async deleteTask(id: string): Promise<void> {
    this.tasks.delete(id);
    for (const [tid, t] of this.tasks.entries()) {
      if (t.parentTaskId === id) this.tasks.delete(tid);
    }
  }

  async setTaskAssignees(taskId: string, userIds: string[]): Promise<void> {
    this.taskAssignees.set(taskId, new Set(userIds));
  }

  async addTaskAssignee(taskId: string, userId: string): Promise<void> {
    const set = this.taskAssignees.get(taskId) ?? new Set<string>();
    set.add(userId);
    this.taskAssignees.set(taskId, set);
  }

  async removeTaskAssignee(taskId: string, userId: string): Promise<void> {
    this.taskAssignees.get(taskId)?.delete(userId);
  }

  async addTaskDependency(taskId: string, dependsOnTaskId: string): Promise<void> {
    const set = this.taskDependencies.get(taskId) ?? new Set<string>();
    set.add(dependsOnTaskId);
    this.taskDependencies.set(taskId, set);
  }

  async removeTaskDependency(taskId: string, dependsOnTaskId: string): Promise<void> {
    this.taskDependencies.get(taskId)?.delete(dependsOnTaskId);
  }

  async addTaskWatcher(taskId: string, userId: string): Promise<void> {
    const set = this.taskWatchers.get(taskId) ?? new Set<string>();
    set.add(userId);
    this.taskWatchers.set(taskId, set);
  }

  async removeTaskWatcher(taskId: string, userId: string): Promise<void> {
    this.taskWatchers.get(taskId)?.delete(userId);
  }

  async setTaskLabels(taskId: string, labelIds: string[]): Promise<void> {
    this.taskLabels.set(taskId, new Set(labelIds));
  }

  async createComment(input: {
    taskId: string;
    authorId: string;
    parentCommentId?: string | null;
    body: string;
    mentions?: string[];
  }): Promise<TaskCommentRecord> {
    const comment: TaskCommentRecord = {
      id: uuidv4(),
      taskId: input.taskId,
      authorId: input.authorId,
      parentCommentId: input.parentCommentId ?? null,
      body: input.body,
      mentions: input.mentions ?? [],
      editedAt: null,
      deletedAt: null,
      createdAt: new Date(),
    };
    this.comments.set(comment.id, comment);
    return comment;
  }

  async findCommentById(id: string): Promise<TaskCommentRecord | null> {
    const c = this.comments.get(id);
    return c && !c.deletedAt ? c : null;
  }

  async listTaskComments(taskId: string) {
    const out: Array<TaskCommentRecord & { author: UserRecord; reactions: CommentReactionRecord[] }> = [];
    for (const c of this.comments.values()) {
      if (c.taskId === taskId && !c.deletedAt) {
        const author = this.users.get(c.authorId);
        if (author) {
          const reactions = [...this.reactions.values()].filter((r) => r.commentId === c.id);
          out.push({ ...c, author, reactions });
        }
      }
    }
    return out.sort((a, b) => a.createdAt.getTime() - b.createdAt.getTime());
  }

  async updateComment(id: string, body: string, mentions: string[]): Promise<TaskCommentRecord> {
    const c = this.comments.get(id)!;
    const updated: TaskCommentRecord = { ...c, body, mentions, editedAt: new Date() };
    this.comments.set(id, updated);
    return updated;
  }

  async softDeleteComment(id: string): Promise<void> {
    const c = this.comments.get(id);
    if (c) this.comments.set(id, { ...c, deletedAt: new Date() });
  }

  async toggleCommentReaction(commentId: string, userId: string, emoji: string): Promise<{ added: boolean }> {
    const key = `${commentId}:${userId}:${emoji}`;
    if (this.reactions.has(key)) {
      this.reactions.delete(key);
      return { added: false };
    }
    this.reactions.set(key, { id: uuidv4(), commentId, userId, emoji, createdAt: new Date() });
    return { added: true };
  }

  async createAttachment(input: Omit<AttachmentRecord, 'id' | 'createdAt'>): Promise<AttachmentRecord> {
    const rec: AttachmentRecord = { ...input, id: uuidv4(), createdAt: new Date() };
    this.attachments.set(rec.id, rec);
    return rec;
  }

  async findAttachmentById(id: string): Promise<AttachmentRecord | null> {
    return this.attachments.get(id) ?? null;
  }

  async findAttachmentByStorageKey(storageKey: string): Promise<AttachmentRecord | null> {
    for (const a of this.attachments.values()) {
      if (a.storageKey === storageKey) return a;
    }
    return null;
  }

  async listAttachments(filter: { workspaceId: string; projectId?: string; taskId?: string; commentId?: string; messageId?: string }): Promise<AttachmentRecord[]> {
    return [...this.attachments.values()].filter((a) => {
      if (a.workspaceId !== filter.workspaceId) return false;
      if (filter.projectId && a.projectId !== filter.projectId) return false;
      if (filter.taskId && a.taskId !== filter.taskId) return false;
      if (filter.commentId && a.commentId !== filter.commentId) return false;
      if (filter.messageId && a.messageId !== filter.messageId) return false;
      return true;
    });
  }

  async deleteAttachment(id: string): Promise<void> {
    this.attachments.delete(id);
  }

  async createActivityLog(input: Omit<ActivityLogRecord, 'id' | 'createdAt'>): Promise<ActivityLogRecord> {
    const rec: ActivityLogRecord = { ...input, id: uuidv4(), createdAt: new Date() };
    this.activityLogs.unshift(rec);
    return rec;
  }

  async listActivityLogs(filter: { workspaceId: string; projectId?: string; taskId?: string; cursor?: string; limit?: number }) {
    let list = this.activityLogs.filter((a) => {
      if (a.workspaceId !== filter.workspaceId) return false;
      if (filter.projectId && a.projectId !== filter.projectId) return false;
      if (filter.taskId && a.taskId !== filter.taskId) return false;
      return true;
    });
    const limit = filter.limit ?? 30;
    const startIdx = filter.cursor ? Math.max(0, list.findIndex((a) => a.id === filter.cursor) + 1) : 0;
    const slice = list.slice(startIdx, startIdx + limit);
    const items = slice
      .map((a) => {
        const actor = this.users.get(a.actorId);
        return actor ? { ...a, actor } : null;
      })
      .filter((x): x is ActivityLogRecord & { actor: UserRecord } => x !== null);
    const nextCursor = startIdx + limit < list.length && slice.length > 0 ? slice[slice.length - 1].id : null;
    return { items, nextCursor };
  }

  async createAuditLog(input: Omit<AuditLogRecord, 'id' | 'createdAt'>): Promise<AuditLogRecord> {
    const rec: AuditLogRecord = { ...input, id: uuidv4(), createdAt: new Date() };
    this.auditLogs.unshift(rec);
    return rec;
  }

  async createConversation(input: {
    workspaceId: string;
    projectId?: string | null;
    type: ConversationTypeValue;
    name?: string | null;
    memberIds: string[];
  }): Promise<ConversationRecord> {
    const now = new Date();
    const conv: ConversationRecord = {
      id: uuidv4(),
      workspaceId: input.workspaceId,
      projectId: input.projectId ?? null,
      type: input.type,
      name: input.name ?? null,
      createdAt: now,
      updatedAt: now,
    };
    this.conversations.set(conv.id, conv);
    for (const uid of new Set(input.memberIds)) {
      this.conversationMembers.set(`${conv.id}:${uid}`, {
        id: uuidv4(),
        conversationId: conv.id,
        userId: uid,
        lastReadAt: null,
        joinedAt: now,
      });
    }
    return conv;
  }

  async findConversationById(id: string): Promise<ConversationRecord | null> {
    return this.conversations.get(id) ?? null;
  }

  async findConversationMember(conversationId: string, userId: string): Promise<ConversationMemberRecord | null> {
    return this.conversationMembers.get(`${conversationId}:${userId}`) ?? null;
  }

  async listUserConversations(workspaceId: string, userId: string) {
    const out: Array<ConversationRecord & { unreadCount: number; memberIds: string[]; lastMessage: MessageRecord | null }> = [];
    for (const cm of this.conversationMembers.values()) {
      if (cm.userId !== userId) continue;
      const conv = this.conversations.get(cm.conversationId);
      if (!conv || conv.workspaceId !== workspaceId) continue;
      const msgs = [...this.messages.values()]
        .filter((m) => m.conversationId === conv.id && !m.deletedAt)
        .sort((a, b) => b.createdAt.getTime() - a.createdAt.getTime());
      const unreadCount = msgs.filter(
        (m) => m.senderId !== userId && (!cm.lastReadAt || m.createdAt.getTime() > cm.lastReadAt.getTime()),
      ).length;
      const memberIds = [...this.conversationMembers.values()]
        .filter((m) => m.conversationId === conv.id)
        .map((m) => m.userId);
      out.push({ ...conv, unreadCount, memberIds, lastMessage: msgs[0] ?? null });
    }
    return out.sort((a, b) => b.updatedAt.getTime() - a.updatedAt.getTime());
  }

  async createMessage(input: { conversationId: string; senderId: string; body: string }): Promise<MessageRecord & { sender: UserRecord }> {
    const now = new Date();
    const msg: MessageRecord = {
      id: uuidv4(),
      conversationId: input.conversationId,
      senderId: input.senderId,
      body: input.body,
      editedAt: null,
      deletedAt: null,
      createdAt: now,
    };
    this.messages.set(msg.id, msg);
    const conv = this.conversations.get(input.conversationId);
    if (conv) this.conversations.set(conv.id, { ...conv, updatedAt: now });
    const sender = this.users.get(input.senderId)!;
    return { ...msg, sender };
  }

  async findMessageById(id: string): Promise<MessageRecord | null> {
    const m = this.messages.get(id);
    return m && !m.deletedAt ? m : null;
  }

  async listConversationMessages(conversationId: string, cursor?: string, limit = 50) {
    const all = [...this.messages.values()]
      .filter((m) => m.conversationId === conversationId && !m.deletedAt)
      .sort((a, b) => b.createdAt.getTime() - a.createdAt.getTime());
    const startIdx = cursor ? Math.max(0, all.findIndex((m) => m.id === cursor) + 1) : 0;
    const slice = all.slice(startIdx, startIdx + limit);
    const items = slice
      .map((m) => {
        const sender = this.users.get(m.senderId);
        return sender ? { ...m, sender } : null;
      })
      .filter((x): x is MessageRecord & { sender: UserRecord } => x !== null);
    const nextCursor = startIdx + limit < all.length && slice.length > 0 ? slice[slice.length - 1].id : null;
    return { items, nextCursor };
  }

  async updateMessage(id: string, body: string): Promise<MessageRecord> {
    const m = this.messages.get(id)!;
    const updated: MessageRecord = { ...m, body, editedAt: new Date() };
    this.messages.set(id, updated);
    return updated;
  }

  async softDeleteMessage(id: string): Promise<void> {
    const m = this.messages.get(id);
    if (m) this.messages.set(id, { ...m, deletedAt: new Date() });
  }

  async markConversationRead(conversationId: string, userId: string): Promise<void> {
    const key = `${conversationId}:${userId}`;
    const cm = this.conversationMembers.get(key);
    if (cm) this.conversationMembers.set(key, { ...cm, lastReadAt: new Date() });
  }

  async createNotification(input: Omit<NotificationRecord, 'id' | 'createdAt' | 'isRead'>): Promise<NotificationRecord> {
    const rec: NotificationRecord = { ...input, id: uuidv4(), isRead: false, createdAt: new Date() };
    this.notifications.set(rec.id, rec);
    return rec;
  }

  async listUserNotifications(userId: string, cursor?: string, limit = 30) {
    const all = [...this.notifications.values()]
      .filter((n) => n.userId === userId)
      .sort((a, b) => b.createdAt.getTime() - a.createdAt.getTime());
    const unreadCount = all.filter((n) => !n.isRead).length;
    const startIdx = cursor ? Math.max(0, all.findIndex((n) => n.id === cursor) + 1) : 0;
    const items = all.slice(startIdx, startIdx + limit);
    const nextCursor = startIdx + limit < all.length && items.length > 0 ? items[items.length - 1].id : null;
    return { items, unreadCount, nextCursor };
  }

  async markNotificationRead(id: string, userId: string): Promise<NotificationRecord | null> {
    const n = this.notifications.get(id);
    if (!n || n.userId !== userId) return null;
    const updated = { ...n, isRead: true };
    this.notifications.set(id, updated);
    return updated;
  }

  async markAllNotificationsRead(userId: string): Promise<void> {
    for (const [id, n] of this.notifications.entries()) {
      if (n.userId === userId && !n.isRead) this.notifications.set(id, { ...n, isRead: true });
    }
  }

  async getNotificationPreference(userId: string): Promise<NotificationPreferenceRecord> {
    const existing = this.notificationPrefs.get(userId);
    if (existing) return existing;
    const created: NotificationPreferenceRecord = {
      id: uuidv4(),
      userId,
      pushEnabled: true,
      emailEnabled: true,
      taskAssigned: true,
      mentions: true,
      comments: true,
      dueSoon: true,
      chatMessages: true,
    };
    this.notificationPrefs.set(userId, created);
    return created;
  }

  async updateNotificationPreference(
    userId: string,
    patch: Partial<Omit<NotificationPreferenceRecord, 'id' | 'userId'>>,
  ): Promise<NotificationPreferenceRecord> {
    const existing = await this.getNotificationPreference(userId);
    const updated = { ...existing, ...patch };
    this.notificationPrefs.set(userId, updated);
    return updated;
  }
}

import { Prisma, PrismaClient } from '@prisma/client';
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

export class PrismaTaskFlowStore implements TaskFlowStore {
  constructor(private readonly prisma: PrismaClient) {}

  async findUserById(id: string): Promise<UserRecord | null> {
    return this.prisma.user.findFirst({ where: { id, deletedAt: null } });
  }

  async findUserByEmail(email: string): Promise<UserRecord | null> {
    return this.prisma.user.findFirst({ where: { email: email.toLowerCase(), deletedAt: null } });
  }

  async createUser(input: {
    email: string;
    passwordHash: string | null;
    fullName: string;
    jobTitle?: string | null;
    googleSub?: string | null;
    emailVerified?: boolean;
  }): Promise<UserRecord> {
    return this.prisma.user.create({
      data: {
        email: input.email.toLowerCase(),
        passwordHash: input.passwordHash,
        fullName: input.fullName,
        jobTitle: input.jobTitle ?? null,
        googleSub: input.googleSub ?? null,
        emailVerified: input.emailVerified ?? false,
        notificationPreference: { create: {} },
      },
    });
  }

  async updateUser(
    id: string,
    patch: Partial<Pick<UserRecord, 'fullName' | 'jobTitle' | 'timezone' | 'avatarUrl' | 'passwordHash' | 'emailVerified' | 'deletedAt'>>,
  ): Promise<UserRecord> {
    return this.prisma.user.update({ where: { id }, data: patch });
  }

  async createRefreshToken(input: Omit<RefreshTokenRecord, 'id' | 'createdAt' | 'revokedAt'>): Promise<RefreshTokenRecord> {
    return this.prisma.refreshToken.create({ data: input });
  }

  async findRefreshTokenByHash(tokenHash: string): Promise<RefreshTokenRecord | null> {
    return this.prisma.refreshToken.findUnique({ where: { tokenHash } });
  }

  async listActiveRefreshTokens(userId: string): Promise<RefreshTokenRecord[]> {
    return this.prisma.refreshToken.findMany({
      where: { userId, revokedAt: null, expiresAt: { gt: new Date() } },
      orderBy: { createdAt: 'desc' },
    });
  }

  async revokeRefreshToken(id: string): Promise<void> {
    await this.prisma.refreshToken.update({ where: { id }, data: { revokedAt: new Date() } });
  }

  async revokeRefreshTokenFamily(familyId: string): Promise<void> {
    await this.prisma.refreshToken.updateMany({
      where: { familyId, revokedAt: null },
      data: { revokedAt: new Date() },
    });
  }

  async revokeAllUserRefreshTokens(userId: string): Promise<void> {
    await this.prisma.refreshToken.updateMany({
      where: { userId, revokedAt: null },
      data: { revokedAt: new Date() },
    });
  }

  async createEmailActionToken(input: Omit<EmailActionTokenRecord, 'id' | 'createdAt' | 'usedAt'>): Promise<EmailActionTokenRecord> {
    const row = await this.prisma.emailActionToken.create({ data: input });
    return { ...row, type: row.type as 'VERIFY_EMAIL' | 'RESET_PASSWORD' };
  }

  async findEmailActionTokenByHash(tokenHash: string): Promise<EmailActionTokenRecord | null> {
    const row = await this.prisma.emailActionToken.findUnique({ where: { tokenHash } });
    return row ? { ...row, type: row.type as 'VERIFY_EMAIL' | 'RESET_PASSWORD' } : null;
  }

  async markEmailActionTokenUsed(id: string): Promise<void> {
    await this.prisma.emailActionToken.update({ where: { id }, data: { usedAt: new Date() } });
  }

  async upsertDeviceToken(userId: string, token: string, platform: string): Promise<DeviceTokenRecord> {
    return this.prisma.deviceToken.upsert({
      where: { token },
      update: { userId, platform, lastSeenAt: new Date() },
      create: { userId, token, platform },
    });
  }

  async deleteDeviceToken(userId: string, token: string): Promise<void> {
    await this.prisma.deviceToken.deleteMany({ where: { userId, token } });
  }

  async listUserDeviceTokens(userId: string): Promise<DeviceTokenRecord[]> {
    return this.prisma.deviceToken.findMany({ where: { userId } });
  }

  async createWorkspace(input: { name: string; slug: string; description?: string | null; ownerId: string }): Promise<WorkspaceRecord> {
    const ws = await this.prisma.$transaction(async (tx) => {
      const created = await tx.workspace.create({
        data: {
          name: input.name,
          slug: input.slug,
          description: input.description ?? null,
          ownerId: input.ownerId,
          members: { create: { userId: input.ownerId, role: 'OWNER' } },
          conversations: {
            create: {
              type: 'CHANNEL',
              name: 'general',
              members: { create: { userId: input.ownerId } },
            },
          },
        },
      });
      return created;
    });
    return { ...ws, settingsJson: (ws.settingsJson ?? {}) as Record<string, unknown> };
  }

  async findWorkspaceById(id: string): Promise<WorkspaceRecord | null> {
    const ws = await this.prisma.workspace.findFirst({ where: { id, deletedAt: null } });
    return ws ? { ...ws, settingsJson: (ws.settingsJson ?? {}) as Record<string, unknown> } : null;
  }

  async findWorkspaceBySlug(slug: string): Promise<WorkspaceRecord | null> {
    const ws = await this.prisma.workspace.findFirst({ where: { slug, deletedAt: null } });
    return ws ? { ...ws, settingsJson: (ws.settingsJson ?? {}) as Record<string, unknown> } : null;
  }

  async listUserWorkspaces(userId: string): Promise<Array<{ workspace: WorkspaceRecord; role: WorkspaceRoleType }>> {
    const rows = await this.prisma.workspaceMember.findMany({
      where: { userId, workspace: { deletedAt: null } },
      include: { workspace: true },
    });
    return rows.map((r) => ({
      role: r.role as WorkspaceRoleType,
      workspace: { ...r.workspace, settingsJson: (r.workspace.settingsJson ?? {}) as Record<string, unknown> },
    }));
  }

  async updateWorkspace(
    id: string,
    patch: Partial<Pick<WorkspaceRecord, 'name' | 'description' | 'settingsJson' | 'ownerId' | 'deletedAt'>>,
  ): Promise<WorkspaceRecord> {
    const ws = await this.prisma.workspace.update({
      where: { id },
      data: {
        ...(patch.name !== undefined ? { name: patch.name } : {}),
        ...(patch.description !== undefined ? { description: patch.description } : {}),
        ...(patch.ownerId !== undefined ? { ownerId: patch.ownerId } : {}),
        ...(patch.deletedAt !== undefined ? { deletedAt: patch.deletedAt } : {}),
        ...(patch.settingsJson !== undefined ? { settingsJson: patch.settingsJson as Prisma.InputJsonValue } : {}),
      },
    });
    return { ...ws, settingsJson: (ws.settingsJson ?? {}) as Record<string, unknown> };
  }

  async findWorkspaceMember(workspaceId: string, userId: string): Promise<WorkspaceMemberRecord | null> {
    const m = await this.prisma.workspaceMember.findUnique({
      where: { workspaceId_userId: { workspaceId, userId } },
    });
    return m ? { ...m, role: m.role as WorkspaceRoleType } : null;
  }

  async listWorkspaceMembers(workspaceId: string) {
    const rows = await this.prisma.workspaceMember.findMany({
      where: { workspaceId, user: { deletedAt: null } },
      include: { user: true },
      orderBy: { joinedAt: 'asc' },
    });
    return rows.map((r) => ({ ...r, role: r.role as WorkspaceRoleType }));
  }

  async upsertWorkspaceMember(workspaceId: string, userId: string, role: WorkspaceRoleType): Promise<WorkspaceMemberRecord> {
    const m = await this.prisma.workspaceMember.upsert({
      where: { workspaceId_userId: { workspaceId, userId } },
      update: { role },
      create: { workspaceId, userId, role },
    });
    return { ...m, role: m.role as WorkspaceRoleType };
  }

  async removeWorkspaceMember(workspaceId: string, userId: string): Promise<void> {
    await this.prisma.workspaceMember.deleteMany({ where: { workspaceId, userId } });
  }

  async createInvitation(input: {
    workspaceId: string;
    email: string;
    role: WorkspaceRoleType;
    invitedById: string;
    tokenHash: string;
    expiresAt: Date;
  }): Promise<WorkspaceInvitationRecord> {
    const inv = await this.prisma.workspaceInvitation.create({
      data: { ...input, email: input.email.toLowerCase() },
    });
    return { ...inv, role: inv.role as WorkspaceRoleType, status: inv.status as InvitationStatusType };
  }

  async findInvitationById(id: string): Promise<WorkspaceInvitationRecord | null> {
    const inv = await this.prisma.workspaceInvitation.findUnique({ where: { id } });
    return inv ? { ...inv, role: inv.role as WorkspaceRoleType, status: inv.status as InvitationStatusType } : null;
  }

  async findInvitationByTokenHash(tokenHash: string): Promise<WorkspaceInvitationRecord | null> {
    const inv = await this.prisma.workspaceInvitation.findUnique({ where: { tokenHash } });
    return inv ? { ...inv, role: inv.role as WorkspaceRoleType, status: inv.status as InvitationStatusType } : null;
  }

  async listWorkspaceInvitations(workspaceId: string): Promise<WorkspaceInvitationRecord[]> {
    const rows = await this.prisma.workspaceInvitation.findMany({
      where: { workspaceId },
      orderBy: { createdAt: 'desc' },
    });
    return rows.map((inv) => ({ ...inv, role: inv.role as WorkspaceRoleType, status: inv.status as InvitationStatusType }));
  }

  async listUserPendingInvitations(email: string) {
    const rows = await this.prisma.workspaceInvitation.findMany({
      where: { email: email.toLowerCase(), status: 'PENDING', expiresAt: { gt: new Date() } },
      include: { workspace: true },
    });
    return rows.map((inv) => ({
      ...inv,
      role: inv.role as WorkspaceRoleType,
      status: inv.status as InvitationStatusType,
      workspaceName: inv.workspace.name,
    }));
  }

  async updateInvitationStatus(id: string, status: InvitationStatusType): Promise<WorkspaceInvitationRecord> {
    const inv = await this.prisma.workspaceInvitation.update({
      where: { id },
      data: { status, respondedAt: new Date() },
    });
    return { ...inv, role: inv.role as WorkspaceRoleType, status: inv.status as InvitationStatusType };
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
    return this.prisma.project.create({
      data: {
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
        members: { create: { userId: input.ownerId, role: 'OWNER' } },
      },
    });
  }

  async findProjectById(id: string): Promise<ProjectRecord | null> {
    return this.prisma.project.findUnique({ where: { id } });
  }

  async listWorkspaceProjects(workspaceId: string, includeArchived = false): Promise<ProjectRecord[]> {
    return this.prisma.project.findMany({
      where: { workspaceId, ...(includeArchived ? {} : { archivedAt: null }) },
      orderBy: { createdAt: 'desc' },
    });
  }

  async updateProject(
    id: string,
    patch: Partial<Omit<ProjectRecord, 'id' | 'workspaceId' | 'ownerId' | 'createdAt' | 'updatedAt'>>,
  ): Promise<ProjectRecord> {
    return this.prisma.project.update({ where: { id }, data: patch });
  }

  async deleteProject(id: string): Promise<void> {
    await this.prisma.project.delete({ where: { id } });
  }

  async listProjectMembers(projectId: string) {
    const rows = await this.prisma.projectMember.findMany({
      where: { projectId },
      include: { user: true },
    });
    return rows.map((r) => ({ ...r, role: r.role as WorkspaceRoleType }));
  }

  async upsertProjectMember(projectId: string, userId: string, role: WorkspaceRoleType): Promise<ProjectMemberRecord> {
    const m = await this.prisma.projectMember.upsert({
      where: { projectId_userId: { projectId, userId } },
      update: { role },
      create: { projectId, userId, role },
    });
    return { ...m, role: m.role as WorkspaceRoleType };
  }

  async removeProjectMember(projectId: string, userId: string): Promise<void> {
    await this.prisma.projectMember.deleteMany({ where: { projectId, userId } });
  }

  async listWorkspaceLabels(workspaceId: string): Promise<LabelRecord[]> {
    return this.prisma.label.findMany({ where: { workspaceId }, orderBy: { name: 'asc' } });
  }

  async createLabel(workspaceId: string, name: string, colorHex: string): Promise<LabelRecord> {
    return this.prisma.label.create({ data: { workspaceId, name, colorHex } });
  }

  private mapTask(row: {
    assignees: Array<{ userId: string }>;
    labels: Array<{ labelId: string }>;
    watchers: Array<{ userId: string }>;
    dependencies: Array<{ dependsOnTaskId: string }>;
    subtasks: Array<{ status: string; archivedAt: Date | null }>;
  } & TaskRecord): TaskWithRelations {
    const activeSubtasks = row.subtasks.filter((s) => !s.archivedAt);
    return {
      ...row,
      assigneeIds: row.assignees.map((a) => a.userId),
      labelIds: row.labels.map((l) => l.labelId),
      watcherIds: row.watchers.map((w) => w.userId),
      dependsOnTaskIds: row.dependencies.map((d) => d.dependsOnTaskId),
      subtaskCount: activeSubtasks.length,
      completedSubtaskCount: activeSubtasks.filter((s) => s.status === 'DONE').length,
    };
  }

  private taskInclude = {
    assignees: { select: { userId: true } },
    labels: { select: { labelId: true } },
    watchers: { select: { userId: true } },
    dependencies: { select: { dependsOnTaskId: true } },
    subtasks: { select: { status: true, archivedAt: true } },
  } as const;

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
    const created = await this.prisma.task.create({
      data: {
        workspaceId: input.workspaceId,
        projectId: input.projectId,
        parentTaskId: input.parentTaskId ?? null,
        creatorId: input.creatorId,
        title: input.title,
        description: input.description ?? null,
        status: input.status ?? 'TODO',
        priority: input.priority ?? 'MEDIUM',
        position: input.position ?? 0,
        startDate: input.startDate ?? null,
        dueDate: input.dueDate ?? null,
        completedAt: input.status === 'DONE' ? new Date() : null,
        estimatedMinutes: input.estimatedMinutes ?? null,
        recurrenceRule: input.recurrenceRule ?? null,
        assignees: input.assigneeIds?.length
          ? { createMany: { data: input.assigneeIds.map((userId) => ({ userId })), skipDuplicates: true } }
          : undefined,
        labels: input.labelIds?.length
          ? { createMany: { data: input.labelIds.map((labelId) => ({ labelId })), skipDuplicates: true } }
          : undefined,
        watchers: { create: { userId: input.creatorId } },
      },
      include: this.taskInclude,
    });
    return this.mapTask(created);
  }

  async findTaskById(id: string): Promise<TaskWithRelations | null> {
    const row = await this.prisma.task.findUnique({ where: { id }, include: this.taskInclude });
    return row ? this.mapTask(row) : null;
  }

  private async listTasksWhere(baseWhere: Prisma.TaskWhereInput, filters: TaskFilterOptions) {
    const limit = filters.limit ?? 50;
    const where: Prisma.TaskWhereInput = {
      ...baseWhere,
      parentTaskId: null,
      ...(filters.includeArchived ? {} : { archivedAt: null }),
      ...(filters.status ? { status: filters.status } : {}),
      ...(filters.priority ? { priority: filters.priority } : {}),
      ...(filters.assigneeId ? { assignees: { some: { userId: filters.assigneeId } } } : {}),
      ...(filters.labelId ? { labels: { some: { labelId: filters.labelId } } } : {}),
      ...(filters.search
        ? {
            OR: [
              { title: { contains: filters.search, mode: 'insensitive' } },
              { description: { contains: filters.search, mode: 'insensitive' } },
            ],
          }
        : {}),
    };
    const sortBy = filters.sortBy ?? 'position';
    const orderBy = { [sortBy]: filters.sortOrder ?? 'asc' };
    const rows = await this.prisma.task.findMany({
      where,
      include: this.taskInclude,
      orderBy,
      take: limit + 1,
      ...(filters.cursor ? { cursor: { id: filters.cursor }, skip: 1 } : {}),
    });
    const hasMore = rows.length > limit;
    const slice = hasMore ? rows.slice(0, limit) : rows;
    return {
      items: slice.map((r) => this.mapTask(r)),
      nextCursor: hasMore && slice.length > 0 ? slice[slice.length - 1].id : null,
    };
  }

  async listProjectTasks(projectId: string, filters: TaskFilterOptions) {
    return this.listTasksWhere({ projectId }, filters);
  }

  async listWorkspaceTasks(workspaceId: string, filters: TaskFilterOptions) {
    return this.listTasksWhere({ workspaceId }, filters);
  }

  async listSubtasks(parentTaskId: string): Promise<TaskWithRelations[]> {
    const rows = await this.prisma.task.findMany({
      where: { parentTaskId, archivedAt: null },
      include: this.taskInclude,
      orderBy: { position: 'asc' },
    });
    return rows.map((r) => this.mapTask(r));
  }

  async updateTaskWithVersion(
    id: string,
    expectedVersion: number | undefined,
    patch: Partial<Omit<TaskRecord, 'id' | 'workspaceId' | 'projectId' | 'creatorId' | 'createdAt' | 'updatedAt' | 'version'>>,
  ): Promise<{ conflict: false; task: TaskWithRelations } | { conflict: true; latest: TaskWithRelations }> {
    if (expectedVersion !== undefined) {
      const updatedCount = await this.prisma.task.updateMany({
        where: { id, version: expectedVersion },
        data: { ...patch, version: { increment: 1 } },
      });
      if (updatedCount.count === 0) {
        const latest = await this.findTaskById(id);
        return { conflict: true, latest: latest! };
      }
      const task = (await this.findTaskById(id))!;
      return { conflict: false, task };
    }
    const row = await this.prisma.task.update({
      where: { id },
      data: { ...patch, version: { increment: 1 } },
      include: this.taskInclude,
    });
    return { conflict: false, task: this.mapTask(row) };
  }

  async deleteTask(id: string): Promise<void> {
    await this.prisma.task.delete({ where: { id } });
  }

  async setTaskAssignees(taskId: string, userIds: string[]): Promise<void> {
    await this.prisma.$transaction([
      this.prisma.taskAssignee.deleteMany({ where: { taskId } }),
      this.prisma.taskAssignee.createMany({ data: userIds.map((userId) => ({ taskId, userId })), skipDuplicates: true }),
    ]);
  }

  async addTaskAssignee(taskId: string, userId: string): Promise<void> {
    await this.prisma.taskAssignee.upsert({
      where: { taskId_userId: { taskId, userId } },
      update: {},
      create: { taskId, userId },
    });
  }

  async removeTaskAssignee(taskId: string, userId: string): Promise<void> {
    await this.prisma.taskAssignee.deleteMany({ where: { taskId, userId } });
  }

  async addTaskDependency(taskId: string, dependsOnTaskId: string): Promise<void> {
    await this.prisma.taskDependency.upsert({
      where: { taskId_dependsOnTaskId: { taskId, dependsOnTaskId } },
      update: {},
      create: { taskId, dependsOnTaskId },
    });
  }

  async removeTaskDependency(taskId: string, dependsOnTaskId: string): Promise<void> {
    await this.prisma.taskDependency.deleteMany({ where: { taskId, dependsOnTaskId } });
  }

  async addTaskWatcher(taskId: string, userId: string): Promise<void> {
    await this.prisma.taskWatcher.upsert({
      where: { taskId_userId: { taskId, userId } },
      update: {},
      create: { taskId, userId },
    });
  }

  async removeTaskWatcher(taskId: string, userId: string): Promise<void> {
    await this.prisma.taskWatcher.deleteMany({ where: { taskId, userId } });
  }

  async setTaskLabels(taskId: string, labelIds: string[]): Promise<void> {
    await this.prisma.$transaction([
      this.prisma.taskLabel.deleteMany({ where: { taskId } }),
      this.prisma.taskLabel.createMany({ data: labelIds.map((labelId) => ({ taskId, labelId })), skipDuplicates: true }),
    ]);
  }

  async createComment(input: {
    taskId: string;
    authorId: string;
    parentCommentId?: string | null;
    body: string;
    mentions?: string[];
  }): Promise<TaskCommentRecord> {
    return this.prisma.taskComment.create({
      data: {
        taskId: input.taskId,
        authorId: input.authorId,
        parentCommentId: input.parentCommentId ?? null,
        body: input.body,
        mentions: input.mentions ?? [],
      },
    });
  }

  async findCommentById(id: string): Promise<TaskCommentRecord | null> {
    return this.prisma.taskComment.findFirst({ where: { id, deletedAt: null } });
  }

  async listTaskComments(taskId: string) {
    return this.prisma.taskComment.findMany({
      where: { taskId, deletedAt: null },
      include: { author: true, reactions: true },
      orderBy: { createdAt: 'asc' },
    });
  }

  async updateComment(id: string, body: string, mentions: string[]): Promise<TaskCommentRecord> {
    return this.prisma.taskComment.update({ where: { id }, data: { body, mentions, editedAt: new Date() } });
  }

  async softDeleteComment(id: string): Promise<void> {
    await this.prisma.taskComment.update({ where: { id }, data: { deletedAt: new Date() } });
  }

  async toggleCommentReaction(commentId: string, userId: string, emoji: string): Promise<{ added: boolean }> {
    const existing = await this.prisma.commentReaction.findUnique({
      where: { commentId_userId_emoji: { commentId, userId, emoji } },
    });
    if (existing) {
      await this.prisma.commentReaction.delete({ where: { id: existing.id } });
      return { added: false };
    }
    await this.prisma.commentReaction.create({ data: { commentId, userId, emoji } });
    return { added: true };
  }

  async createAttachment(input: Omit<AttachmentRecord, 'id' | 'createdAt'>): Promise<AttachmentRecord> {
    return this.prisma.attachment.create({ data: input });
  }

  async findAttachmentById(id: string): Promise<AttachmentRecord | null> {
    return this.prisma.attachment.findUnique({ where: { id } });
  }

  async findAttachmentByStorageKey(storageKey: string): Promise<AttachmentRecord | null> {
    return this.prisma.attachment.findUnique({ where: { storageKey } });
  }

  async listAttachments(filter: { workspaceId: string; projectId?: string; taskId?: string; commentId?: string; messageId?: string }): Promise<AttachmentRecord[]> {
    return this.prisma.attachment.findMany({ where: filter, orderBy: { createdAt: 'desc' } });
  }

  async deleteAttachment(id: string): Promise<void> {
    await this.prisma.attachment.delete({ where: { id } });
  }

  async createActivityLog(input: Omit<ActivityLogRecord, 'id' | 'createdAt'>): Promise<ActivityLogRecord> {
    const row = await this.prisma.activityLog.create({
      data: {
        workspaceId: input.workspaceId,
        projectId: input.projectId,
        taskId: input.taskId,
        actorId: input.actorId,
        action: input.action,
        metadataJson: input.metadataJson as Prisma.InputJsonValue,
      },
    });
    return { ...row, metadataJson: (row.metadataJson ?? {}) as Record<string, unknown> };
  }

  async listActivityLogs(filter: { workspaceId: string; projectId?: string; taskId?: string; cursor?: string; limit?: number }) {
    const limit = filter.limit ?? 30;
    const rows = await this.prisma.activityLog.findMany({
      where: {
        workspaceId: filter.workspaceId,
        ...(filter.projectId ? { projectId: filter.projectId } : {}),
        ...(filter.taskId ? { taskId: filter.taskId } : {}),
      },
      include: { actor: true },
      orderBy: { createdAt: 'desc' },
      take: limit + 1,
      ...(filter.cursor ? { cursor: { id: filter.cursor }, skip: 1 } : {}),
    });
    const hasMore = rows.length > limit;
    const slice = hasMore ? rows.slice(0, limit) : rows;
    return {
      items: slice.map((r) => ({ ...r, metadataJson: (r.metadataJson ?? {}) as Record<string, unknown> })),
      nextCursor: hasMore && slice.length > 0 ? slice[slice.length - 1].id : null,
    };
  }

  async createAuditLog(input: Omit<AuditLogRecord, 'id' | 'createdAt'>): Promise<AuditLogRecord> {
    const row = await this.prisma.auditLog.create({
      data: { ...input, metadataJson: input.metadataJson as Prisma.InputJsonValue },
    });
    return { ...row, metadataJson: (row.metadataJson ?? {}) as Record<string, unknown> };
  }

  async createConversation(input: {
    workspaceId: string;
    projectId?: string | null;
    type: ConversationTypeValue;
    name?: string | null;
    memberIds: string[];
  }): Promise<ConversationRecord> {
    return this.prisma.conversation.create({
      data: {
        workspaceId: input.workspaceId,
        projectId: input.projectId ?? null,
        type: input.type,
        name: input.name ?? null,
        members: { createMany: { data: [...new Set(input.memberIds)].map((userId) => ({ userId })), skipDuplicates: true } },
      },
    });
  }

  async findConversationById(id: string): Promise<ConversationRecord | null> {
    return this.prisma.conversation.findUnique({ where: { id } });
  }

  async findConversationMember(conversationId: string, userId: string): Promise<ConversationMemberRecord | null> {
    return this.prisma.conversationMember.findUnique({
      where: { conversationId_userId: { conversationId, userId } },
    });
  }

  async listUserConversations(workspaceId: string, userId: string) {
    const rows = await this.prisma.conversation.findMany({
      where: { workspaceId, members: { some: { userId } } },
      include: {
        members: true,
        messages: { where: { deletedAt: null }, orderBy: { createdAt: 'desc' }, take: 1 },
      },
      orderBy: { updatedAt: 'desc' },
    });
    const result = [];
    for (const c of rows) {
      const me = c.members.find((m) => m.userId === userId);
      const unreadCount = await this.prisma.message.count({
        where: {
          conversationId: c.id,
          deletedAt: null,
          senderId: { not: userId },
          ...(me?.lastReadAt ? { createdAt: { gt: me.lastReadAt } } : {}),
        },
      });
      result.push({
        id: c.id,
        workspaceId: c.workspaceId,
        projectId: c.projectId,
        type: c.type as ConversationTypeValue,
        name: c.name,
        createdAt: c.createdAt,
        updatedAt: c.updatedAt,
        unreadCount,
        memberIds: c.members.map((m) => m.userId),
        lastMessage: c.messages[0] ?? null,
      });
    }
    return result;
  }

  async createMessage(input: { conversationId: string; senderId: string; body: string }) {
    const msg = await this.prisma.message.create({
      data: input,
      include: { sender: true },
    });
    await this.prisma.conversation.update({ where: { id: input.conversationId }, data: { updatedAt: new Date() } });
    return msg;
  }

  async findMessageById(id: string): Promise<MessageRecord | null> {
    return this.prisma.message.findFirst({ where: { id, deletedAt: null } });
  }

  async listConversationMessages(conversationId: string, cursor?: string, limit = 50) {
    const rows = await this.prisma.message.findMany({
      where: { conversationId, deletedAt: null },
      include: { sender: true },
      orderBy: { createdAt: 'desc' },
      take: limit + 1,
      ...(cursor ? { cursor: { id: cursor }, skip: 1 } : {}),
    });
    const hasMore = rows.length > limit;
    const slice = hasMore ? rows.slice(0, limit) : rows;
    return { items: slice, nextCursor: hasMore && slice.length > 0 ? slice[slice.length - 1].id : null };
  }

  async updateMessage(id: string, body: string): Promise<MessageRecord> {
    return this.prisma.message.update({ where: { id }, data: { body, editedAt: new Date() } });
  }

  async softDeleteMessage(id: string): Promise<void> {
    await this.prisma.message.update({ where: { id }, data: { deletedAt: new Date() } });
  }

  async markConversationRead(conversationId: string, userId: string): Promise<void> {
    await this.prisma.conversationMember.updateMany({
      where: { conversationId, userId },
      data: { lastReadAt: new Date() },
    });
  }

  async createNotification(input: Omit<NotificationRecord, 'id' | 'createdAt' | 'isRead'>): Promise<NotificationRecord> {
    return this.prisma.notification.create({ data: input });
  }

  async listUserNotifications(userId: string, cursor?: string, limit = 30) {
    const [unreadCount, rows] = await Promise.all([
      this.prisma.notification.count({ where: { userId, isRead: false } }),
      this.prisma.notification.findMany({
        where: { userId },
        orderBy: { createdAt: 'desc' },
        take: limit + 1,
        ...(cursor ? { cursor: { id: cursor }, skip: 1 } : {}),
      }),
    ]);
    const hasMore = rows.length > limit;
    const items = hasMore ? rows.slice(0, limit) : rows;
    return { items, unreadCount, nextCursor: hasMore && items.length > 0 ? items[items.length - 1].id : null };
  }

  async markNotificationRead(id: string, userId: string): Promise<NotificationRecord | null> {
    const existing = await this.prisma.notification.findFirst({ where: { id, userId } });
    if (!existing) return null;
    return this.prisma.notification.update({ where: { id }, data: { isRead: true } });
  }

  async markAllNotificationsRead(userId: string): Promise<void> {
    await this.prisma.notification.updateMany({ where: { userId, isRead: false }, data: { isRead: true } });
  }

  async getNotificationPreference(userId: string): Promise<NotificationPreferenceRecord> {
    return this.prisma.notificationPreference.upsert({
      where: { userId },
      update: {},
      create: { userId },
    });
  }

  async updateNotificationPreference(
    userId: string,
    patch: Partial<Omit<NotificationPreferenceRecord, 'id' | 'userId'>>,
  ): Promise<NotificationPreferenceRecord> {
    return this.prisma.notificationPreference.upsert({
      where: { userId },
      update: patch,
      create: { userId, ...patch },
    });
  }
}

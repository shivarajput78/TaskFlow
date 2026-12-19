import { Errors } from '../../common/errors';
import { WorkspaceRoleType } from '../../common/rbac';
import { TaskFlowStore } from '../../database/store';
import { PriorityType, ProjectStatusType } from '../../database/types';
import { RealtimeEmitter } from '../../realtime/socketServer';
import { sanitizeUser } from '../auth/service';
import { WorkspaceService } from '../workspaces/service';

export class ProjectService {
  constructor(
    private readonly store: TaskFlowStore,
    private readonly workspaceService: WorkspaceService,
    private readonly realtime: RealtimeEmitter,
  ) {}

  private async enrichProject(projectId: string) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    const { items: tasks } = await this.store.listProjectTasks(project.id, { limit: 500 });
    const totalTasks = tasks.length;
    const completedTasks = tasks.filter((t) => t.status === 'DONE').length;
    const progressPercent = totalTasks > 0 ? Math.round((completedTasks / totalTasks) * 100) : 0;
    return {
      ...project,
      totalTasks,
      completedTasks,
      progressPercent,
    };
  }

  async listForWorkspace(workspaceId: string, userId: string, includeArchived = false) {
    await this.workspaceService.requireMembership(workspaceId, userId, 'workspace:read');
    const projects = await this.store.listWorkspaceProjects(workspaceId, includeArchived);
    return Promise.all(projects.map((p) => this.enrichProject(p.id)));
  }

  async create(
    workspaceId: string,
    userId: string,
    input: {
      name: string;
      description?: string | null;
      colorHex?: string;
      icon?: string;
      coverUrl?: string | null;
      status?: ProjectStatusType;
      priority?: PriorityType;
      startDate?: string | null;
      endDate?: string | null;
    },
  ) {
    await this.workspaceService.requireMembership(workspaceId, userId, 'project:create');
    const project = await this.store.createProject({
      workspaceId,
      ownerId: userId,
      name: input.name,
      description: input.description ?? null,
      colorHex: input.colorHex,
      icon: input.icon,
      coverUrl: input.coverUrl ?? null,
      status: input.status,
      priority: input.priority,
      startDate: input.startDate ? new Date(input.startDate) : null,
      endDate: input.endDate ? new Date(input.endDate) : null,
    });
    await this.store.createActivityLog({
      workspaceId,
      projectId: project.id,
      taskId: null,
      actorId: userId,
      action: 'project.created',
      metadataJson: { name: project.name },
    });
    const enriched = await this.enrichProject(project.id);
    this.realtime.emitToWorkspace(workspaceId, 'project:updated', enriched);
    return enriched;
  }

  async getById(projectId: string, userId: string) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    await this.workspaceService.requireMembership(project.workspaceId, userId, 'workspace:read');
    const members = await this.store.listProjectMembers(projectId);
    const enriched = await this.enrichProject(projectId);
    return {
      ...enriched,
      members: members.map((m) => ({
        userId: m.userId,
        role: m.role,
        user: sanitizeUser(m.user),
      })),
    };
  }

  async update(
    projectId: string,
    userId: string,
    patch: {
      name?: string;
      description?: string | null;
      colorHex?: string;
      icon?: string;
      coverUrl?: string | null;
      status?: ProjectStatusType;
      priority?: PriorityType;
      startDate?: string | null;
      endDate?: string | null;
      archived?: boolean;
    },
  ) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    await this.workspaceService.requireMembership(project.workspaceId, userId, 'project:update');

    const updated = await this.store.updateProject(projectId, {
      ...(patch.name !== undefined ? { name: patch.name } : {}),
      ...(patch.description !== undefined ? { description: patch.description } : {}),
      ...(patch.colorHex !== undefined ? { colorHex: patch.colorHex } : {}),
      ...(patch.icon !== undefined ? { icon: patch.icon } : {}),
      ...(patch.coverUrl !== undefined ? { coverUrl: patch.coverUrl } : {}),
      ...(patch.status !== undefined ? { status: patch.status } : {}),
      ...(patch.priority !== undefined ? { priority: patch.priority } : {}),
      ...(patch.startDate !== undefined ? { startDate: patch.startDate ? new Date(patch.startDate) : null } : {}),
      ...(patch.endDate !== undefined ? { endDate: patch.endDate ? new Date(patch.endDate) : null } : {}),
      ...(patch.archived !== undefined ? { archivedAt: patch.archived ? new Date() : null } : {}),
    });

    await this.store.createActivityLog({
      workspaceId: project.workspaceId,
      projectId,
      taskId: null,
      actorId: userId,
      action: 'project.updated',
      metadataJson: { name: updated.name, status: updated.status },
    });

    const enriched = await this.enrichProject(projectId);
    this.realtime.emitToWorkspace(project.workspaceId, 'project:updated', enriched);
    this.realtime.emitToProject(projectId, 'project:updated', enriched);
    return enriched;
  }

  async delete(projectId: string, userId: string) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    await this.workspaceService.requireMembership(project.workspaceId, userId, 'project:delete');
    await this.store.deleteProject(projectId);
  }

  async addMember(projectId: string, actorId: string, targetUserId: string, role: WorkspaceRoleType) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    await this.workspaceService.requireMembership(project.workspaceId, actorId, 'project:update');
    const targetWsMember = await this.store.findWorkspaceMember(project.workspaceId, targetUserId);
    if (!targetWsMember) throw Errors.badRequest('User must be a member of the workspace first');
    return this.store.upsertProjectMember(projectId, targetUserId, role);
  }

  async removeMember(projectId: string, actorId: string, targetUserId: string) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    await this.workspaceService.requireMembership(project.workspaceId, actorId, 'project:update');
    await this.store.removeProjectMember(projectId, targetUserId);
  }

  async listActivity(projectId: string, userId: string, cursor?: string, limit = 30) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    await this.workspaceService.requireMembership(project.workspaceId, userId, 'workspace:read');
    const res = await this.store.listActivityLogs({
      workspaceId: project.workspaceId,
      projectId,
      cursor,
      limit,
    });
    return {
      items: res.items.map((a) => ({
        ...a,
        actor: sanitizeUser(a.actor),
      })),
      nextCursor: res.nextCursor,
    };
  }
}

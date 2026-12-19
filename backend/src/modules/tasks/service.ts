import { Errors } from '../../common/errors';
import { TaskFilterOptions, TaskFlowStore } from '../../database/store';
import { PriorityType, TaskStatusType } from '../../database/types';
import { NotificationDispatcher } from '../../jobs/notificationDispatcher';
import { RealtimeEmitter } from '../../realtime/socketServer';
import { sanitizeUser } from '../auth/service';
import { WorkspaceService } from '../workspaces/service';

export class TaskService {
  constructor(
    private readonly store: TaskFlowStore,
    private readonly workspaceService: WorkspaceService,
    private readonly realtime: RealtimeEmitter,
    private readonly notifications: NotificationDispatcher,
  ) {}

  private async verifyProjectAccess(projectId: string, userId: string, permission?: Parameters<WorkspaceService['requireMembership']>[2]) {
    const project = await this.store.findProjectById(projectId);
    if (!project) throw Errors.notFound('Project not found');
    await this.workspaceService.requireMembership(project.workspaceId, userId, permission ?? 'workspace:read');
    return project;
  }

  private async verifyTaskAccess(taskId: string, userId: string, permission?: Parameters<WorkspaceService['requireMembership']>[2]) {
    const task = await this.store.findTaskById(taskId);
    if (!task) throw Errors.notFound('Task not found');
    await this.workspaceService.requireMembership(task.workspaceId, userId, permission ?? 'workspace:read');
    return task;
  }

  async listForProject(projectId: string, userId: string, filters: TaskFilterOptions) {
    await this.verifyProjectAccess(projectId, userId, 'workspace:read');
    return this.store.listProjectTasks(projectId, filters);
  }

  async listForWorkspace(workspaceId: string, userId: string, filters: TaskFilterOptions) {
    await this.workspaceService.requireMembership(workspaceId, userId, 'workspace:read');
    return this.store.listWorkspaceTasks(workspaceId, filters);
  }

  async create(
    projectId: string,
    userId: string,
    input: {
      title: string;
      description?: string | null;
      status?: TaskStatusType;
      priority?: PriorityType;
      position?: number;
      startDate?: string | null;
      dueDate?: string | null;
      estimatedMinutes?: number | null;
      recurrenceRule?: string | null;
      assigneeIds?: string[];
      labelIds?: string[];
      parentTaskId?: string | null;
    },
  ) {
    const project = await this.verifyProjectAccess(projectId, userId, 'task:create');

    if (input.assigneeIds?.length) {
      for (const uid of input.assigneeIds) {
        const m = await this.store.findWorkspaceMember(project.workspaceId, uid);
        if (!m) throw Errors.badRequest(`User ${uid} is not a member of this workspace`);
      }
    }

    const task = await this.store.createTask({
      workspaceId: project.workspaceId,
      projectId,
      parentTaskId: input.parentTaskId ?? null,
      creatorId: userId,
      title: input.title,
      description: input.description ?? null,
      status: input.status,
      priority: input.priority,
      position: input.position,
      startDate: input.startDate ? new Date(input.startDate) : null,
      dueDate: input.dueDate ? new Date(input.dueDate) : null,
      estimatedMinutes: input.estimatedMinutes ?? null,
      recurrenceRule: input.recurrenceRule ?? null,
      assigneeIds: input.assigneeIds,
      labelIds: input.labelIds,
    });

    await this.store.createActivityLog({
      workspaceId: project.workspaceId,
      projectId,
      taskId: task.id,
      actorId: userId,
      action: input.parentTaskId ? 'subtask.created' : 'task.created',
      metadataJson: { title: task.title, status: task.status },
    });

    for (const assigneeId of task.assigneeIds) {
      if (assigneeId !== userId) {
        await this.notifications.notifyUser({
          userId: assigneeId,
          workspaceId: project.workspaceId,
          type: 'TASK_ASSIGNED',
          title: 'New task assigned to you',
          body: task.title,
          entityType: 'TASK',
          entityId: task.id,
        });
      }
    }

    this.realtime.emitToProject(projectId, 'task:created', task);
    this.realtime.emitToWorkspace(project.workspaceId, 'task:created', task);
    return task;
  }

  async getById(taskId: string, userId: string) {
    const task = await this.verifyTaskAccess(taskId, userId, 'workspace:read');
    const [subtasks, comments, attachments, activity] = await Promise.all([
      this.store.listSubtasks(taskId),
      this.store.listTaskComments(taskId),
      this.store.listAttachments({ workspaceId: task.workspaceId, taskId }),
      this.store.listActivityLogs({ workspaceId: task.workspaceId, taskId, limit: 40 }),
    ]);

    return {
      ...task,
      subtasks,
      comments: comments.map((c) => ({ ...c, author: sanitizeUser(c.author) })),
      attachments,
      activity: activity.items.map((a) => ({ ...a, actor: sanitizeUser(a.actor) })),
    };
  }

  async update(
    taskId: string,
    userId: string,
    input: {
      version?: number;
      title?: string;
      description?: string | null;
      status?: TaskStatusType;
      priority?: PriorityType;
      position?: number;
      startDate?: string | null;
      dueDate?: string | null;
      estimatedMinutes?: number | null;
      actualMinutes?: number;
      recurrenceRule?: string | null;
      archived?: boolean;
      assigneeIds?: string[];
      labelIds?: string[];
    },
  ) {
    const existing = await this.verifyTaskAccess(taskId, userId, 'task:update');

    const statusChanged = input.status !== undefined && input.status !== existing.status;
    const completedAt =
      input.status === 'DONE'
        ? new Date()
        : input.status !== undefined
          ? null
          : existing.completedAt;

    const result = await this.store.updateTaskWithVersion(taskId, input.version, {
      ...(input.title !== undefined ? { title: input.title } : {}),
      ...(input.description !== undefined ? { description: input.description } : {}),
      ...(input.status !== undefined ? { status: input.status, completedAt } : {}),
      ...(input.priority !== undefined ? { priority: input.priority } : {}),
      ...(input.position !== undefined ? { position: input.position } : {}),
      ...(input.startDate !== undefined ? { startDate: input.startDate ? new Date(input.startDate) : null } : {}),
      ...(input.dueDate !== undefined ? { dueDate: input.dueDate ? new Date(input.dueDate) : null } : {}),
      ...(input.estimatedMinutes !== undefined ? { estimatedMinutes: input.estimatedMinutes } : {}),
      ...(input.actualMinutes !== undefined ? { actualMinutes: input.actualMinutes } : {}),
      ...(input.recurrenceRule !== undefined ? { recurrenceRule: input.recurrenceRule } : {}),
      ...(input.archived !== undefined ? { archivedAt: input.archived ? new Date() : null } : {}),
    });

    if (result.conflict) {
      throw Errors.conflict('Task was updated by another team member. Refresh to get the latest version.', {
        latestTask: result.latest,
      });
    }

    if (input.assigneeIds !== undefined) {
      await this.store.setTaskAssignees(taskId, input.assigneeIds);
    }
    if (input.labelIds !== undefined) {
      await this.store.setTaskLabels(taskId, input.labelIds);
    }

    const updated = (await this.store.findTaskById(taskId))!;
    await this.store.createActivityLog({
      workspaceId: existing.workspaceId,
      projectId: existing.projectId,
      taskId,
      actorId: userId,
      action: statusChanged ? 'task.status_changed' : 'task.updated',
      metadataJson: {
        fromStatus: existing.status,
        toStatus: updated.status,
        title: updated.title,
      },
    });

    if (statusChanged) {
      for (const watcherId of updated.watcherIds) {
        if (watcherId !== userId) {
          await this.notifications.notifyUser({
            userId: watcherId,
            workspaceId: existing.workspaceId,
            type: updated.status === 'DONE' ? 'TASK_COMPLETED' : 'TASK_STATUS_CHANGED',
            title: updated.status === 'DONE' ? 'Task completed' : 'Task status updated',
            body: `${updated.title} moved to ${updated.status}`,
            entityType: 'TASK',
            entityId: taskId,
          });
        }
      }
      this.realtime.emitToProject(existing.projectId, 'task:moved', updated);
    } else {
      this.realtime.emitToProject(existing.projectId, 'task:updated', updated);
    }
    this.realtime.emitToWorkspace(existing.workspaceId, 'task:updated', updated);

    return updated;
  }

  async bulkUpdate(
    projectId: string,
    userId: string,
    input: {
      taskIds: string[];
      status?: TaskStatusType;
      priority?: PriorityType;
      archived?: boolean;
    },
  ) {
    await this.verifyProjectAccess(projectId, userId, 'task:update');
    const updatedTasks = [];
    for (const tid of input.taskIds) {
      const task = await this.store.findTaskById(tid);
      if (!task || task.projectId !== projectId) continue;
      const res = await this.update(tid, userId, {
        status: input.status,
        priority: input.priority,
        archived: input.archived,
      });
      updatedTasks.push(res);
    }
    return updatedTasks;
  }

  async delete(taskId: string, userId: string) {
    const existing = await this.verifyTaskAccess(taskId, userId, 'task:delete');
    await this.store.deleteTask(taskId);
    this.realtime.emitToProject(existing.projectId, 'task:deleted', { taskId, projectId: existing.projectId });
    this.realtime.emitToWorkspace(existing.workspaceId, 'task:deleted', { taskId, projectId: existing.projectId });
  }

  async duplicate(taskId: string, userId: string) {
    const existing = await this.verifyTaskAccess(taskId, userId, 'task:create');
    const copy = await this.store.createTask({
      workspaceId: existing.workspaceId,
      projectId: existing.projectId,
      creatorId: userId,
      title: `${existing.title} (Copy)`,
      description: existing.description,
      status: 'TODO',
      priority: existing.priority,
      estimatedMinutes: existing.estimatedMinutes,
      assigneeIds: existing.assigneeIds,
      labelIds: existing.labelIds,
    });
    const subtasks = await this.store.listSubtasks(taskId);
    for (const sub of subtasks) {
      await this.store.createTask({
        workspaceId: existing.workspaceId,
        projectId: existing.projectId,
        parentTaskId: copy.id,
        creatorId: userId,
        title: sub.title,
        description: sub.description,
        status: 'TODO',
        priority: sub.priority,
      });
    }
    return this.store.findTaskById(copy.id);
  }

  async setAssignees(taskId: string, userId: string, assigneeIds: string[]) {
    const task = await this.verifyTaskAccess(taskId, userId, 'task:update');
    for (const uid of assigneeIds) {
      const m = await this.store.findWorkspaceMember(task.workspaceId, uid);
      if (!m) throw Errors.badRequest(`User ${uid} is not in workspace`);
    }
    await this.store.setTaskAssignees(taskId, assigneeIds);
    for (const uid of assigneeIds) {
      if (uid !== userId && !task.assigneeIds.includes(uid)) {
        await this.notifications.notifyUser({
          userId: uid,
          workspaceId: task.workspaceId,
          type: 'TASK_ASSIGNED',
          title: 'Task assigned to you',
          body: task.title,
          entityType: 'TASK',
          entityId: taskId,
        });
      }
    }
    const updated = (await this.store.findTaskById(taskId))!;
    this.realtime.emitToProject(task.projectId, 'task:updated', updated);
    return updated;
  }

  async addDependency(taskId: string, userId: string, dependsOnTaskId: string) {
    const task = await this.verifyTaskAccess(taskId, userId, 'task:update');
    if (taskId === dependsOnTaskId) throw Errors.badRequest('A task cannot depend on itself');
    const target = await this.store.findTaskById(dependsOnTaskId);
    if (!target || target.workspaceId !== task.workspaceId) {
      throw Errors.notFound('Dependency task not found in workspace');
    }
    await this.store.addTaskDependency(taskId, dependsOnTaskId);
    return this.store.findTaskById(taskId);
  }

  async removeDependency(taskId: string, userId: string, dependsOnTaskId: string) {
    await this.verifyTaskAccess(taskId, userId, 'task:update');
    await this.store.removeTaskDependency(taskId, dependsOnTaskId);
    return this.store.findTaskById(taskId);
  }

  async toggleWatcher(taskId: string, userId: string, watch: boolean) {
    await this.verifyTaskAccess(taskId, userId, 'workspace:read');
    if (watch) await this.store.addTaskWatcher(taskId, userId);
    else await this.store.removeTaskWatcher(taskId, userId);
    return this.store.findTaskById(taskId);
  }
}

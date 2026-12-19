import { Router, Request, Response, NextFunction } from 'express';
import { sendSuccess } from '../../common/http';
import { TaskFlowStore } from '../../database/store';
import { authenticate } from '../../middleware/auth';
import { sanitizeUser } from '../auth/service';
import { WorkspaceService } from '../workspaces/service';

export function createAnalyticsRouter(store: TaskFlowStore, workspaceService: WorkspaceService): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/workspaces/:workspaceId/analytics', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const userId = req.authUser!.userId;
      const workspaceId = req.params.workspaceId;
      await workspaceService.requireMembership(workspaceId, userId, 'workspace:read');

      const projectIdFilter = typeof req.query.projectId === 'string' ? req.query.projectId : undefined;

      const [projects, tasksRes, members, activityRes] = await Promise.all([
        store.listWorkspaceProjects(workspaceId, false),
        store.listWorkspaceTasks(workspaceId, { limit: 1000 }),
        store.listWorkspaceMembers(workspaceId),
        store.listActivityLogs({ workspaceId, projectId: projectIdFilter, limit: 15 }),
      ]);

      const tasks = projectIdFilter
        ? tasksRes.items.filter((t) => t.projectId === projectIdFilter)
        : tasksRes.items;

      const now = Date.now();
      const soonCutoff = now + 48 * 60 * 60 * 1000;

      const myTasks = tasks.filter((t) => t.assigneeIds.includes(userId));
      const createdByMe = tasks.filter((t) => t.creatorId === userId);
      const completedTasks = tasks.filter((t) => t.status === 'DONE');
      const overdueTasks = tasks.filter(
        (t) => t.status !== 'DONE' && t.dueDate && new Date(t.dueDate).getTime() < now,
      );
      const upcomingDeadlines = tasks.filter(
        (t) =>
          t.status !== 'DONE' &&
          t.dueDate &&
          new Date(t.dueDate).getTime() >= now &&
          new Date(t.dueDate).getTime() <= soonCutoff,
      );

      const statusDistribution: Record<string, number> = {
        BACKLOG: 0,
        TODO: 0,
        IN_PROGRESS: 0,
        IN_REVIEW: 0,
        BLOCKED: 0,
        DONE: 0,
      };
      const priorityDistribution: Record<string, number> = {
        LOW: 0,
        MEDIUM: 0,
        HIGH: 0,
        URGENT: 0,
      };

      for (const t of tasks) {
        statusDistribution[t.status] = (statusDistribution[t.status] ?? 0) + 1;
        priorityDistribution[t.priority] = (priorityDistribution[t.priority] ?? 0) + 1;
      }

      const teamWorkload = members.map((m) => {
        const assigned = tasks.filter((t) => t.assigneeIds.includes(m.userId));
        return {
          userId: m.userId,
          fullName: m.user.fullName,
          role: m.role,
          assignedCount: assigned.length,
          completedCount: assigned.filter((t) => t.status === 'DONE').length,
        };
      });

      const projectProgress = projects.map((p) => {
        const pTasks = tasksRes.items.filter((t) => t.projectId === p.id);
        const done = pTasks.filter((t) => t.status === 'DONE').length;
        return {
          projectId: p.id,
          name: p.name,
          colorHex: p.colorHex,
          status: p.status,
          totalTasks: pTasks.length,
          completedTasks: done,
          progressPercent: pTasks.length > 0 ? Math.round((done / pTasks.length) * 100) : 0,
        };
      });

      sendSuccess(res, {
        summary: {
          totalTasks: tasks.length,
          assignedToMeCount: myTasks.length,
          createdByMeCount: createdByMe.length,
          upcomingDeadlinesCount: upcomingDeadlines.length,
          overdueTasksCount: overdueTasks.length,
          completedTasksCount: completedTasks.length,
          activeProjectsCount: projects.filter((p) => p.status === 'ACTIVE').length,
        },
        statusDistribution,
        priorityDistribution,
        teamWorkload,
        projectProgress,
        myTasks: myTasks.slice(0, 20),
        upcomingDeadlines: upcomingDeadlines.slice(0, 20),
        overdueTasks: overdueTasks.slice(0, 20),
        recentActivity: activityRes.items.map((a) => ({ ...a, actor: sanitizeUser(a.actor) })),
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/workspaces/:workspaceId/search', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const workspaceId = req.params.workspaceId;
      await workspaceService.requireMembership(workspaceId, req.authUser!.userId, 'workspace:read');
      const q = String(req.query.q || '').trim().toLowerCase();
      if (!q) {
        return sendSuccess(res, { projects: [], tasks: [], members: [] });
      }
      const [projects, tasksRes, members] = await Promise.all([
        store.listWorkspaceProjects(workspaceId, false),
        store.listWorkspaceTasks(workspaceId, { search: q, limit: 25 }),
        store.listWorkspaceMembers(workspaceId),
      ]);

      sendSuccess(res, {
        projects: projects.filter(
          (p) => p.name.toLowerCase().includes(q) || (p.description?.toLowerCase().includes(q) ?? false),
        ),
        tasks: tasksRes.items,
        members: members
          .filter(
            (m) =>
              m.user.fullName.toLowerCase().includes(q) ||
              m.user.email.toLowerCase().includes(q),
          )
          .map((m) => ({ role: m.role, user: sanitizeUser(m.user) })),
      });
    } catch (err) {
      next(err);
    }
  });

  return router;
}

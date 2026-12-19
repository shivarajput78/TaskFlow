import { Router, Request, Response, NextFunction } from 'express';
import { z } from 'zod';
import { sendSuccess } from '../../common/http';
import { TaskFlowStore } from '../../database/store';
import { PriorityType, TaskStatusType } from '../../database/types';
import { authenticate } from '../../middleware/auth';
import { validate } from '../../middleware/validate';
import { WorkspaceService } from '../workspaces/service';
import { TaskService } from './service';

const taskStatusEnum = z.enum(['BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'BLOCKED', 'DONE']);
const priorityEnum = z.enum(['LOW', 'MEDIUM', 'HIGH', 'URGENT']);

const createTaskSchema = z.object({
  title: z.string().trim().min(1).max(200),
  description: z.string().trim().max(5000).nullable().optional(),
  status: taskStatusEnum.optional(),
  priority: priorityEnum.optional(),
  position: z.number().int().min(0).optional(),
  startDate: z.string().datetime().nullable().optional(),
  dueDate: z.string().datetime().nullable().optional(),
  estimatedMinutes: z.number().int().min(0).max(100000).nullable().optional(),
  recurrenceRule: z.string().trim().max(120).nullable().optional(),
  assigneeIds: z.array(z.string().uuid()).optional(),
  labelIds: z.array(z.string().uuid()).optional(),
  parentTaskId: z.string().uuid().nullable().optional(),
});

const updateTaskSchema = createTaskSchema.partial().extend({
  version: z.number().int().positive().optional(),
  actualMinutes: z.number().int().min(0).max(100000).optional(),
  archived: z.boolean().optional(),
});

const bulkUpdateSchema = z.object({
  taskIds: z.array(z.string().uuid()).min(1).max(100),
  status: taskStatusEnum.optional(),
  priority: priorityEnum.optional(),
  archived: z.boolean().optional(),
});

const assigneesSchema = z.object({
  assigneeIds: z.array(z.string().uuid()),
});

const dependencySchema = z.object({
  dependsOnTaskId: z.string().uuid(),
});

const createLabelSchema = z.object({
  name: z.string().trim().min(1).max(40),
  colorHex: z.string().regex(/^#[0-9A-Fa-f]{6}$/).default('#6366F1'),
});

export function createTasksRouter(
  taskService: TaskService,
  workspaceService: WorkspaceService,
  store: TaskFlowStore,
): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/workspaces/:workspaceId/labels', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await workspaceService.requireMembership(req.params.workspaceId, req.authUser!.userId, 'workspace:read');
      const labels = await store.listWorkspaceLabels(req.params.workspaceId);
      sendSuccess(res, labels);
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/workspaces/:workspaceId/labels',
    validate({ body: createLabelSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        await workspaceService.requireMembership(req.params.workspaceId, req.authUser!.userId, 'task:create');
        const label = await store.createLabel(req.params.workspaceId, req.body.name, req.body.colorHex);
        sendSuccess(res, label, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.get('/workspaces/:workspaceId/tasks', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const result = await taskService.listForWorkspace(req.params.workspaceId, req.authUser!.userId, {
        status: req.query.status as TaskStatusType | undefined,
        priority: req.query.priority as PriorityType | undefined,
        assigneeId: req.query.assigneeId as string | undefined,
        labelId: req.query.labelId as string | undefined,
        search: req.query.search as string | undefined,
        includeArchived: req.query.includeArchived === 'true',
        sortBy: req.query.sortBy as 'createdAt' | 'dueDate' | 'priority' | 'position' | undefined,
        sortOrder: req.query.sortOrder as 'asc' | 'desc' | undefined,
        cursor: req.query.cursor as string | undefined,
        limit: req.query.limit ? Number(req.query.limit) : 50,
      });
      sendSuccess(res, result.items, 200, { nextCursor: result.nextCursor });
    } catch (err) {
      next(err);
    }
  });

  router.get('/projects/:projectId/tasks', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const result = await taskService.listForProject(req.params.projectId, req.authUser!.userId, {
        status: req.query.status as TaskStatusType | undefined,
        priority: req.query.priority as PriorityType | undefined,
        assigneeId: req.query.assigneeId as string | undefined,
        labelId: req.query.labelId as string | undefined,
        search: req.query.search as string | undefined,
        includeArchived: req.query.includeArchived === 'true',
        sortBy: req.query.sortBy as 'createdAt' | 'dueDate' | 'priority' | 'position' | undefined,
        sortOrder: req.query.sortOrder as 'asc' | 'desc' | undefined,
        cursor: req.query.cursor as string | undefined,
        limit: req.query.limit ? Number(req.query.limit) : 50,
      });
      sendSuccess(res, result.items, 200, { nextCursor: result.nextCursor });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/projects/:projectId/tasks',
    validate({ body: createTaskSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const task = await taskService.create(req.params.projectId, req.authUser!.userId, req.body);
        sendSuccess(res, task, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.patch(
    '/projects/:projectId/tasks/bulk',
    validate({ body: bulkUpdateSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const tasks = await taskService.bulkUpdate(req.params.projectId, req.authUser!.userId, req.body);
        sendSuccess(res, tasks);
      } catch (err) {
        next(err);
      }
    },
  );

  router.get('/tasks/:taskId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const task = await taskService.getById(req.params.taskId, req.authUser!.userId);
      sendSuccess(res, task);
    } catch (err) {
      next(err);
    }
  });

  router.patch(
    '/tasks/:taskId',
    validate({ body: updateTaskSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const task = await taskService.update(req.params.taskId, req.authUser!.userId, req.body);
        sendSuccess(res, task);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/tasks/:taskId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await taskService.delete(req.params.taskId, req.authUser!.userId);
      sendSuccess(res, { deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/tasks/:taskId/duplicate', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const task = await taskService.duplicate(req.params.taskId, req.authUser!.userId);
      sendSuccess(res, task, 201);
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/tasks/:taskId/subtasks',
    validate({ body: createTaskSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const parent = await taskService.getById(req.params.taskId, req.authUser!.userId);
        const sub = await taskService.create(parent.projectId, req.authUser!.userId, {
          ...req.body,
          parentTaskId: parent.id,
        });
        sendSuccess(res, sub, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/tasks/:taskId/assignees',
    validate({ body: assigneesSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const task = await taskService.setAssignees(req.params.taskId, req.authUser!.userId, req.body.assigneeIds);
        sendSuccess(res, task);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/tasks/:taskId/dependencies',
    validate({ body: dependencySchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const task = await taskService.addDependency(
          req.params.taskId,
          req.authUser!.userId,
          req.body.dependsOnTaskId,
        );
        sendSuccess(res, task, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/tasks/:taskId/dependencies/:dependsOnTaskId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const task = await taskService.removeDependency(
        req.params.taskId,
        req.authUser!.userId,
        req.params.dependsOnTaskId,
      );
      sendSuccess(res, task);
    } catch (err) {
      next(err);
    }
  });

  router.post('/tasks/:taskId/watch', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const task = await taskService.toggleWatcher(req.params.taskId, req.authUser!.userId, true);
      sendSuccess(res, task);
    } catch (err) {
      next(err);
    }
  });

  router.delete('/tasks/:taskId/watch', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const task = await taskService.toggleWatcher(req.params.taskId, req.authUser!.userId, false);
      sendSuccess(res, task);
    } catch (err) {
      next(err);
    }
  });

  return router;
}

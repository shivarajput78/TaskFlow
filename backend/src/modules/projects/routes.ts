import { Router, Request, Response, NextFunction } from 'express';
import { z } from 'zod';
import { sendSuccess } from '../../common/http';
import { authenticate } from '../../middleware/auth';
import { validate } from '../../middleware/validate';
import { ProjectService } from './service';

const projectStatusEnum = z.enum(['PLANNING', 'ACTIVE', 'ON_HOLD', 'COMPLETED', 'ARCHIVED']);
const priorityEnum = z.enum(['LOW', 'MEDIUM', 'HIGH', 'URGENT']);

const createProjectSchema = z.object({
  name: z.string().trim().min(2).max(100),
  description: z.string().trim().max(2000).nullable().optional(),
  colorHex: z.string().regex(/^#[0-9A-Fa-f]{6}$/).optional(),
  icon: z.string().trim().max(40).optional(),
  coverUrl: z.string().url().max(500).nullable().optional(),
  status: projectStatusEnum.optional(),
  priority: priorityEnum.optional(),
  startDate: z.string().datetime().nullable().optional(),
  endDate: z.string().datetime().nullable().optional(),
});

const updateProjectSchema = createProjectSchema.partial().extend({
  archived: z.boolean().optional(),
});

const projectMemberSchema = z.object({
  userId: z.string().uuid(),
  role: z.enum(['ADMIN', 'MANAGER', 'MEMBER', 'GUEST']).default('MEMBER'),
});

export function createProjectsRouter(projectService: ProjectService): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/workspaces/:workspaceId/projects', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const includeArchived = req.query.includeArchived === 'true';
      const list = await projectService.listForWorkspace(req.params.workspaceId, req.authUser!.userId, includeArchived);
      sendSuccess(res, list);
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/workspaces/:workspaceId/projects',
    validate({ body: createProjectSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const project = await projectService.create(req.params.workspaceId, req.authUser!.userId, req.body);
        sendSuccess(res, project, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.get('/projects/:projectId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const project = await projectService.getById(req.params.projectId, req.authUser!.userId);
      sendSuccess(res, project);
    } catch (err) {
      next(err);
    }
  });

  router.patch(
    '/projects/:projectId',
    validate({ body: updateProjectSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const project = await projectService.update(req.params.projectId, req.authUser!.userId, req.body);
        sendSuccess(res, project);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/projects/:projectId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await projectService.delete(req.params.projectId, req.authUser!.userId);
      sendSuccess(res, { deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/projects/:projectId/members',
    validate({ body: projectMemberSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const m = await projectService.addMember(
          req.params.projectId,
          req.authUser!.userId,
          req.body.userId,
          req.body.role,
        );
        sendSuccess(res, m, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/projects/:projectId/members/:userId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await projectService.removeMember(req.params.projectId, req.authUser!.userId, req.params.userId);
      sendSuccess(res, { removed: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/projects/:projectId/activity', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const cursor = typeof req.query.cursor === 'string' ? req.query.cursor : undefined;
      const limit = req.query.limit ? Number(req.query.limit) : 30;
      const result = await projectService.listActivity(req.params.projectId, req.authUser!.userId, cursor, limit);
      sendSuccess(res, result.items, 200, { nextCursor: result.nextCursor });
    } catch (err) {
      next(err);
    }
  });

  return router;
}

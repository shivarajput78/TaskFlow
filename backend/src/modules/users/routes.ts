import { Router, Request, Response, NextFunction } from 'express';
import { z } from 'zod';
import { Errors } from '../../common/errors';
import { sendSuccess } from '../../common/http';
import { TaskFlowStore } from '../../database/store';
import { authenticate } from '../../middleware/auth';
import { validate } from '../../middleware/validate';
import { sanitizeUser } from '../auth/service';

const updateMeSchema = z.object({
  fullName: z.string().trim().min(2).max(100).optional(),
  jobTitle: z.string().trim().max(100).nullable().optional(),
  timezone: z.string().trim().max(64).optional(),
  avatarUrl: z.string().url().max(500).nullable().optional(),
});

export function createUsersRouter(store: TaskFlowStore): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/me', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const user = await store.findUserById(req.authUser!.userId);
      if (!user) throw Errors.notFound('User not found');
      const preferences = await store.getNotificationPreference(user.id);
      sendSuccess(res, { user: sanitizeUser(user), preferences });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/me', validate({ body: updateMeSchema }), async (req: Request, res: Response, next: NextFunction) => {
    try {
      const updated = await store.updateUser(req.authUser!.userId, req.body);
      sendSuccess(res, sanitizeUser(updated));
    } catch (err) {
      next(err);
    }
  });

  router.delete('/me', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await store.updateUser(req.authUser!.userId, { deletedAt: new Date() });
      await store.revokeAllUserRefreshTokens(req.authUser!.userId);
      sendSuccess(res, { deleted: true });
    } catch (err) {
      next(err);
    }
  });

  return router;
}

import { Router, Request, Response, NextFunction } from 'express';
import { z } from 'zod';
import { Errors } from '../../common/errors';
import { sendSuccess } from '../../common/http';
import { TaskFlowStore } from '../../database/store';
import { authenticate } from '../../middleware/auth';
import { validate } from '../../middleware/validate';

const updatePrefsSchema = z.object({
  pushEnabled: z.boolean().optional(),
  emailEnabled: z.boolean().optional(),
  taskAssigned: z.boolean().optional(),
  mentions: z.boolean().optional(),
  comments: z.boolean().optional(),
  dueSoon: z.boolean().optional(),
  chatMessages: z.boolean().optional(),
});

const deviceTokenSchema = z.object({
  token: z.string().min(10).max(512),
  platform: z.enum(['ANDROID', 'IOS', 'WEB']).default('ANDROID'),
});

export function createNotificationsRouter(store: TaskFlowStore): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const cursor = typeof req.query.cursor === 'string' ? req.query.cursor : undefined;
      const limit = req.query.limit ? Number(req.query.limit) : 30;
      const result = await store.listUserNotifications(req.authUser!.userId, cursor, limit);
      sendSuccess(res, { items: result.items, unreadCount: result.unreadCount }, 200, {
        nextCursor: result.nextCursor,
      });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/:notificationId/read', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const updated = await store.markNotificationRead(req.params.notificationId, req.authUser!.userId);
      if (!updated) throw Errors.notFound('Notification not found');
      sendSuccess(res, updated);
    } catch (err) {
      next(err);
    }
  });

  router.post('/read-all', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await store.markAllNotificationsRead(req.authUser!.userId);
      sendSuccess(res, { markedAllRead: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/preferences', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const prefs = await store.getNotificationPreference(req.authUser!.userId);
      sendSuccess(res, prefs);
    } catch (err) {
      next(err);
    }
  });

  router.patch(
    '/preferences',
    validate({ body: updatePrefsSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const prefs = await store.updateNotificationPreference(req.authUser!.userId, req.body);
        sendSuccess(res, prefs);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post('/devices', validate({ body: deviceTokenSchema }), async (req: Request, res: Response, next: NextFunction) => {
    try {
      const rec = await store.upsertDeviceToken(req.authUser!.userId, req.body.token, req.body.platform);
      sendSuccess(res, rec, 201);
    } catch (err) {
      next(err);
    }
  });

  router.delete('/devices', validate({ body: deviceTokenSchema.pick({ token: true }) }), async (req: Request, res: Response, next: NextFunction) => {
    try {
      await store.deleteDeviceToken(req.authUser!.userId, req.body.token);
      sendSuccess(res, { removed: true });
    } catch (err) {
      next(err);
    }
  });

  return router;
}

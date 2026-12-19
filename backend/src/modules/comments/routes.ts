import { Router, Request, Response, NextFunction } from 'express';
import { z } from 'zod';
import { Errors } from '../../common/errors';
import { sendSuccess } from '../../common/http';
import { TaskFlowStore } from '../../database/store';
import { NotificationDispatcher } from '../../jobs/notificationDispatcher';
import { authenticate } from '../../middleware/auth';
import { validate } from '../../middleware/validate';
import { RealtimeEmitter } from '../../realtime/socketServer';
import { sanitizeUser } from '../auth/service';
import { WorkspaceService } from '../workspaces/service';

const commentBodySchema = z.object({
  body: z.string().trim().min(1).max(4000),
  parentCommentId: z.string().uuid().nullable().optional(),
  mentions: z.array(z.string().uuid()).optional(),
});

const reactionSchema = z.object({
  emoji: z.string().trim().min(1).max(16),
});

export function createCommentsRouter(
  store: TaskFlowStore,
  workspaceService: WorkspaceService,
  realtime: RealtimeEmitter,
  notifications: NotificationDispatcher,
): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/tasks/:taskId/comments', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const task = await store.findTaskById(req.params.taskId);
      if (!task) throw Errors.notFound('Task not found');
      await workspaceService.requireMembership(task.workspaceId, req.authUser!.userId, 'workspace:read');
      const comments = await store.listTaskComments(task.id);
      sendSuccess(res, comments.map((c) => ({ ...c, author: sanitizeUser(c.author) })));
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/tasks/:taskId/comments',
    validate({ body: commentBodySchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const task = await store.findTaskById(req.params.taskId);
        if (!task) throw Errors.notFound('Task not found');
        await workspaceService.requireMembership(task.workspaceId, req.authUser!.userId, 'comment:create');

        const comment = await store.createComment({
          taskId: task.id,
          authorId: req.authUser!.userId,
          parentCommentId: req.body.parentCommentId ?? null,
          body: req.body.body,
          mentions: req.body.mentions ?? [],
        });

        await store.createActivityLog({
          workspaceId: task.workspaceId,
          projectId: task.projectId,
          taskId: task.id,
          actorId: req.authUser!.userId,
          action: 'comment.created',
          metadataJson: { commentId: comment.id },
        });

        const mentionedIds = new Set<string>(req.body.mentions ?? []);
        for (const uid of mentionedIds) {
          if (uid !== req.authUser!.userId) {
            await notifications.notifyUser({
              userId: uid,
              workspaceId: task.workspaceId,
              type: 'MENTION',
              title: `${req.authUser!.fullName} mentioned you`,
              body: req.body.body.slice(0, 120),
              entityType: 'TASK',
              entityId: task.id,
            });
          }
        }
        for (const watcherId of task.watcherIds) {
          if (watcherId !== req.authUser!.userId && !mentionedIds.has(watcherId)) {
            await notifications.notifyUser({
              userId: watcherId,
              workspaceId: task.workspaceId,
              type: 'COMMENT_RECEIVED',
              title: `New comment on ${task.title}`,
              body: req.body.body.slice(0, 120),
              entityType: 'TASK',
              entityId: task.id,
            });
          }
        }

        const author = await store.findUserById(req.authUser!.userId);
        const enriched = { ...comment, author: author ? sanitizeUser(author) : null, reactions: [] };
        realtime.emitToProject(task.projectId, 'comment:created', enriched);
        sendSuccess(res, enriched, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.patch(
    '/comments/:commentId',
    validate({ body: commentBodySchema.pick({ body: true, mentions: true }) }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const existing = await store.findCommentById(req.params.commentId);
        if (!existing) throw Errors.notFound('Comment not found');
        if (existing.authorId !== req.authUser!.userId) {
          throw Errors.forbidden('Only the comment author can edit this comment');
        }
        const updated = await store.updateComment(existing.id, req.body.body, req.body.mentions ?? existing.mentions);
        const task = await store.findTaskById(existing.taskId);
        if (task) realtime.emitToProject(task.projectId, 'comment:updated', updated);
        sendSuccess(res, updated);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/comments/:commentId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const existing = await store.findCommentById(req.params.commentId);
      if (!existing) throw Errors.notFound('Comment not found');
      const task = await store.findTaskById(existing.taskId);
      if (!task) throw Errors.notFound('Task not found');
      if (existing.authorId !== req.authUser!.userId) {
        await workspaceService.requireMembership(task.workspaceId, req.authUser!.userId, 'task:delete');
      }
      await store.softDeleteComment(existing.id);
      realtime.emitToProject(task.projectId, 'comment:deleted', { commentId: existing.id, taskId: task.id });
      sendSuccess(res, { deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/comments/:commentId/reactions',
    validate({ body: reactionSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const existing = await store.findCommentById(req.params.commentId);
        if (!existing) throw Errors.notFound('Comment not found');
        const task = await store.findTaskById(existing.taskId);
        if (!task) throw Errors.notFound('Task not found');
        await workspaceService.requireMembership(task.workspaceId, req.authUser!.userId, 'comment:create');
        const result = await store.toggleCommentReaction(existing.id, req.authUser!.userId, req.body.emoji);
        sendSuccess(res, result);
      } catch (err) {
        next(err);
      }
    },
  );

  return router;
}

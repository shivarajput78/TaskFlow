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

const createConversationSchema = z.object({
  type: z.enum(['DIRECT', 'GROUP', 'CHANNEL']),
  name: z.string().trim().min(1).max(80).nullable().optional(),
  projectId: z.string().uuid().nullable().optional(),
  memberIds: z.array(z.string().uuid()).min(1),
});

const sendMessageSchema = z.object({
  body: z.string().trim().min(1).max(4000),
});

export function createChatRouter(
  store: TaskFlowStore,
  workspaceService: WorkspaceService,
  realtime: RealtimeEmitter,
  notifications: NotificationDispatcher,
): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/workspaces/:workspaceId/conversations', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await workspaceService.requireMembership(req.params.workspaceId, req.authUser!.userId, 'workspace:read');
      const list = await store.listUserConversations(req.params.workspaceId, req.authUser!.userId);
      sendSuccess(res, list);
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/workspaces/:workspaceId/conversations',
    validate({ body: createConversationSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        await workspaceService.requireMembership(req.params.workspaceId, req.authUser!.userId, 'chat:send');
        const memberIds = [...new Set([req.authUser!.userId, ...req.body.memberIds])];
        for (const uid of memberIds) {
          const m = await store.findWorkspaceMember(req.params.workspaceId, uid);
          if (!m) throw Errors.badRequest(`User ${uid} is not a workspace member`);
        }
        const conv = await store.createConversation({
          workspaceId: req.params.workspaceId,
          projectId: req.body.projectId ?? null,
          type: req.body.type,
          name: req.body.name ?? null,
          memberIds,
        });
        sendSuccess(res, conv, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.get('/conversations/:conversationId/messages', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const member = await store.findConversationMember(req.params.conversationId, req.authUser!.userId);
      if (!member) throw Errors.forbidden('You are not a participant of this conversation');
      const cursor = typeof req.query.cursor === 'string' ? req.query.cursor : undefined;
      const limit = req.query.limit ? Number(req.query.limit) : 50;
      const resMsgs = await store.listConversationMessages(req.params.conversationId, cursor, limit);
      sendSuccess(
        res,
        resMsgs.items.map((m) => ({ ...m, sender: sanitizeUser(m.sender) })),
        200,
        { nextCursor: resMsgs.nextCursor },
      );
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/conversations/:conversationId/messages',
    validate({ body: sendMessageSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const conv = await store.findConversationById(req.params.conversationId);
        if (!conv) throw Errors.notFound('Conversation not found');
        const member = await store.findConversationMember(conv.id, req.authUser!.userId);
        if (!member) throw Errors.forbidden('You are not a participant of this conversation');

        const msg = await store.createMessage({
          conversationId: conv.id,
          senderId: req.authUser!.userId,
          body: req.body.body,
        });
        await store.markConversationRead(conv.id, req.authUser!.userId);

        const payload = { ...msg, sender: sanitizeUser(msg.sender) };
        realtime.emitToConversation(conv.id, 'chat:message', payload);

        const conversations = await store.listWorkspaceMembers(conv.workspaceId);
        for (const m of conversations) {
          if (m.userId !== req.authUser!.userId) {
            const participant = await store.findConversationMember(conv.id, m.userId);
            if (participant) {
              await notifications.notifyUser({
                userId: m.userId,
                workspaceId: conv.workspaceId,
                type: 'NEW_CHAT_MESSAGE',
                title: conv.name ? `#${conv.name}` : req.authUser!.fullName,
                body: req.body.body.slice(0, 120),
                entityType: 'CONVERSATION',
                entityId: conv.id,
              });
            }
          }
        }

        sendSuccess(res, payload, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.patch(
    '/messages/:messageId',
    validate({ body: sendMessageSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const msg = await store.findMessageById(req.params.messageId);
        if (!msg) throw Errors.notFound('Message not found');
        if (msg.senderId !== req.authUser!.userId) throw Errors.forbidden('Only sender can edit message');
        const updated = await store.updateMessage(msg.id, req.body.body);
        realtime.emitToConversation(msg.conversationId, 'chat:message_updated', updated);
        sendSuccess(res, updated);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/messages/:messageId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const msg = await store.findMessageById(req.params.messageId);
      if (!msg) throw Errors.notFound('Message not found');
      if (msg.senderId !== req.authUser!.userId) throw Errors.forbidden('Only sender can delete message');
      await store.softDeleteMessage(msg.id);
      realtime.emitToConversation(msg.conversationId, 'chat:message_deleted', {
        messageId: msg.id,
        conversationId: msg.conversationId,
      });
      sendSuccess(res, { deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/conversations/:conversationId/read', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const member = await store.findConversationMember(req.params.conversationId, req.authUser!.userId);
      if (!member) throw Errors.forbidden('Not a conversation participant');
      await store.markConversationRead(req.params.conversationId, req.authUser!.userId);
      realtime.emitToConversation(req.params.conversationId, 'chat:read', {
        conversationId: req.params.conversationId,
        userId: req.authUser!.userId,
        readAt: new Date().toISOString(),
      });
      sendSuccess(res, { read: true });
    } catch (err) {
      next(err);
    }
  });

  return router;
}

import http from 'http';
import { Server as SocketIOServer, Socket } from 'socket.io';
import { createAdapter } from '@socket.io/redis-adapter';
import { env } from '../config/env';
import { logger } from '../config/logger';
import { getRedis } from '../config/redis';
import { TaskFlowStore } from '../database/store';
import { verifyAccessToken } from '../utils/crypto';

export interface RealtimeEmitter {
  emitToUser(userId: string, event: string, payload: unknown): void;
  emitToWorkspace(workspaceId: string, event: string, payload: unknown): void;
  emitToProject(projectId: string, event: string, payload: unknown): void;
  emitToConversation(conversationId: string, event: string, payload: unknown): void;
  getOnlineUserIds(workspaceId: string): string[];
}

export function createRealtimeServer(httpServer: http.Server, store: TaskFlowStore): {
  io: SocketIOServer;
  emitter: RealtimeEmitter;
} {
  const io = new SocketIOServer(httpServer, {
    cors: {
      origin: env.corsOrigins,
      credentials: true,
    },
    pingTimeout: 20000,
    pingInterval: 25000,
  });

  const redis = getRedis();
  if (redis) {
    const subClient = redis.duplicate();
    Promise.all([redis.connect().catch(() => undefined), subClient.connect().catch(() => undefined)]).then(() => {
      if (redis.status === 'ready' && subClient.status === 'ready') {
        io.adapter(createAdapter(redis, subClient));
        logger.info('Socket.IO Redis adapter enabled');
      }
    });
  }

  const workspacePresence = new Map<string, Set<string>>();

  io.use((socket, next) => {
    const token =
      (socket.handshake.auth?.token as string | undefined) ||
      (socket.handshake.headers.authorization?.startsWith('Bearer ')
        ? socket.handshake.headers.authorization.slice('Bearer '.length).trim()
        : undefined);
    if (!token) {
      return next(new Error('UNAUTHORIZED'));
    }
    try {
      const payload = verifyAccessToken(token);
      socket.data.userId = payload.sub;
      socket.data.fullName = payload.fullName;
      return next();
    } catch {
      return next(new Error('UNAUTHORIZED'));
    }
  });

  io.on('connection', (socket: Socket) => {
    const userId = socket.data.userId as string;
    const joinedWorkspaces = new Set<string>();
    socket.join(`user:${userId}`);

    socket.on('join:workspace', async (workspaceId: string, ack?: (res: { ok: boolean; error?: string }) => void) => {
      if (typeof workspaceId !== 'string') return ack?.({ ok: false, error: 'INVALID_ID' });
      const member = await store.findWorkspaceMember(workspaceId, userId);
      if (!member) {
        return ack?.({ ok: false, error: 'FORBIDDEN' });
      }
      await socket.join(`workspace:${workspaceId}`);
      joinedWorkspaces.add(workspaceId);
      const set = workspacePresence.get(workspaceId) ?? new Set<string>();
      set.add(userId);
      workspacePresence.set(workspaceId, set);
      io.to(`workspace:${workspaceId}`).emit('presence:update', {
        workspaceId,
        onlineUserIds: [...set],
      });
      return ack?.({ ok: true });
    });

    socket.on('join:project', async (projectId: string, ack?: (res: { ok: boolean; error?: string }) => void) => {
      if (typeof projectId !== 'string') return ack?.({ ok: false, error: 'INVALID_ID' });
      const project = await store.findProjectById(projectId);
      if (!project) return ack?.({ ok: false, error: 'NOT_FOUND' });
      const member = await store.findWorkspaceMember(project.workspaceId, userId);
      if (!member) return ack?.({ ok: false, error: 'FORBIDDEN' });
      await socket.join(`project:${projectId}`);
      return ack?.({ ok: true });
    });

    socket.on('join:conversation', async (conversationId: string, ack?: (res: { ok: boolean; error?: string }) => void) => {
      if (typeof conversationId !== 'string') return ack?.({ ok: false, error: 'INVALID_ID' });
      const cm = await store.findConversationMember(conversationId, userId);
      if (!cm) return ack?.({ ok: false, error: 'FORBIDDEN' });
      await socket.join(`conversation:${conversationId}`);
      return ack?.({ ok: true });
    });

    socket.on('chat:typing', async (payload: { conversationId: string; isTyping: boolean }) => {
      if (!payload?.conversationId) return;
      const cm = await store.findConversationMember(payload.conversationId, userId);
      if (!cm) return;
      socket.to(`conversation:${payload.conversationId}`).emit('chat:typing', {
        conversationId: payload.conversationId,
        userId,
        fullName: socket.data.fullName,
        isTyping: Boolean(payload.isTyping),
      });
    });

    socket.on('disconnect', () => {
      for (const wsId of joinedWorkspaces) {
        const set = workspacePresence.get(wsId);
        if (set) {
          set.delete(userId);
          io.to(`workspace:${wsId}`).emit('presence:update', {
            workspaceId: wsId,
            onlineUserIds: [...set],
          });
        }
      }
    });
  });

  const emitter: RealtimeEmitter = {
    emitToUser: (userId, event, payload) => {
      io.to(`user:${userId}`).emit(event, payload);
    },
    emitToWorkspace: (workspaceId, event, payload) => {
      io.to(`workspace:${workspaceId}`).emit(event, payload);
    },
    emitToProject: (projectId, event, payload) => {
      io.to(`project:${projectId}`).emit(event, payload);
    },
    emitToConversation: (conversationId, event, payload) => {
      io.to(`conversation:${conversationId}`).emit(event, payload);
    },
    getOnlineUserIds: (workspaceId) => [...(workspacePresence.get(workspaceId) ?? [])],
  };

  return { io, emitter };
}

export const noopRealtimeEmitter: RealtimeEmitter = {
  emitToUser: () => undefined,
  emitToWorkspace: () => undefined,
  emitToProject: () => undefined,
  emitToConversation: () => undefined,
  getOnlineUserIds: () => [],
};

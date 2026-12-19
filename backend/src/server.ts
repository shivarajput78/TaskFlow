import http from 'http';
import { createApp } from './app';
import { env } from './config/env';
import { logger } from './config/logger';
import { disconnectPrisma, getPrisma } from './config/prisma';
import { disconnectRedis } from './config/redis';
import { PrismaTaskFlowStore } from './database/prismaStore';
import { createRealtimeServer } from './realtime/socketServer';

async function bootstrap() {
  const prisma = getPrisma();
  const store = new PrismaTaskFlowStore(prisma);

  // Create HTTP server first, attach Socket.IO, then mount Express app
  const placeholderApp = createApp(store);
  const httpServer = http.createServer(placeholderApp);
  const { io, emitter } = createRealtimeServer(httpServer, store);
  const app = createApp(store, emitter);
  httpServer.removeAllListeners('request');
  httpServer.on('request', app);

  httpServer.listen(env.PORT, () => {
    logger.info({ port: env.PORT, env: env.NODE_ENV }, 'TaskFlow API & Socket.IO server listening');
  });

  const shutdown = async (signal: string) => {
    logger.info({ signal }, 'Shutting down gracefully');
    io.close();
    httpServer.close(async () => {
      await disconnectRedis();
      await disconnectPrisma();
      process.exit(0);
    });
  };

  process.on('SIGINT', () => void shutdown('SIGINT'));
  process.on('SIGTERM', () => void shutdown('SIGTERM'));
}

bootstrap().catch((err) => {
  logger.error({ err }, 'Fatal startup error');
  process.exit(1);
});

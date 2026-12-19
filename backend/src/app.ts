import compression from 'compression';
import cors from 'cors';
import express from 'express';
import helmet from 'helmet';
import pinoHttp from 'pino-http';
import swaggerUi from 'swagger-ui-express';
import { Errors } from './common/errors';
import { sendSuccess } from './common/http';
import { env } from './config/env';
import { logger } from './config/logger';
import { openApiSpec } from './config/swagger';
import { TaskFlowStore } from './database/store';
import { NotificationDispatcher } from './jobs/notificationDispatcher';
import { apiRateLimiter } from './middleware/auth';
import { errorHandler } from './middleware/errorHandler';
import { requestIdMiddleware } from './middleware/requestId';
import { createAnalyticsRouter } from './modules/analytics/routes';
import { createAttachmentsRouter } from './modules/attachments/routes';
import { createAuthRouter } from './modules/auth/routes';
import { AuthService } from './modules/auth/service';
import { createChatRouter } from './modules/chat/routes';
import { createCommentsRouter } from './modules/comments/routes';
import { createNotificationsRouter } from './modules/notifications/routes';
import { createProjectsRouter } from './modules/projects/routes';
import { ProjectService } from './modules/projects/service';
import { createTasksRouter } from './modules/tasks/routes';
import { TaskService } from './modules/tasks/service';
import { createUsersRouter } from './modules/users/routes';
import { createWorkspacesRouter } from './modules/workspaces/routes';
import { WorkspaceService } from './modules/workspaces/service';
import { noopRealtimeEmitter, RealtimeEmitter } from './realtime/socketServer';

export function createApp(
  store: TaskFlowStore,
  realtime: RealtimeEmitter = noopRealtimeEmitter,
) {
  const app = express();

  if (env.TRUST_PROXY) {
    app.set('trust proxy', 1);
  }

  app.use(requestIdMiddleware);
  app.use(helmet());
  app.use(
    cors({
      origin: (origin, callback) => {
        if (!origin || env.corsOrigins.includes(origin)) {
          return callback(null, true);
        }
        return callback(Errors.forbidden('CORS origin not allowed'));
      },
      credentials: true,
    }),
  );
  app.use(compression());
  app.use(express.json({ limit: '2mb' }));
  app.use(express.urlencoded({ extended: true, limit: '2mb' }));

  if (env.NODE_ENV !== 'test') {
    app.use(pinoHttp({ logger }));
  }

  app.get('/health', (_req, res) => {
    sendSuccess(res, {
      status: 'ok',
      service: 'taskflow-api',
      timestamp: new Date().toISOString(),
    });
  });

  app.get('/api/docs.json', (_req, res) => res.json(openApiSpec));
  app.use('/api/docs', swaggerUi.serve, swaggerUi.setup(openApiSpec));

  const notifications = new NotificationDispatcher(store, realtime);
  const authService = new AuthService(store);
  const workspaceService = new WorkspaceService(store, realtime, notifications);
  const projectService = new ProjectService(store, workspaceService, realtime);
  const taskService = new TaskService(store, workspaceService, realtime, notifications);

  const apiV1 = express.Router();
  apiV1.use(apiRateLimiter);
  apiV1.use('/auth', createAuthRouter(authService));
  apiV1.use('/attachments', createAttachmentsRouter(store, workspaceService));
  apiV1.use('/users', createUsersRouter(store));
  apiV1.use('/workspaces', createWorkspacesRouter(workspaceService));
  apiV1.use('/notifications', createNotificationsRouter(store));
  apiV1.use('/', createProjectsRouter(projectService));
  apiV1.use('/', createTasksRouter(taskService, workspaceService, store));
  apiV1.use('/', createCommentsRouter(store, workspaceService, realtime, notifications));
  apiV1.use('/', createChatRouter(store, workspaceService, realtime, notifications));
  apiV1.use('/', createAnalyticsRouter(store, workspaceService));

  app.use('/api/v1', apiV1);

  app.use((_req, _res, next) => {
    next(Errors.notFound('Endpoint not found'));
  });

  app.use(errorHandler);
  return app;
}

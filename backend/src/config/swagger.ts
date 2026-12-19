export const openApiSpec = {
  openapi: '3.0.3',
  info: {
    title: 'TaskFlow Enterprise API',
    version: '1.0.0',
    description:
      'Multi-tenant project management, Kanban tasks, realtime collaboration, team chat, and analytics API.',
  },
  servers: [{ url: '/api/v1' }],
  components: {
    securitySchemes: {
      bearerAuth: {
        type: 'http',
        scheme: 'bearer',
        bearerFormat: 'JWT',
      },
    },
  },
  security: [{ bearerAuth: [] }],
  paths: {
    '/auth/register': { post: { summary: 'Register user account', tags: ['Auth'] } },
    '/auth/login': { post: { summary: 'Login with email & password', tags: ['Auth'] } },
    '/auth/refresh': { post: { summary: 'Rotate refresh token', tags: ['Auth'] } },
    '/auth/logout': { post: { summary: 'Logout current session', tags: ['Auth'] } },
    '/workspaces': {
      get: { summary: 'List workspaces for current user', tags: ['Workspaces'] },
      post: { summary: 'Create workspace', tags: ['Workspaces'] },
    },
    '/workspaces/{workspaceId}/projects': {
      get: { summary: 'List workspace projects', tags: ['Projects'] },
      post: { summary: 'Create project', tags: ['Projects'] },
    },
    '/projects/{projectId}/tasks': {
      get: { summary: 'List project tasks', tags: ['Tasks'] },
      post: { summary: 'Create task', tags: ['Tasks'] },
    },
    '/tasks/{taskId}': {
      get: { summary: 'Get task details', tags: ['Tasks'] },
      patch: { summary: 'Update task or Kanban status with optimistic version', tags: ['Tasks'] },
      delete: { summary: 'Delete task', tags: ['Tasks'] },
    },
    '/attachments/upload': { post: { summary: 'Upload protected file attachment', tags: ['Attachments'] } },
    '/workspaces/{workspaceId}/analytics': {
      get: { summary: 'Fetch workspace dashboard KPIs and charts', tags: ['Analytics'] },
    },
  },
};

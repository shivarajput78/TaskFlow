import request from 'supertest';
import { describe, expect, it } from 'vitest';
import { createApp } from '../app';
import { InMemoryTaskFlowStore } from '../database/memoryStore';

function setupTestApp() {
  const store = new InMemoryTaskFlowStore();
  const app = createApp(store);
  return { app, store };
}

async function registerUser(
  app: ReturnType<typeof createApp>,
  email: string,
  fullName: string,
  password = 'Password123',
) {
  const res = await request(app).post('/api/v1/auth/register').send({ email, password, fullName });
  expect(res.status).toBe(201);
  return res.body.data as {
    user: { id: string; email: string; fullName: string };
    accessToken: string;
    refreshToken: string;
  };
}

describe('TaskFlow API Security, RBAC, Concurrency & Workflows', () => {
  it('enforces refresh token rotation and revokes token family on reuse', async () => {
    const { app } = setupTestApp();
    const user = await registerUser(app, 'alice@acme.io', 'Alice Admin');

    const rotate1 = await request(app)
      .post('/api/v1/auth/refresh')
      .send({ refreshToken: user.refreshToken });
    expect(rotate1.status).toBe(200);
    const newRefresh = rotate1.body.data.refreshToken as string;
    expect(newRefresh).not.toBe(user.refreshToken);

    // Reusing old refresh token must fail and revoke family
    const replay = await request(app)
      .post('/api/v1/auth/refresh')
      .send({ refreshToken: user.refreshToken });
    expect(replay.status).toBe(401);

    // Subsequent use of rotated token from same compromised family is also rejected
    const afterCompromise = await request(app)
      .post('/api/v1/auth/refresh')
      .send({ refreshToken: newRefresh });
    expect(afterCompromise.status).toBe(401);
  });

  it('rejects unauthenticated and invalid bearer tokens', async () => {
    const { app } = setupTestApp();
    const noAuth = await request(app).get('/api/v1/workspaces');
    expect(noAuth.status).toBe(401);

    const badAuth = await request(app)
      .get('/api/v1/workspaces')
      .set('Authorization', 'Bearer invalid.jwt.token');
    expect(badAuth.status).toBe(401);
  });

  it('enforces strict workspace tenant isolation and RBAC roles', async () => {
    const { app } = setupTestApp();
    const userA = await registerUser(app, 'owner@alpha.io', 'Owner Alpha');
    const userB = await registerUser(app, 'intruder@beta.io', 'User Beta');

    const wsRes = await request(app)
      .post('/api/v1/workspaces')
      .set('Authorization', `Bearer ${userA.accessToken}`)
      .send({ name: 'Alpha Private Workspace' });
    expect(wsRes.status).toBe(201);
    const wsId = wsRes.body.data.id as string;

    const projRes = await request(app)
      .post(`/api/v1/workspaces/${wsId}/projects`)
      .set('Authorization', `Bearer ${userA.accessToken}`)
      .send({ name: 'Secret Launch' });
    expect(projRes.status).toBe(201);
    const projectId = projRes.body.data.id as string;

    // User B cannot view User A's workspace or project
    const intruderWs = await request(app)
      .get(`/api/v1/workspaces/${wsId}`)
      .set('Authorization', `Bearer ${userB.accessToken}`);
    expect(intruderWs.status).toBe(403);

    const intruderProj = await request(app)
      .get(`/api/v1/projects/${projectId}`)
      .set('Authorization', `Bearer ${userB.accessToken}`);
    expect(intruderProj.status).toBe(403);

    // Invite User B as MEMBER and accept
    const invRes = await request(app)
      .post(`/api/v1/workspaces/${wsId}/invitations`)
      .set('Authorization', `Bearer ${userA.accessToken}`)
      .send({ email: 'intruder@beta.io', role: 'MEMBER' });
    expect(invRes.status).toBe(201);
    const invToken = invRes.body.data.token as string;

    const acceptRes = await request(app)
      .post(`/api/v1/workspaces/invitations/${invToken}/accept`)
      .set('Authorization', `Bearer ${userB.accessToken}`);
    expect(acceptRes.status).toBe(200);

    // MEMBER cannot delete workspace (OWNER-only) or create projects (MANAGER+)
    const memberDeleteWs = await request(app)
      .delete(`/api/v1/workspaces/${wsId}`)
      .set('Authorization', `Bearer ${userB.accessToken}`);
    expect(memberDeleteWs.status).toBe(403);

    const memberCreateProject = await request(app)
      .post(`/api/v1/workspaces/${wsId}/projects`)
      .set('Authorization', `Bearer ${userB.accessToken}`)
      .send({ name: 'Unauthorized Project' });
    expect(memberCreateProject.status).toBe(403);
  });

  it('prevents silent overwrites on concurrent Kanban task updates using version checks', async () => {
    const { app } = setupTestApp();
    const owner = await registerUser(app, 'pm@taskflow.io', 'Product Manager');

    const ws = await request(app)
      .post('/api/v1/workspaces')
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .send({ name: 'Engineering' });
    const proj = await request(app)
      .post(`/api/v1/workspaces/${ws.body.data.id}/projects`)
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .send({ name: 'Mobile App' });

    const taskRes = await request(app)
      .post(`/api/v1/projects/${proj.body.data.id}/tasks`)
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .send({ title: 'Build Kanban Sync', status: 'TODO', priority: 'HIGH' });
    expect(taskRes.status).toBe(201);
    const taskId = taskRes.body.data.id as string;
    expect(taskRes.body.data.version).toBe(1);

    // First valid update with version 1 -> bumps to 2
    const move1 = await request(app)
      .patch(`/api/v1/tasks/${taskId}`)
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .send({ status: 'IN_PROGRESS', version: 1 });
    expect(move1.status).toBe(200);
    expect(move1.body.data.version).toBe(2);

    // Stale concurrent update still sending version 1 -> must fail with 409 Conflict
    const staleMove = await request(app)
      .patch(`/api/v1/tasks/${taskId}`)
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .send({ status: 'DONE', version: 1 });
    expect(staleMove.status).toBe(409);
  });

  it('protects file attachments with validation and tenant-scoped signed download URLs', async () => {
    const { app } = setupTestApp();
    const owner = await registerUser(app, 'files@alpha.io', 'Files Owner');
    const outsider = await registerUser(app, 'outsider@beta.io', 'Outsider');

    const ws = await request(app)
      .post('/api/v1/workspaces')
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .send({ name: 'Docs Space' });
    const wsId = ws.body.data.id as string;

    // Reject disallowed executable MIME types
    const badUpload = await request(app)
      .post('/api/v1/attachments/upload')
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .field('workspaceId', wsId)
      .attach('file', Buffer.from('echo pwned'), { filename: 'payload.sh', contentType: 'application/x-sh' });
    expect(badUpload.status).toBe(400);

    // Valid upload
    const okUpload = await request(app)
      .post('/api/v1/attachments/upload')
      .set('Authorization', `Bearer ${owner.accessToken}`)
      .field('workspaceId', wsId)
      .attach('file', Buffer.from('hello taskflow'), { filename: 'spec.txt', contentType: 'text/plain' });
    expect(okUpload.status).toBe(201);
    const attachmentId = okUpload.body.data.id as string;

    // Outsider cannot request signed download URL
    const outsiderDl = await request(app)
      .get(`/api/v1/attachments/${attachmentId}/download-url`)
      .set('Authorization', `Bearer ${outsider.accessToken}`);
    expect(outsiderDl.status).toBe(403);

    // Owner gets valid signed URL and can download
    const ownerDl = await request(app)
      .get(`/api/v1/attachments/${attachmentId}/download-url`)
      .set('Authorization', `Bearer ${owner.accessToken}`);
    expect(ownerDl.status).toBe(200);
    const signedPath = new URL(ownerDl.body.data.url as string).pathname;
    const fileRes = await request(app).get(signedPath);
    expect(fileRes.status).toBe(200);
    expect(fileRes.text).toBe('hello taskflow');
  });

  it('computes real dashboard analytics from persisted tasks and projects', async () => {
    const { app } = setupTestApp();
    const user = await registerUser(app, 'lead@taskflow.io', 'Tech Lead');
    const ws = await request(app)
      .post('/api/v1/workspaces')
      .set('Authorization', `Bearer ${user.accessToken}`)
      .send({ name: 'Analytics WS' });
    const wsId = ws.body.data.id as string;

    const proj = await request(app)
      .post(`/api/v1/workspaces/${wsId}/projects`)
      .set('Authorization', `Bearer ${user.accessToken}`)
      .send({ name: 'Core Platform' });
    const projectId = proj.body.data.id as string;

    await request(app)
      .post(`/api/v1/projects/${projectId}/tasks`)
      .set('Authorization', `Bearer ${user.accessToken}`)
      .send({ title: 'Task A', status: 'DONE', priority: 'HIGH', assigneeIds: [user.user.id] });

    await request(app)
      .post(`/api/v1/projects/${projectId}/tasks`)
      .set('Authorization', `Bearer ${user.accessToken}`)
      .send({
        title: 'Task B',
        status: 'IN_PROGRESS',
        priority: 'URGENT',
        dueDate: new Date(Date.now() - 3600_000).toISOString(),
        assigneeIds: [user.user.id],
      });

    const analytics = await request(app)
      .get(`/api/v1/workspaces/${wsId}/analytics`)
      .set('Authorization', `Bearer ${user.accessToken}`);
    expect(analytics.status).toBe(200);
    expect(analytics.body.data.summary.totalTasks).toBe(2);
    expect(analytics.body.data.summary.completedTasksCount).toBe(1);
    expect(analytics.body.data.summary.overdueTasksCount).toBe(1);
    expect(analytics.body.data.statusDistribution.DONE).toBe(1);
    expect(analytics.body.data.statusDistribution.IN_PROGRESS).toBe(1);
  });
});

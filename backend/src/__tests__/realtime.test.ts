import http from 'http';
import { io as ioc, Socket as ClientSocket } from 'socket.io-client';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../app';
import { InMemoryTaskFlowStore } from '../database/memoryStore';
import { createRealtimeServer } from '../realtime/socketServer';
import { signAccessToken } from '../utils/crypto';

describe('Socket.IO Realtime Authentication & Room Authorization', () => {
  let httpServer: http.Server;
  let port: number;
  let store: InMemoryTaskFlowStore;
  let userAId: string;
  let userBId: string;
  let workspaceAId: string;

  beforeAll(async () => {
    store = new InMemoryTaskFlowStore();
    const userA = await store.createUser({ email: 'a@ws.io', passwordHash: 'x', fullName: 'User A' });
    const userB = await store.createUser({ email: 'b@ws.io', passwordHash: 'x', fullName: 'User B' });
    userAId = userA.id;
    userBId = userB.id;
    const ws = await store.createWorkspace({ name: 'WS A', slug: 'ws-a', ownerId: userA.id });
    workspaceAId = ws.id;

    const app = createApp(store);
    httpServer = http.createServer(app);
    createRealtimeServer(httpServer, store);

    await new Promise<void>((resolve) => {
      httpServer.listen(0, () => {
        const addr = httpServer.address();
        port = typeof addr === 'object' && addr ? addr.port : 0;
        resolve();
      });
    });
  });

  afterAll(async () => {
    await new Promise<void>((resolve) => httpServer.close(() => resolve()));
  });

  it('rejects unauthenticated socket connections', async () => {
    const client = ioc(`http://127.0.0.1:${port}`, { transports: ['websocket'], reconnection: false });
    const err = await new Promise<Error>((resolve) => {
      client.on('connect_error', (e) => resolve(e));
    });
    expect(err.message).toContain('UNAUTHORIZED');
    client.close();
  });

  it('allows authorized members into workspace rooms and blocks outsiders', async () => {
    const tokenA = signAccessToken({ sub: userAId, email: 'a@ws.io', fullName: 'User A' });
    const tokenB = signAccessToken({ sub: userBId, email: 'b@ws.io', fullName: 'User B' });

    const clientA: ClientSocket = ioc(`http://127.0.0.1:${port}`, {
      transports: ['websocket'],
      auth: { token: tokenA },
    });
    const clientB: ClientSocket = ioc(`http://127.0.0.1:${port}`, {
      transports: ['websocket'],
      auth: { token: tokenB },
    });

    await Promise.all([
      new Promise<void>((r) => clientA.on('connect', () => r())),
      new Promise<void>((r) => clientB.on('connect', () => r())),
    ]);

    const ackA = await new Promise<{ ok: boolean; error?: string }>((resolve) => {
      clientA.emit('join:workspace', workspaceAId, resolve);
    });
    expect(ackA.ok).toBe(true);

    const ackB = await new Promise<{ ok: boolean; error?: string }>((resolve) => {
      clientB.emit('join:workspace', workspaceAId, resolve);
    });
    expect(ackB.ok).toBe(false);
    expect(ackB.error).toBe('FORBIDDEN');

    clientA.close();
    clientB.close();
  });
});

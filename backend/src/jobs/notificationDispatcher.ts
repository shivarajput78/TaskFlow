import admin from 'firebase-admin';
import { env } from '../config/env';
import { logger } from '../config/logger';
import { TaskFlowStore } from '../database/store';
import { NotificationTypeValue } from '../database/types';
import { RealtimeEmitter } from '../realtime/socketServer';

export class NotificationDispatcher {
  private fcmReady = false;

  constructor(
    private readonly store: TaskFlowStore,
    private readonly realtime: RealtimeEmitter,
  ) {
    if (env.FIREBASE_SERVICE_ACCOUNT_JSON && admin.apps.length === 0) {
      try {
        const cred = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON);
        admin.initializeApp({ credential: admin.credential.cert(cred) });
        this.fcmReady = true;
      } catch (err) {
        logger.warn({ err }, 'Invalid FIREBASE_SERVICE_ACCOUNT_JSON; push dispatch disabled');
      }
    } else if (admin.apps.length > 0) {
      this.fcmReady = true;
    }
  }

  async notifyUser(params: {
    userId: string;
    workspaceId?: string | null;
    type: NotificationTypeValue;
    title: string;
    body: string;
    entityType?: string | null;
    entityId?: string | null;
  }): Promise<void> {
    const prefs = await this.store.getNotificationPreference(params.userId);
    const allowed =
      (params.type === 'TASK_ASSIGNED' && prefs.taskAssigned) ||
      (params.type === 'MENTION' && prefs.mentions) ||
      (params.type === 'COMMENT_RECEIVED' && prefs.comments) ||
      ((params.type === 'TASK_DUE_SOON' || params.type === 'TASK_OVERDUE') && prefs.dueSoon) ||
      (params.type === 'NEW_CHAT_MESSAGE' && prefs.chatMessages) ||
      params.type === 'WORKSPACE_INVITATION' ||
      params.type === 'PROJECT_INVITATION' ||
      params.type === 'TASK_STATUS_CHANGED' ||
      params.type === 'TASK_COMPLETED';

    if (!allowed) return;

    const notif = await this.store.createNotification({
      userId: params.userId,
      workspaceId: params.workspaceId ?? null,
      type: params.type,
      title: params.title,
      body: params.body,
      entityType: params.entityType ?? null,
      entityId: params.entityId ?? null,
    });

    this.realtime.emitToUser(params.userId, 'notification:new', notif);

    if (this.fcmReady && prefs.pushEnabled) {
      const devices = await this.store.listUserDeviceTokens(params.userId);
      if (devices.length > 0) {
        const tokens = devices.map((d) => d.token);
        const resp = await admin
          .messaging()
          .sendEachForMulticast({
            tokens,
            notification: { title: params.title, body: params.body },
            data: {
              type: params.type,
              entityType: params.entityType ?? '',
              entityId: params.entityId ?? '',
              workspaceId: params.workspaceId ?? '',
            },
          })
          .catch((err) => {
            logger.warn({ err }, 'FCM multicast error');
            return null;
          });

        if (resp) {
          resp.responses.forEach((r, idx) => {
            if (!r.success && r.error?.code === 'messaging/registration-token-not-registered') {
              void this.store.deleteDeviceToken(params.userId, tokens[idx]);
            }
          });
        }
      }
    }
  }
}

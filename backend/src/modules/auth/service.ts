import { OAuth2Client } from 'google-auth-library';
import { v4 as uuidv4 } from 'uuid';
import { Errors } from '../../common/errors';
import { env } from '../../config/env';
import { TaskFlowStore } from '../../database/store';
import { UserRecord } from '../../database/types';
import {
  generateOpaqueToken,
  hashPassword,
  sha256,
  signAccessToken,
  verifyPassword,
} from '../../utils/crypto';
import { emailService } from '../../utils/email';

export function sanitizeUser(user: UserRecord) {
  return {
    id: user.id,
    email: user.email,
    fullName: user.fullName,
    jobTitle: user.jobTitle,
    timezone: user.timezone,
    avatarUrl: user.avatarUrl,
    emailVerified: user.emailVerified,
    createdAt: user.createdAt,
  };
}

export class AuthService {
  private readonly googleClient = env.GOOGLE_CLIENT_ID ? new OAuth2Client(env.GOOGLE_CLIENT_ID) : null;

  constructor(private readonly store: TaskFlowStore) {}

  private async issueTokenPair(user: UserRecord, deviceName: string, ipAddress?: string, familyId?: string) {
    const accessToken = signAccessToken({
      sub: user.id,
      email: user.email,
      fullName: user.fullName,
    });
    const rawRefreshToken = generateOpaqueToken(48);
    const expiresAt = new Date(Date.now() + env.JWT_REFRESH_EXPIRES_DAYS * 24 * 60 * 60 * 1000);
    await this.store.createRefreshToken({
      userId: user.id,
      tokenHash: sha256(rawRefreshToken),
      familyId: familyId ?? uuidv4(),
      deviceName,
      ipAddress: ipAddress ?? null,
      expiresAt,
    });
    return {
      accessToken,
      refreshToken: rawRefreshToken,
      expiresInSeconds: 900,
    };
  }

  async register(input: {
    email: string;
    password: string;
    fullName: string;
    jobTitle?: string;
    deviceName?: string;
    ipAddress?: string;
  }) {
    const existing = await this.store.findUserByEmail(input.email);
    if (existing) {
      throw Errors.conflict('An account with this email already exists');
    }

    const passwordHash = await hashPassword(input.password);
    const user = await this.store.createUser({
      email: input.email,
      passwordHash,
      fullName: input.fullName,
      jobTitle: input.jobTitle ?? null,
      emailVerified: false,
    });

    const verifyRaw = generateOpaqueToken(32);
    await this.store.createEmailActionToken({
      userId: user.id,
      type: 'VERIFY_EMAIL',
      tokenHash: sha256(verifyRaw),
      expiresAt: new Date(Date.now() + 24 * 60 * 60 * 1000),
    });

    await emailService.send({
      to: user.email,
      subject: 'Verify your TaskFlow email',
      text: `Welcome to TaskFlow! Verify your account with token: ${verifyRaw}`,
    });

    await this.store.createAuditLog({
      workspaceId: null,
      actorId: user.id,
      event: 'USER_REGISTERED',
      targetType: 'USER',
      targetId: user.id,
      ipAddress: input.ipAddress ?? null,
      metadataJson: {},
    });

    const tokens = await this.issueTokenPair(user, input.deviceName ?? 'Android App', input.ipAddress);
    return {
      user: sanitizeUser(user),
      ...tokens,
      ...(env.NODE_ENV !== 'production' ? { verificationToken: verifyRaw } : {}),
    };
  }

  async login(input: { email: string; password: string; deviceName?: string; ipAddress?: string }) {
    const user = await this.store.findUserByEmail(input.email);
    if (!user || !user.passwordHash) {
      throw Errors.unauthorized('Invalid email or password');
    }
    const valid = await verifyPassword(input.password, user.passwordHash);
    if (!valid) {
      throw Errors.unauthorized('Invalid email or password');
    }

    await this.store.createAuditLog({
      workspaceId: null,
      actorId: user.id,
      event: 'USER_LOGIN',
      targetType: 'USER',
      targetId: user.id,
      ipAddress: input.ipAddress ?? null,
      metadataJson: { deviceName: input.deviceName ?? 'Unknown' },
    });

    const tokens = await this.issueTokenPair(user, input.deviceName ?? 'Android App', input.ipAddress);
    return { user: sanitizeUser(user), ...tokens };
  }

  async loginWithGoogle(input: { idToken: string; deviceName?: string; ipAddress?: string }) {
    if (!this.googleClient || !env.GOOGLE_CLIENT_ID) {
      throw Errors.badRequest('Google OAuth is not configured on this server');
    }
    const ticket = await this.googleClient
      .verifyIdToken({ idToken: input.idToken, audience: env.GOOGLE_CLIENT_ID })
      .catch(() => null);
    const payload = ticket?.getPayload();
    if (!payload?.email || !payload.sub) {
      throw Errors.unauthorized('Invalid Google ID token');
    }

    let user = await this.store.findUserByEmail(payload.email);
    if (!user) {
      user = await this.store.createUser({
        email: payload.email,
        passwordHash: null,
        fullName: payload.name || payload.email.split('@')[0],
        googleSub: payload.sub,
        emailVerified: Boolean(payload.email_verified),
      });
    }
    const tokens = await this.issueTokenPair(user, input.deviceName ?? 'Google OAuth', input.ipAddress);
    return { user: sanitizeUser(user), ...tokens };
  }

  async refresh(input: { refreshToken: string; deviceName?: string; ipAddress?: string }) {
    const hash = sha256(input.refreshToken);
    const existing = await this.store.findRefreshTokenByHash(hash);
    if (!existing) {
      throw Errors.unauthorized('Invalid refresh token');
    }
    if (existing.revokedAt) {
      // Reuse of rotated token detected: revoke entire family
      await this.store.revokeRefreshTokenFamily(existing.familyId);
      throw Errors.unauthorized('Refresh token has been revoked');
    }
    if (existing.expiresAt.getTime() <= Date.now()) {
      throw Errors.unauthorized('Refresh token expired');
    }

    const user = await this.store.findUserById(existing.userId);
    if (!user) {
      throw Errors.unauthorized('Account not found');
    }

    await this.store.revokeRefreshToken(existing.id);
    const tokens = await this.issueTokenPair(
      user,
      input.deviceName ?? existing.deviceName,
      input.ipAddress,
      existing.familyId,
    );
    return { user: sanitizeUser(user), ...tokens };
  }

  async logout(refreshToken: string) {
    const existing = await this.store.findRefreshTokenByHash(sha256(refreshToken));
    if (existing) {
      await this.store.revokeRefreshToken(existing.id);
    }
  }

  async logoutAll(userId: string) {
    await this.store.revokeAllUserRefreshTokens(userId);
  }

  async listSessions(userId: string) {
    const list = await this.store.listActiveRefreshTokens(userId);
    return list.map((s) => ({
      id: s.id,
      deviceName: s.deviceName,
      ipAddress: s.ipAddress,
      createdAt: s.createdAt,
      expiresAt: s.expiresAt,
    }));
  }

  async revokeSession(userId: string, sessionId: string) {
    const sessions = await this.store.listActiveRefreshTokens(userId);
    const target = sessions.find((s) => s.id === sessionId);
    if (!target) throw Errors.notFound('Session not found');
    await this.store.revokeRefreshToken(target.id);
  }

  async verifyEmail(token: string) {
    const rec = await this.store.findEmailActionTokenByHash(sha256(token));
    if (!rec || rec.type !== 'VERIFY_EMAIL' || rec.usedAt || rec.expiresAt.getTime() <= Date.now()) {
      throw Errors.badRequest('Invalid or expired verification token');
    }
    await this.store.markEmailActionTokenUsed(rec.id);
    const user = await this.store.updateUser(rec.userId, { emailVerified: true });
    return { user: sanitizeUser(user) };
  }

  async forgotPassword(email: string) {
    const user = await this.store.findUserByEmail(email);
    if (!user) return { sent: true };

    const raw = generateOpaqueToken(32);
    await this.store.createEmailActionToken({
      userId: user.id,
      type: 'RESET_PASSWORD',
      tokenHash: sha256(raw),
      expiresAt: new Date(Date.now() + 60 * 60 * 1000),
    });

    await emailService.send({
      to: user.email,
      subject: 'Reset your TaskFlow password',
      text: `Use this reset token within 1 hour: ${raw}`,
    });

    return {
      sent: true,
      ...(env.NODE_ENV !== 'production' ? { resetToken: raw } : {}),
    };
  }

  async resetPassword(token: string, newPassword: string) {
    const rec = await this.store.findEmailActionTokenByHash(sha256(token));
    if (!rec || rec.type !== 'RESET_PASSWORD' || rec.usedAt || rec.expiresAt.getTime() <= Date.now()) {
      throw Errors.badRequest('Invalid or expired reset token');
    }
    const passwordHash = await hashPassword(newPassword);
    await this.store.markEmailActionTokenUsed(rec.id);
    await this.store.updateUser(rec.userId, { passwordHash });
    await this.store.revokeAllUserRefreshTokens(rec.userId);
  }

  async changePassword(userId: string, currentPassword: string, newPassword: string) {
    const user = await this.store.findUserById(userId);
    if (!user || !user.passwordHash) throw Errors.badRequest('Password login is not enabled for this account');
    const valid = await verifyPassword(currentPassword, user.passwordHash);
    if (!valid) throw Errors.unauthorized('Current password is incorrect');
    const passwordHash = await hashPassword(newPassword);
    await this.store.updateUser(userId, { passwordHash });
    await this.store.revokeAllUserRefreshTokens(userId);
  }
}

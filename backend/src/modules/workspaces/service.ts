import { Errors } from '../../common/errors';
import { hasPermission, ROLE_RANK, WorkspacePermission, WorkspaceRoleType } from '../../common/rbac';
import { TaskFlowStore } from '../../database/store';
import { NotificationDispatcher } from '../../jobs/notificationDispatcher';
import { RealtimeEmitter } from '../../realtime/socketServer';
import { generateOpaqueToken, sha256 } from '../../utils/crypto';
import { emailService } from '../../utils/email';
import { sanitizeUser } from '../auth/service';
import { env } from '../../config/env';

export class WorkspaceService {
  constructor(
    private readonly store: TaskFlowStore,
    private readonly realtime: RealtimeEmitter,
    private readonly notifications: NotificationDispatcher,
  ) {}

  async requireMembership(workspaceId: string, userId: string, permission?: WorkspacePermission) {
    const ws = await this.store.findWorkspaceById(workspaceId);
    if (!ws) throw Errors.notFound('Workspace not found');
    const member = await this.store.findWorkspaceMember(workspaceId, userId);
    if (!member) throw Errors.forbidden('You do not have access to this workspace');
    if (permission && !hasPermission(member.role, permission)) {
      throw Errors.forbidden('Your role lacks permission for this workspace action');
    }
    return { workspace: ws, member };
  }

  async listMine(userId: string) {
    const rows = await this.store.listUserWorkspaces(userId);
    return rows.map((r) => ({ ...r.workspace, myRole: r.role }));
  }

  async create(userId: string, input: { name: string; description?: string }) {
    const baseSlug = input.name
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-|-$/g, '') || 'workspace';
    let slug = baseSlug;
    let attempt = 1;
    while (await this.store.findWorkspaceBySlug(slug)) {
      attempt += 1;
      slug = `${baseSlug}-${attempt}`;
    }

    const ws = await this.store.createWorkspace({
      name: input.name,
      slug,
      description: input.description ?? null,
      ownerId: userId,
    });
    await this.store.createActivityLog({
      workspaceId: ws.id,
      projectId: null,
      taskId: null,
      actorId: userId,
      action: 'workspace.created',
      metadataJson: { name: ws.name },
    });
    return { ...ws, myRole: 'OWNER' as WorkspaceRoleType };
  }

  async getById(workspaceId: string, userId: string) {
    const { workspace, member } = await this.requireMembership(workspaceId, userId, 'workspace:read');
    return { ...workspace, myRole: member.role };
  }

  async update(
    workspaceId: string,
    userId: string,
    patch: { name?: string; description?: string | null; settingsJson?: Record<string, unknown> },
  ) {
    await this.requireMembership(workspaceId, userId, 'workspace:update');
    return this.store.updateWorkspace(workspaceId, patch);
  }

  async delete(workspaceId: string, userId: string) {
    await this.requireMembership(workspaceId, userId, 'workspace:delete');
    await this.store.updateWorkspace(workspaceId, { deletedAt: new Date() });
    await this.store.createAuditLog({
      workspaceId,
      actorId: userId,
      event: 'WORKSPACE_DELETED',
      targetType: 'WORKSPACE',
      targetId: workspaceId,
      ipAddress: null,
      metadataJson: {},
    });
  }

  async transferOwnership(workspaceId: string, currentOwnerId: string, newOwnerUserId: string) {
    await this.requireMembership(workspaceId, currentOwnerId, 'workspace:transfer');
    if (currentOwnerId === newOwnerUserId) throw Errors.badRequest('User is already the workspace owner');
    const targetMember = await this.store.findWorkspaceMember(workspaceId, newOwnerUserId);
    if (!targetMember) throw Errors.badRequest('Target user must already be a member of this workspace');

    await this.store.upsertWorkspaceMember(workspaceId, newOwnerUserId, 'OWNER');
    await this.store.upsertWorkspaceMember(workspaceId, currentOwnerId, 'ADMIN');
    const updated = await this.store.updateWorkspace(workspaceId, { ownerId: newOwnerUserId });
    await this.store.createAuditLog({
      workspaceId,
      actorId: currentOwnerId,
      event: 'WORKSPACE_OWNERSHIP_TRANSFERRED',
      targetType: 'WORKSPACE',
      targetId: workspaceId,
      ipAddress: null,
      metadataJson: { newOwnerUserId },
    });
    return updated;
  }

  async leave(workspaceId: string, userId: string) {
    const { member } = await this.requireMembership(workspaceId, userId, 'workspace:read');
    if (member.role === 'OWNER') {
      throw Errors.badRequest('Workspace owner must transfer ownership before leaving');
    }
    await this.store.removeWorkspaceMember(workspaceId, userId);
  }

  async listMembers(workspaceId: string, userId: string) {
    await this.requireMembership(workspaceId, userId, 'workspace:read');
    const members = await this.store.listWorkspaceMembers(workspaceId);
    const onlineSet = new Set(this.realtime.getOnlineUserIds(workspaceId));
    return members.map((m) => ({
      id: m.id,
      workspaceId: m.workspaceId,
      role: m.role,
      joinedAt: m.joinedAt,
      online: onlineSet.has(m.userId),
      user: sanitizeUser(m.user),
    }));
  }

  async updateMemberRole(workspaceId: string, actorId: string, targetUserId: string, role: WorkspaceRoleType) {
    const { member: actor } = await this.requireMembership(workspaceId, actorId, 'member:manage');
    const target = await this.store.findWorkspaceMember(workspaceId, targetUserId);
    if (!target) throw Errors.notFound('Member not found');
    if (target.role === 'OWNER') throw Errors.forbidden('Cannot modify the workspace owner role');
    if (ROLE_RANK[actor.role] <= ROLE_RANK[target.role] && actor.role !== 'OWNER') {
      throw Errors.forbidden('Cannot modify role of a peer or higher-ranked member');
    }
    return this.store.upsertWorkspaceMember(workspaceId, targetUserId, role);
  }

  async removeMember(workspaceId: string, actorId: string, targetUserId: string) {
    const { member: actor } = await this.requireMembership(workspaceId, actorId, 'member:manage');
    const target = await this.store.findWorkspaceMember(workspaceId, targetUserId);
    if (!target) throw Errors.notFound('Member not found');
    if (target.role === 'OWNER') throw Errors.forbidden('Cannot remove the workspace owner');
    if (ROLE_RANK[actor.role] <= ROLE_RANK[target.role] && actor.role !== 'OWNER') {
      throw Errors.forbidden('Cannot remove a peer or higher-ranked member');
    }
    await this.store.removeWorkspaceMember(workspaceId, targetUserId);
  }

  async inviteMember(workspaceId: string, actorId: string, email: string, role: WorkspaceRoleType) {
    const { workspace } = await this.requireMembership(workspaceId, actorId, 'member:invite');
    const existingUser = await this.store.findUserByEmail(email);
    if (existingUser) {
      const existingMember = await this.store.findWorkspaceMember(workspaceId, existingUser.id);
      if (existingMember) throw Errors.conflict('User is already a member of this workspace');
    }

    const rawToken = generateOpaqueToken(32);
    const inv = await this.store.createInvitation({
      workspaceId,
      email,
      role,
      invitedById: actorId,
      tokenHash: sha256(rawToken),
      expiresAt: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000),
    });

    await emailService.send({
      to: email,
      subject: `You're invited to ${workspace.name} on TaskFlow`,
      text: `Join ${workspace.name} as ${role}. Invitation token: ${rawToken}`,
    });

    if (existingUser) {
      await this.notifications.notifyUser({
        userId: existingUser.id,
        workspaceId,
        type: 'WORKSPACE_INVITATION',
        title: `Invited to ${workspace.name}`,
        body: `You have been invited to join ${workspace.name} as ${role}.`,
        entityType: 'INVITATION',
        entityId: inv.id,
      });
    }

    return {
      ...inv,
      ...(env.NODE_ENV !== 'production' ? { token: rawToken } : {}),
    };
  }

  async listWorkspaceInvitations(workspaceId: string, actorId: string) {
    await this.requireMembership(workspaceId, actorId, 'member:invite');
    return this.store.listWorkspaceInvitations(workspaceId);
  }

  async revokeInvitation(workspaceId: string, actorId: string, invitationId: string) {
    await this.requireMembership(workspaceId, actorId, 'member:manage');
    const inv = await this.store.findInvitationById(invitationId);
    if (!inv || inv.workspaceId !== workspaceId) throw Errors.notFound('Invitation not found');
    return this.store.updateInvitationStatus(invitationId, 'REVOKED');
  }

  async listMyPendingInvitations(userId: string) {
    const user = await this.store.findUserById(userId);
    if (!user) throw Errors.notFound('User not found');
    return this.store.listUserPendingInvitations(user.email);
  }

  async respondToInvitation(token: string, userId: string, accept: boolean) {
    const user = await this.store.findUserById(userId);
    if (!user) throw Errors.notFound('User not found');
    const inv = await this.store.findInvitationByTokenHash(sha256(token));
    if (!inv) throw Errors.notFound('Invitation not found');
    if (inv.email.toLowerCase() !== user.email.toLowerCase()) {
      throw Errors.forbidden('This invitation belongs to a different email address');
    }
    if (inv.status !== 'PENDING' || inv.expiresAt.getTime() <= Date.now()) {
      throw Errors.badRequest('Invitation is no longer active');
    }

    if (accept) {
      await this.store.upsertWorkspaceMember(inv.workspaceId, user.id, inv.role);
      await this.store.updateInvitationStatus(inv.id, 'ACCEPTED');
      this.realtime.emitToWorkspace(inv.workspaceId, 'member:joined', {
        workspaceId: inv.workspaceId,
        user: sanitizeUser(user),
        role: inv.role,
      });
      return { status: 'ACCEPTED', workspaceId: inv.workspaceId };
    } else {
      await this.store.updateInvitationStatus(inv.id, 'REJECTED');
      return { status: 'REJECTED', workspaceId: inv.workspaceId };
    }
  }
}

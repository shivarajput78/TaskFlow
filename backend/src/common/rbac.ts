export type WorkspaceRoleType = 'OWNER' | 'ADMIN' | 'MANAGER' | 'MEMBER' | 'GUEST';

export type WorkspacePermission =
  | 'workspace:read'
  | 'workspace:update'
  | 'workspace:delete'
  | 'workspace:transfer'
  | 'member:invite'
  | 'member:manage'
  | 'project:create'
  | 'project:update'
  | 'project:delete'
  | 'task:create'
  | 'task:update'
  | 'task:delete'
  | 'comment:create'
  | 'attachment:upload'
  | 'chat:send';

const ROLE_PERMISSIONS: Record<WorkspaceRoleType, Set<WorkspacePermission>> = {
  OWNER: new Set([
    'workspace:read',
    'workspace:update',
    'workspace:delete',
    'workspace:transfer',
    'member:invite',
    'member:manage',
    'project:create',
    'project:update',
    'project:delete',
    'task:create',
    'task:update',
    'task:delete',
    'comment:create',
    'attachment:upload',
    'chat:send',
  ]),
  ADMIN: new Set([
    'workspace:read',
    'workspace:update',
    'member:invite',
    'member:manage',
    'project:create',
    'project:update',
    'project:delete',
    'task:create',
    'task:update',
    'task:delete',
    'comment:create',
    'attachment:upload',
    'chat:send',
  ]),
  MANAGER: new Set([
    'workspace:read',
    'member:invite',
    'project:create',
    'project:update',
    'project:delete',
    'task:create',
    'task:update',
    'task:delete',
    'comment:create',
    'attachment:upload',
    'chat:send',
  ]),
  MEMBER: new Set([
    'workspace:read',
    'task:create',
    'task:update',
    'comment:create',
    'attachment:upload',
    'chat:send',
  ]),
  GUEST: new Set(['workspace:read', 'comment:create', 'chat:send']),
};

export function hasPermission(role: WorkspaceRoleType, permission: WorkspacePermission): boolean {
  return ROLE_PERMISSIONS[role]?.has(permission) ?? false;
}

export const ROLE_RANK: Record<WorkspaceRoleType, number> = {
  OWNER: 5,
  ADMIN: 4,
  MANAGER: 3,
  MEMBER: 2,
  GUEST: 1,
};

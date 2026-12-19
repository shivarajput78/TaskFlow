import { z } from 'zod';

export const workspaceRoleEnum = z.enum(['OWNER', 'ADMIN', 'MANAGER', 'MEMBER', 'GUEST']);

export const createWorkspaceSchema = z.object({
  name: z.string().trim().min(2).max(80),
  description: z.string().trim().max(400).optional(),
});

export const updateWorkspaceSchema = z.object({
  name: z.string().trim().min(2).max(80).optional(),
  description: z.string().trim().max(400).nullable().optional(),
  settingsJson: z.record(z.unknown()).optional(),
});

export const inviteMemberSchema = z.object({
  email: z.string().email().max(254),
  role: z.enum(['ADMIN', 'MANAGER', 'MEMBER', 'GUEST']).default('MEMBER'),
});

export const updateMemberRoleSchema = z.object({
  role: z.enum(['ADMIN', 'MANAGER', 'MEMBER', 'GUEST']),
});

export const transferOwnershipSchema = z.object({
  newOwnerUserId: z.string().uuid(),
});

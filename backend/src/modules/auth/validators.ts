import { z } from 'zod';

export const registerSchema = z.object({
  email: z.string().email().max(254),
  password: z
    .string()
    .min(8, 'Password must be at least 8 characters')
    .max(128)
    .regex(/[A-Z]/, 'Password must include an uppercase letter')
    .regex(/[0-9]/, 'Password must include a number'),
  fullName: z.string().trim().min(2).max(100),
  jobTitle: z.string().trim().max(100).optional(),
  deviceName: z.string().trim().max(100).optional(),
});

export const loginSchema = z.object({
  email: z.string().email().max(254),
  password: z.string().min(1).max(128),
  deviceName: z.string().trim().max(100).optional(),
});

export const googleAuthSchema = z.object({
  idToken: z.string().min(10),
  deviceName: z.string().trim().max(100).optional(),
});

export const refreshSchema = z.object({
  refreshToken: z.string().min(10),
  deviceName: z.string().trim().max(100).optional(),
});

export const logoutSchema = z.object({
  refreshToken: z.string().min(10),
});

export const verifyEmailSchema = z.object({
  token: z.string().min(10),
});

export const forgotPasswordSchema = z.object({
  email: z.string().email().max(254),
});

export const resetPasswordSchema = z.object({
  token: z.string().min(10),
  newPassword: z
    .string()
    .min(8)
    .max(128)
    .regex(/[A-Z]/)
    .regex(/[0-9]/),
});

export const changePasswordSchema = z.object({
  currentPassword: z.string().min(1).max(128),
  newPassword: z
    .string()
    .min(8)
    .max(128)
    .regex(/[A-Z]/)
    .regex(/[0-9]/),
});

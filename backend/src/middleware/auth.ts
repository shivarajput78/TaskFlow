import { NextFunction, Request, Response } from 'express';
import rateLimit from 'express-rate-limit';
import { Errors } from '../common/errors';
import { verifyAccessToken } from '../utils/crypto';
import { env } from '../config/env';

export function authenticate(req: Request, _res: Response, next: NextFunction) {
  const authHeader = req.headers.authorization;
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    return next(Errors.unauthorized('Missing or invalid Authorization header'));
  }

  const token = authHeader.slice('Bearer '.length).trim();
  if (!token) {
    return next(Errors.unauthorized('Missing access token'));
  }

  try {
    const payload = verifyAccessToken(token);
    req.authUser = {
      userId: payload.sub,
      email: payload.email,
      fullName: payload.fullName,
    };
    return next();
  } catch {
    return next(Errors.unauthorized('Invalid or expired access token'));
  }
}

export const authRateLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  max: env.NODE_ENV === 'test' ? 200 : 20,
  standardHeaders: true,
  legacyHeaders: false,
  handler: (_req, _res, next) => {
    next(Errors.tooManyRequests('Too many authentication attempts. Please try again shortly.'));
  },
});

export const apiRateLimiter = rateLimit({
  windowMs: 60 * 1000,
  max: env.NODE_ENV === 'test' ? 1000 : 180,
  standardHeaders: true,
  legacyHeaders: false,
  handler: (_req, _res, next) => {
    next(Errors.tooManyRequests());
  },
});

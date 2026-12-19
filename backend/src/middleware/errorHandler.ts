import { NextFunction, Request, Response } from 'express';
import { ZodError } from 'zod';
import { AppError } from '../common/errors';
import { sendError } from '../common/http';
import { logger } from '../config/logger';

export function errorHandler(err: unknown, req: Request, res: Response, _next: NextFunction) {
  if (err instanceof AppError) {
    return sendError(res, err.statusCode, err.code, err.message, req.requestId, err.details);
  }

  if (err instanceof ZodError) {
    return sendError(
      res,
      400,
      'VALIDATION_ERROR',
      'Request validation failed',
      req.requestId,
      err.errors.map((e) => ({ path: e.path.join('.'), message: e.message })),
    );
  }

  logger.error({ err, requestId: req.requestId, path: req.path }, 'Unhandled error');
  return sendError(res, 500, 'INTERNAL_ERROR', 'An unexpected error occurred', req.requestId);
}

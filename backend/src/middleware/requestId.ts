import { NextFunction, Request, Response } from 'express';
import { v4 as uuidv4 } from 'uuid';

declare global {
  namespace Express {
    interface Request {
      requestId: string;
      authUser?: {
        userId: string;
        email: string;
        fullName: string;
      };
    }
  }
}

export function requestIdMiddleware(req: Request, res: Response, next: NextFunction) {
  const id = (req.headers['x-request-id'] as string | undefined) || `req_${uuidv4()}`;
  req.requestId = id;
  res.setHeader('x-request-id', id);
  next();
}

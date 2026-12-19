import { Router, Request, Response, NextFunction } from 'express';
import { sendSuccess } from '../../common/http';
import { authenticate, authRateLimiter } from '../../middleware/auth';
import { validate } from '../../middleware/validate';
import { AuthService } from './service';
import {
  changePasswordSchema,
  forgotPasswordSchema,
  googleAuthSchema,
  loginSchema,
  logoutSchema,
  refreshSchema,
  registerSchema,
  resetPasswordSchema,
  verifyEmailSchema,
} from './validators';

export function createAuthRouter(authService: AuthService): Router {
  const router = Router();

  router.post(
    '/register',
    authRateLimiter,
    validate({ body: registerSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const result = await authService.register({ ...req.body, ipAddress: req.ip });
        sendSuccess(res, result, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/login',
    authRateLimiter,
    validate({ body: loginSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const result = await authService.login({ ...req.body, ipAddress: req.ip });
        sendSuccess(res, result);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/google',
    authRateLimiter,
    validate({ body: googleAuthSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const result = await authService.loginWithGoogle({ ...req.body, ipAddress: req.ip });
        sendSuccess(res, result);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/refresh',
    validate({ body: refreshSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const result = await authService.refresh({ ...req.body, ipAddress: req.ip });
        sendSuccess(res, result);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/logout',
    validate({ body: logoutSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        await authService.logout(req.body.refreshToken);
        sendSuccess(res, { loggedOut: true });
      } catch (err) {
        next(err);
      }
    },
  );

  router.post('/logout-all', authenticate, async (req: Request, res: Response, next: NextFunction) => {
    try {
      await authService.logoutAll(req.authUser!.userId);
      sendSuccess(res, { loggedOutAll: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sessions', authenticate, async (req: Request, res: Response, next: NextFunction) => {
    try {
      const sessions = await authService.listSessions(req.authUser!.userId);
      sendSuccess(res, sessions);
    } catch (err) {
      next(err);
    }
  });

  router.delete('/sessions/:sessionId', authenticate, async (req: Request, res: Response, next: NextFunction) => {
    try {
      await authService.revokeSession(req.authUser!.userId, req.params.sessionId);
      sendSuccess(res, { revoked: true });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/verify-email',
    validate({ body: verifyEmailSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const result = await authService.verifyEmail(req.body.token);
        sendSuccess(res, result);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/forgot-password',
    authRateLimiter,
    validate({ body: forgotPasswordSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const result = await authService.forgotPassword(req.body.email);
        sendSuccess(res, result);
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/reset-password',
    authRateLimiter,
    validate({ body: resetPasswordSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        await authService.resetPassword(req.body.token, req.body.newPassword);
        sendSuccess(res, { reset: true });
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/change-password',
    authenticate,
    validate({ body: changePasswordSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        await authService.changePassword(
          req.authUser!.userId,
          req.body.currentPassword,
          req.body.newPassword,
        );
        sendSuccess(res, { changed: true });
      } catch (err) {
        next(err);
      }
    },
  );

  return router;
}

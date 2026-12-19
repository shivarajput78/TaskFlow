import { Router, Request, Response, NextFunction } from 'express';
import { sendSuccess } from '../../common/http';
import { authenticate } from '../../middleware/auth';
import { validate } from '../../middleware/validate';
import { WorkspaceService } from './service';
import {
  createWorkspaceSchema,
  inviteMemberSchema,
  transferOwnershipSchema,
  updateMemberRoleSchema,
  updateWorkspaceSchema,
} from './validators';

export function createWorkspacesRouter(workspaceService: WorkspaceService): Router {
  const router = Router();
  router.use(authenticate);

  router.get('/invitations/mine', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const list = await workspaceService.listMyPendingInvitations(req.authUser!.userId);
      sendSuccess(res, list);
    } catch (err) {
      next(err);
    }
  });

  router.post('/invitations/:token/accept', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const result = await workspaceService.respondToInvitation(req.params.token, req.authUser!.userId, true);
      sendSuccess(res, result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/invitations/:token/reject', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const result = await workspaceService.respondToInvitation(req.params.token, req.authUser!.userId, false);
      sendSuccess(res, result);
    } catch (err) {
      next(err);
    }
  });

  router.get('/', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const list = await workspaceService.listMine(req.authUser!.userId);
      sendSuccess(res, list);
    } catch (err) {
      next(err);
    }
  });

  router.post('/', validate({ body: createWorkspaceSchema }), async (req: Request, res: Response, next: NextFunction) => {
    try {
      const ws = await workspaceService.create(req.authUser!.userId, req.body);
      sendSuccess(res, ws, 201);
    } catch (err) {
      next(err);
    }
  });

  router.get('/:workspaceId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const ws = await workspaceService.getById(req.params.workspaceId, req.authUser!.userId);
      sendSuccess(res, ws);
    } catch (err) {
      next(err);
    }
  });

  router.patch(
    '/:workspaceId',
    validate({ body: updateWorkspaceSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const ws = await workspaceService.update(req.params.workspaceId, req.authUser!.userId, req.body);
        sendSuccess(res, ws);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/:workspaceId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await workspaceService.delete(req.params.workspaceId, req.authUser!.userId);
      sendSuccess(res, { deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/:workspaceId/leave', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await workspaceService.leave(req.params.workspaceId, req.authUser!.userId);
      sendSuccess(res, { left: true });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/:workspaceId/transfer-ownership',
    validate({ body: transferOwnershipSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const ws = await workspaceService.transferOwnership(
          req.params.workspaceId,
          req.authUser!.userId,
          req.body.newOwnerUserId,
        );
        sendSuccess(res, ws);
      } catch (err) {
        next(err);
      }
    },
  );

  router.get('/:workspaceId/members', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const members = await workspaceService.listMembers(req.params.workspaceId, req.authUser!.userId);
      sendSuccess(res, members);
    } catch (err) {
      next(err);
    }
  });

  router.patch(
    '/:workspaceId/members/:userId',
    validate({ body: updateMemberRoleSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const m = await workspaceService.updateMemberRole(
          req.params.workspaceId,
          req.authUser!.userId,
          req.params.userId,
          req.body.role,
        );
        sendSuccess(res, m);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/:workspaceId/members/:userId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      await workspaceService.removeMember(req.params.workspaceId, req.authUser!.userId, req.params.userId);
      sendSuccess(res, { removed: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/:workspaceId/invitations', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const list = await workspaceService.listWorkspaceInvitations(req.params.workspaceId, req.authUser!.userId);
      sendSuccess(res, list);
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/:workspaceId/invitations',
    validate({ body: inviteMemberSchema }),
    async (req: Request, res: Response, next: NextFunction) => {
      try {
        const inv = await workspaceService.inviteMember(
          req.params.workspaceId,
          req.authUser!.userId,
          req.body.email,
          req.body.role,
        );
        sendSuccess(res, inv, 201);
      } catch (err) {
        next(err);
      }
    },
  );

  router.delete('/:workspaceId/invitations/:invitationId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const inv = await workspaceService.revokeInvitation(
        req.params.workspaceId,
        req.authUser!.userId,
        req.params.invitationId,
      );
      sendSuccess(res, inv);
    } catch (err) {
      next(err);
    }
  });

  return router;
}

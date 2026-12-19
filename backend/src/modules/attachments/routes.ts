import { Router, Request, Response, NextFunction } from 'express';
import multer from 'multer';
import path from 'path';
import { Errors } from '../../common/errors';
import { sendSuccess } from '../../common/http';
import { env } from '../../config/env';
import { TaskFlowStore } from '../../database/store';
import { authenticate } from '../../middleware/auth';
import { storageService } from '../../storage/storageService';
import { WorkspaceService } from '../workspaces/service';

const ALLOWED_MIME_TYPES = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
  'image/gif',
  'application/pdf',
  'text/plain',
  'text/csv',
  'application/json',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  'application/zip',
]);

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: env.UPLOAD_MAX_BYTES },
});

export function createAttachmentsRouter(store: TaskFlowStore, workspaceService: WorkspaceService): Router {
  const router = Router();

  // Signed local file delivery (authorized solely by short-lived HMAC signature)
  router.get('/signed/:token', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const filePath = storageService.verifySignedLocalToken(req.params.token);
      if (!filePath) throw Errors.forbidden('Invalid or expired download link');
      return res.sendFile(filePath);
    } catch (err) {
      next(err);
    }
  });

  router.use(authenticate);

  router.post('/upload', upload.single('file'), async (req: Request, res: Response, next: NextFunction) => {
    try {
      if (!req.file) throw Errors.badRequest('File field "file" is required');
      if (!ALLOWED_MIME_TYPES.has(req.file.mimetype)) {
        throw Errors.badRequest(`Unsupported file type: ${req.file.mimetype}`);
      }

      const workspaceId = String(req.body.workspaceId || '');
      if (!workspaceId) throw Errors.badRequest('workspaceId is required');
      await workspaceService.requireMembership(workspaceId, req.authUser!.userId, 'attachment:upload');

      const safeName = path.basename(req.file.originalname).replace(/[^a-zA-Z0-9._-]/g, '_');
      const { storageKey } = await storageService.uploadBuffer({
        workspaceId,
        originalName: safeName,
        mimeType: req.file.mimetype,
        buffer: req.file.buffer,
      });

      const attachment = await store.createAttachment({
        workspaceId,
        uploaderId: req.authUser!.userId,
        projectId: req.body.projectId ? String(req.body.projectId) : null,
        taskId: req.body.taskId ? String(req.body.taskId) : null,
        commentId: req.body.commentId ? String(req.body.commentId) : null,
        messageId: req.body.messageId ? String(req.body.messageId) : null,
        fileName: safeName,
        mimeType: req.file.mimetype,
        sizeBytes: req.file.size,
        storageKey,
      });

      sendSuccess(res, attachment, 201);
    } catch (err) {
      next(err);
    }
  });

  router.get('/:attachmentId/download-url', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const attachment = await store.findAttachmentById(req.params.attachmentId);
      if (!attachment) throw Errors.notFound('Attachment not found');
      await workspaceService.requireMembership(attachment.workspaceId, req.authUser!.userId, 'workspace:read');
      const url = await storageService.getSignedDownloadUrl(attachment.storageKey, 300);
      sendSuccess(res, { url, expiresInSeconds: 300, attachment });
    } catch (err) {
      next(err);
    }
  });

  router.delete('/:attachmentId', async (req: Request, res: Response, next: NextFunction) => {
    try {
      const attachment = await store.findAttachmentById(req.params.attachmentId);
      if (!attachment) throw Errors.notFound('Attachment not found');
      if (attachment.uploaderId !== req.authUser!.userId) {
        await workspaceService.requireMembership(attachment.workspaceId, req.authUser!.userId, 'project:delete');
      } else {
        await workspaceService.requireMembership(attachment.workspaceId, req.authUser!.userId, 'workspace:read');
      }
      await storageService.deleteObject(attachment.storageKey);
      await store.deleteAttachment(attachment.id);
      sendSuccess(res, { deleted: true });
    } catch (err) {
      next(err);
    }
  });

  return router;
}

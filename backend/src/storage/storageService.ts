import crypto from 'crypto';
import fs from 'fs';
import path from 'path';
import { GetObjectCommand, PutObjectCommand, S3Client, DeleteObjectCommand } from '@aws-sdk/client-s3';
import { getSignedUrl } from '@aws-sdk/s3-request-presigner';
import { env } from '../config/env';
import { signStorageToken, verifyStorageToken } from '../utils/crypto';

const LOCAL_UPLOAD_ROOT = path.resolve(process.cwd(), 'uploads');

export class StorageService {
  private readonly s3: S3Client | null;

  constructor() {
    if (env.S3_BUCKET && env.S3_ACCESS_KEY && env.S3_SECRET_KEY) {
      this.s3 = new S3Client({
        region: env.S3_REGION,
        endpoint: env.S3_ENDPOINT || undefined,
        forcePathStyle: env.S3_FORCE_PATH_STYLE,
        credentials: {
          accessKeyId: env.S3_ACCESS_KEY,
          secretAccessKey: env.S3_SECRET_KEY,
        },
      });
    } else {
      this.s3 = null;
      fs.mkdirSync(LOCAL_UPLOAD_ROOT, { recursive: true });
    }
  }

  async uploadBuffer(params: {
    workspaceId: string;
    originalName: string;
    mimeType: string;
    buffer: Buffer;
  }): Promise<{ storageKey: string }> {
    const ext = path.extname(params.originalName).replace(/[^a-zA-Z0-9.]/g, '').slice(0, 12);
    const storageKey = `${params.workspaceId}/${crypto.randomUUID()}${ext}`;

    if (this.s3 && env.S3_BUCKET) {
      await this.s3.send(
        new PutObjectCommand({
          Bucket: env.S3_BUCKET,
          Key: storageKey,
          Body: params.buffer,
          ContentType: params.mimeType,
        }),
      );
      return { storageKey };
    }

    const resolved = path.resolve(LOCAL_UPLOAD_ROOT, storageKey);
    if (!resolved.startsWith(LOCAL_UPLOAD_ROOT + path.sep)) {
      throw new Error('Invalid storage path');
    }
    fs.mkdirSync(path.dirname(resolved), { recursive: true });
    fs.writeFileSync(resolved, params.buffer);
    return { storageKey };
  }

  async getSignedDownloadUrl(storageKey: string, ttlSeconds = 300): Promise<string> {
    if (this.s3 && env.S3_BUCKET) {
      const command = new GetObjectCommand({
        Bucket: env.S3_BUCKET,
        Key: storageKey,
      });
      return getSignedUrl(this.s3, command, { expiresIn: ttlSeconds });
    }
    const token = signStorageToken(storageKey, ttlSeconds);
    return `${env.APP_BASE_URL}/api/v1/attachments/signed/${token}`;
  }

  verifySignedLocalToken(token: string): string | null {
    const decoded = verifyStorageToken(token);
    if (!decoded) return null;
    const resolved = path.resolve(LOCAL_UPLOAD_ROOT, decoded.storageKey);
    if (!resolved.startsWith(LOCAL_UPLOAD_ROOT + path.sep)) {
      return null;
    }
    if (!fs.existsSync(resolved)) {
      return null;
    }
    return resolved;
  }

  async deleteObject(storageKey: string): Promise<void> {
    if (this.s3 && env.S3_BUCKET) {
      await this.s3
        .send(new DeleteObjectCommand({ Bucket: env.S3_BUCKET, Key: storageKey }))
        .catch(() => undefined);
      return;
    }
    const resolved = path.resolve(LOCAL_UPLOAD_ROOT, storageKey);
    if (resolved.startsWith(LOCAL_UPLOAD_ROOT + path.sep) && fs.existsSync(resolved)) {
      fs.unlinkSync(resolved);
    }
  }
}

export const storageService = new StorageService();

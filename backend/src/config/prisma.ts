import { PrismaClient } from '@prisma/client';
import { logger } from './logger';

let prismaInstance: PrismaClient | null = null;

export function getPrisma(): PrismaClient {
  if (!prismaInstance) {
    prismaInstance = new PrismaClient({
      log: [{ level: 'error', emit: 'event' }],
    });
    prismaInstance.$on('error' as never, (e: unknown) => {
      logger.error({ err: e }, 'Prisma client error');
    });
  }
  return prismaInstance;
}

export async function disconnectPrisma(): Promise<void> {
  if (prismaInstance) {
    await prismaInstance.$disconnect();
    prismaInstance = null;
  }
}

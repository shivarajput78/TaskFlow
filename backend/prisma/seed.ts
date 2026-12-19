import { PrismaClient, WorkspaceRole, ProjectStatus, Priority, TaskStatus, ConversationType } from '@prisma/client';
import bcrypt from 'bcryptjs';

const prisma = new PrismaClient();

async function main() {
  const passwordHash = await bcrypt.hash('TaskFlow#2026!', 12);

  const owner = await prisma.user.upsert({
    where: { email: 'alex.morgan@taskflow.io' },
    update: {},
    create: {
      email: 'alex.morgan@taskflow.io',
      passwordHash,
      fullName: 'Alex Morgan',
      jobTitle: 'VP of Engineering',
      emailVerified: true,
      notificationPreference: { create: {} },
    },
  });

  const engineer = await prisma.user.upsert({
    where: { email: 'priya.patel@taskflow.io' },
    update: {},
    create: {
      email: 'priya.patel@taskflow.io',
      passwordHash,
      fullName: 'Priya Patel',
      jobTitle: 'Staff Android Engineer',
      emailVerified: true,
      notificationPreference: { create: {} },
    },
  });

  const workspace = await prisma.workspace.upsert({
    where: { slug: 'acme-platform' },
    update: {},
    create: {
      name: 'Acme Platform',
      slug: 'acme-platform',
      description: 'Core product engineering & platform operations workspace',
      ownerId: owner.id,
      members: {
        create: [
          { userId: owner.id, role: WorkspaceRole.OWNER },
          { userId: engineer.id, role: WorkspaceRole.MANAGER },
        ],
      },
      labels: {
        create: [
          { name: 'Android', colorHex: '#10B981' },
          { name: 'Backend', colorHex: '#3B82F6' },
          { name: 'Security', colorHex: '#EF4444' },
          { name: 'Design', colorHex: '#8B5CF6' },
        ],
      },
    },
  });

  const existingProjects = await prisma.project.findMany({ where: { workspaceId: workspace.id } });
  if (existingProjects.length === 0) {
    const project = await prisma.project.create({
      data: {
        workspaceId: workspace.id,
        ownerId: owner.id,
        name: 'TaskFlow Q1 Launch',
        description: 'End-to-end mobile + API delivery milestone for enterprise rollout.',
        colorHex: '#2563EB',
        icon: 'rocket_launch',
        status: ProjectStatus.ACTIVE,
        priority: Priority.HIGH,
        members: {
          create: [
            { userId: owner.id, role: WorkspaceRole.OWNER },
            { userId: engineer.id, role: WorkspaceRole.MANAGER },
          ],
        },
      },
    });

    await prisma.task.createMany({
      data: [
        {
          workspaceId: workspace.id,
          projectId: project.id,
          creatorId: owner.id,
          title: 'Finalize JWT refresh token rotation & audit logging',
          description: 'Ensure token family revocation works on reuse detection.',
          status: TaskStatus.DONE,
          priority: Priority.URGENT,
          position: 0,
          estimatedMinutes: 240,
          actualMinutes: 210,
          completedAt: new Date(),
        },
        {
          workspaceId: workspace.id,
          projectId: project.id,
          creatorId: engineer.id,
          title: 'Implement Kanban drag-and-drop optimistic sync',
          description: 'Include version conflict handling and Room offline queue.',
          status: TaskStatus.IN_PROGRESS,
          priority: Priority.HIGH,
          position: 0,
          estimatedMinutes: 360,
          actualMinutes: 180,
          dueDate: new Date(Date.now() + 2 * 24 * 60 * 60 * 1000),
        },
        {
          workspaceId: workspace.id,
          projectId: project.id,
          creatorId: owner.id,
          title: 'Configure S3 signed URL downloads for attachments',
          description: 'Verify workspace membership before generating presigned URLs.',
          status: TaskStatus.TODO,
          priority: Priority.MEDIUM,
          position: 0,
          estimatedMinutes: 180,
          dueDate: new Date(Date.now() + 4 * 24 * 60 * 60 * 1000),
        },
      ],
    });

    await prisma.conversation.create({
      data: {
        workspaceId: workspace.id,
        projectId: project.id,
        type: ConversationType.CHANNEL,
        name: 'launch-war-room',
        members: {
          create: [{ userId: owner.id }, { userId: engineer.id }],
        },
        messages: {
          create: [
            {
              senderId: owner.id,
              body: 'Welcome to #launch-war-room! Track blockers and release tasks here.',
            },
          ],
        },
      },
    });
  }

  console.log('Seeded TaskFlow database successfully.');
}

main()
  .catch((err) => {
    console.error(err);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });

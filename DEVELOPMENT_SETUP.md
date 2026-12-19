# Development Setup Guide

## Prerequisites

- **Node.js 20+** and **npm 10+**
- **Docker & Docker Compose** (for PostgreSQL 16 + Redis 7)
- **JDK 17** and **Android SDK** (for building/testing the Android app)

---

## 1. Configure Backend Environment

```bash
cd backend
cp .env.example .env
```

Review `backend/.env` and replace placeholder secrets (`JWT_ACCESS_SECRET`, `JWT_REFRESH_SECRET`, `SIGNED_URL_SECRET`) with strong random 32+ character strings. Leave `DATABASE_URL` and `REDIS_URL` pointing to your local Docker services.

> **Security Note:** Never commit `.env` files with real credentials. Only `.env.example` placeholder templates are tracked in Git.

---

## 2. Start PostgreSQL & Redis + Run Migrations

Start dependencies with Docker Compose:

```bash
docker compose -f backend/docker-compose.yml up -d postgres redis
```

Install backend packages, generate Prisma client, run migrations, and seed initial demo data:

```bash
npm --prefix backend install
npm --prefix backend run prisma:generate
npm --prefix backend run prisma:migrate
npm --prefix backend run prisma:seed
```

Start the development API & Socket.IO server:

```bash
npm --prefix backend run dev
```

Verify health & interactive Swagger docs:
- Health check: `http://localhost:4000/health`
- Swagger UI: `http://localhost:4000/api/docs`

---

## 3. Configure Android App

- Default backend base URL in `SecureTokenStore.DEFAULT_SERVER_URL` is `http://10.0.2.2:4000/` (maps to host `localhost:4000` from the Android Emulator).
- On a physical device or deployed staging server, change the API URL directly in the app via:
  - The server settings icon on the **Login** screen, or
  - **More → App Settings & Server URL**.
- **Optional Firebase Push Notifications (FCM)**:
  - Add your Firebase `google-services.json` inside `app/` to enable live FCM push delivery on physical devices (the Gradle build uses `MissingGoogleServicesStrategy.WARN` so local development builds cleanly without it).
- **Secrets Panel**:
  - Any optional client secrets belong in the AI Studio **Secrets** panel (`.env`), never hardcoded in Kotlin or committed to `.env.example`.

---

## 4. Build & Install Android App

```bash
./gradlew :app:assembleDebug
```

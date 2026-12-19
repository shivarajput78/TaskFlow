# Production Deployment Guide

## 1. Containerized Backend (`backend/Dockerfile` & `backend/docker-compose.yml`)

Build and launch the full production stack (PostgreSQL, Redis, and multi-stage Node.js API):

```bash
cd backend
docker compose up -d --build
```

Run database schema migrations against production PostgreSQL:

```bash
docker compose exec api npx prisma migrate deploy
```

---

## 2. Required Production Environment Variables

Configure these values via your secret manager (never bake them into Docker images):

| Variable | Description |
| :--- | :--- |
| `NODE_ENV` | Set to `production` |
| `PORT` | Internal HTTP/Socket.IO port (default `4000`) |
| `DATABASE_URL` | Managed PostgreSQL TLS connection string |
| `REDIS_URL` | Managed Redis connection string (required for multi-instance Socket.IO adapter & rate limiting) |
| `JWT_ACCESS_SECRET` | High-entropy 256-bit+ secret for short-lived access tokens |
| `JWT_REFRESH_SECRET` | Distinct high-entropy 256-bit+ secret for refresh token signing |
| `SIGNED_URL_SECRET` | High-entropy secret for attachment download URL HMAC signatures |
| `CORS_ORIGINS` | Comma-separated allowlist of trusted web/admin origins |
| `S3_ENDPOINT`, `S3_BUCKET`, `S3_REGION`, `S3_ACCESS_KEY_ID`, `S3_SECRET_ACCESS_KEY` | Private object storage credentials (AWS S3, Cloudflare R2, or MinIO) |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASS`, `EMAIL_FROM` | Outbound transactional SMTP for verification, password resets, and invitations |
| `FCM_SERVICE_ACCOUNT_JSON` | Optional Firebase Admin SDK JSON for server-side push notifications |

---

## 3. Reverse Proxy & TLS Termination

- Terminate **TLS 1.2+** (`https://` and `wss://`) at a load balancer or reverse proxy (Nginx, Caddy, Envoy, or cloud ALB).
- Forward WebSocket upgrade headers (`Upgrade`, `Connection`) and `X-Forwarded-For` to the API container so Socket.IO and IP-aware session tracking operate accurately.
- Never allow cleartext HTTP traffic in production Android release builds (`usesCleartextTraffic` is explicitly `false` in `AndroidManifest.xml`, and `network_security_config.xml` restricts cleartext strictly to local development loopback/LAN hosts).

---

## 4. Android Release Checklist

1. Point default production builds to your HTTPS API endpoint and verify SSL certificate chain validity.
2. Provide your release `google-services.json` if shipping FCM push notifications.
3. Enable `isMinifyEnabled = true` and verify ProGuard/R8 keep rules for Moshi, Retrofit, Socket.IO, and Room before Play Console upload.
4. Build an Android App Bundle (`./gradlew :app:bundleRelease`) signed with your upload keystore via CI secrets (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`).

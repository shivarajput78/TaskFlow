# Contributing to TaskFlow

## Workflow

1. Branch from `main` using descriptive names (`feat/...`, `fix/...`, `docs/...`).
2. Keep backend and Android changes modular and well-typed (no `any` casts in TypeScript, no hardcoded secrets or mock data).
3. Update `API_DOCUMENTATION.md` or `DATABASE_DESIGN.md` alongside any API or schema change.

## Pre-PR Verification Checklist

Before opening a Pull Request, ensure all checks pass locally:

```bash
npm --prefix backend run typecheck
npm --prefix backend run build
npm --prefix backend test
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## Security & Privacy Rules

- Never commit `.env` files, keystores, API keys, or service-account JSONs.
- Validate all incoming payloads with Zod on the backend and sanitize error messages before returning them to clients.
- Respect Android least-privilege permissions: use the Android Photo Picker and Document Picker rather than broad storage permissions.

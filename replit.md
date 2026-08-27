# OrientMate

Native Android utility that detects a mismatch between physical device orientation and the active screen orientation, then offers a temporary animated overlay to correct it.

## Run & Operate

- `pnpm --filter @workspace/api-server run dev` — run the API server (port 5000)
- Android releases are built in GitHub Actions via `.github/workflows/release.yml`; do not run Gradle locally in this environment
- `pnpm run typecheck` — full typecheck across all packages
- `pnpm run build` — typecheck + build all packages
- `pnpm --filter @workspace/api-spec run codegen` — regenerate API hooks and Zod schemas from the OpenAPI spec
- `pnpm --filter @workspace/db run push` — push DB schema changes (dev only)
- Required env: `DATABASE_URL` — Postgres connection string

## Stack

- pnpm workspaces, Node.js 24, TypeScript 5.9
- API: Express 5
- DB: PostgreSQL + Drizzle ORM
- Validation: Zod (`zod/v4`), `drizzle-zod`
- API codegen: Orval (from OpenAPI spec)
- Build: esbuild (CJS bundle)
- Android: Kotlin, Gradle, Android SDK 35 / target SDK 34, min SDK 21, Material 3 XML views

## Where things live

- `app/src/main/java/com/orientmate/` — setup activity, sticky foreground service, boot receiver, and transient rotation activity
- `app/src/main/res/` — Material 3 setup screen, vector icons, overlay visuals, and theme resources
- `.github/workflows/release.yml` — JDK 17 signed APK build and direct GitHub Release attachment

## Architecture decisions

- The bubble is created but never added to `WindowManager` until a mismatch is observed.
- Effective system display rotation is mapped through `ActivityInfo.SCREEN_ORIENTATION_*` constants and compared to the quantized sensor orientation.
- Release signing decodes the Base64 keystore from CI environment variables into the Gradle build directory, which is ignored by git.
- Boot and package-replaced broadcasts restore the service only after the one-time setup has completed.

## Product

OrientMate has a one-time permissions screen, then runs without a permanent UI. Its high-priority foreground notification supports an always-on orientation listener. A 60dp overlay bubble appears only during a mismatch, spins toward the physical angle, breathes, and launches a transparent short-lived activity when tapped to apply the matching orientation.

## User preferences

_Populate as you build — explicit user instructions worth remembering across sessions._

## Gotchas

_Populate as you build — sharp edges, "always run X before Y" rules._

## Pointers

- See the `pnpm-workspace` skill for workspace structure, TypeScript setup, and package details

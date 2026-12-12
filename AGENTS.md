# Repository Guidelines

## Project Structure & Module Organization

- `core/`: Android-independent Kotlin models, profitability rules, offer parsers, and tracking. JVM tests live in `src/test/kotlin/`.
- `app/`: Android app (`com.fadetechs.conviene`) using Compose, Hilt, Room, DataStore, accessibility, and local OCR. Sources are in `src/main/kotlin/`, resources in `src/main/res/`, unit tests in `src/test/`, and device tests in `src/androidTest/`.
- `server/`: Ktor API, Google Play verification, and PostgreSQL persistence; tests in `src/test/kotlin/`.
- `admin/`: React/TypeScript/Vite and Material UI market administration; `npm ci`, `npm test`, `npm run build` from this directory.
- `docs/`: setup, validation, contracts, and anonymous screenshots. Market and commercial administration routes are implemented; manual sales, access grants and role scopes are in `CONTRATO_ADMIN.md`. See `MERCADO.md` and `openapi-market.json`.

## Build, Test, and Development Commands

Use JDK 17 and Android SDK 36. Run the checked-in Gradle wrapper from the repository root; PowerShell examples:

```powershell
.\gradlew.bat :core:test :server:test :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug :app:lintDebug
.\gradlew.bat :app:assembleDebugAndroidTest
.\gradlew.bat -PserverOnly :server:test :server:installDist
.\gradlew.bat -PserverOnly :server:run
```

These run JVM checks, build/lint Android, build instrumentation tests, package the server without Android SDK, and start the API, respectively. Server startup requires the environment documented in `docs/PRODUCCION.md` and initializes database tables. Default API port: `8080`. Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. On Unix, use `./gradlew`.

## Manual Android distribution

When the user asks to compile a "version manual", use the existing `direct` build type (`:app:assembleDirect`), not debug or the Play release. It retains app features, disables Google Play purchase sections, and accepts only account days granted from the admin. Renewal directs users to their distributor. Deliver only the signed APK, using the existing release signing identity; never substitute an unsigned/debug APK or an AAB. See `docs/APK_DISTRIBUCION_DIRECTA.md`. Preserve installed data and do not publish or deploy unless requested.

## Coding Style & Naming Conventions

Follow official Kotlin style with four-space indentation, `PascalCase` types, `camelCase` functions/properties, and matching class filenames. Keep financial arithmetic in `BigDecimal` and business rules in `core`; do not infer missing trip data. Preserve unrelated platform adapters when changing Uber or DiDi. Android Lint is configured; no standalone formatter is configured.

## UI & UX Design

Use Conviene product language throughout the admin, including sign-in, errors and empty states. Never show dependency/provider names, environment variables or setup instructions in the interface. Invite customers and team members with name and email; never ask operators to copy authentication-provider IDs. Keep necessary country, role and team assignment controls and enforce their authorization on the server. Technical setup belongs in developer documentation.

Always read the repository-root [DESIGN.md](DESIGN.md) before making any UI or UX change, including small edits. Apply its design guidelines to every interface: Android screens, overlays, notifications, the web admin, and any future UI. Use it to guide colors, typography, spacing, components, interactions, and responsive behavior while preserving functionality and accessibility.

## Testing Guidelines

Use Kotlin Test/JUnit 4, Ktor test hosting, and Compose/UI Automator for Android. Name files `*Test.kt` and methods descriptively, such as `usesAcceptPriceInsteadOfCounterOffers`. No numeric coverage threshold is configured. Add focused regressions for changed parsing, calculations, authorization, or lifecycle behavior. Execute instrumentation on an explicitly selected test emulator, never the driver's live phone. Distinguish synthetic OCR evidence from live-platform validation.

## Commit & Pull Request Guidelines

Recent history uses `feat: ...` subjects in English or Spanish. Keep subjects concise and imperative; use an appropriate change prefix. PRs should explain the problem, resulting behavior, affected modules, validation performed, and remaining limitations. Link relevant issues and include screenshots for UI changes.

## Security & Configuration

Keep credentials, signing keys, `.env`, `local.properties`, logs, and generated builds untracked. Never commit passenger screenshots or purchase tokens. Require authorization for persistent database changes; do not reset volumes to fix migrations. Keep debug development access separate from release subscription verification.

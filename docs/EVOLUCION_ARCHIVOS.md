# Archivos de la evoluci?n

Inventario de cambios locales respecto al commit anterior. No implica commit, push ni despliegue.

## .github

- `.github/workflows/android-validation.yml`

## Ra?z

- `.gitignore`
- `AGENTS.md`
- `README.md`
- `build.gradle.kts`

## admin

- `admin/.env.example`
- `admin/index.html`
- `admin/package-lock.json`
- `admin/package.json`
- `admin/src/Analysis.tsx`
- `admin/src/api.test.ts`
- `admin/src/api.ts`
- `admin/src/main.tsx`
- `admin/tsconfig.json`
- `admin/vite.config.ts`

## app

- `app/build.gradle.kts`
- `app/schemas/com.fadetechs.conviene.data.ConvieneDatabase/2.json`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/AccountPersistenceTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/AndroidAcceptanceTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/DidiOverlayTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/FinancialSetupTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/InDriveAcceptanceTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/MarketOutboxTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/ScreenOcrTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/ScreenReadingDisclosureTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/ScreenReadingGateTest.kt`
- `app/src/androidTest/kotlin/com/fadetechs/conviene/UberOcrOverlayTest.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/ConvieneApp.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/MainActivity.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/auth/AccountSession.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/billing/Subscriptions.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/data/LocalIdentity.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/data/MarketQueue.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/data/MarketSync.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/data/Storage.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/service/OverlayController.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/service/Radar.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/ui/AccountGate.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/ui/AppViewModel.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/ui/ConvieneUI.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/ui/FinancialSetup.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/ui/MarketUi.kt`
- `app/src/main/kotlin/com/fadetechs/conviene/ui/Theme.kt`

## core

- `core/src/main/kotlin/com/fadetechs/conviene/core/ContributorSketch.kt`
- `core/src/main/kotlin/com/fadetechs/conviene/core/FinancialPlanning.kt`
- `core/src/main/kotlin/com/fadetechs/conviene/core/Market.kt`
- `core/src/main/kotlin/com/fadetechs/conviene/core/Models.kt`
- `core/src/main/kotlin/com/fadetechs/conviene/core/Profitability.kt`
- `core/src/main/kotlin/com/fadetechs/conviene/core/RatioHistogram.kt`
- `core/src/test/kotlin/com/fadetechs/conviene/core/FinancialPlanningTest.kt`
- `core/src/test/kotlin/com/fadetechs/conviene/core/MarketTest.kt`

## docs

- `docs/CONTRATO_ADMIN.md`
- `docs/DESPLIEGUE_MERCADO.md`
- `docs/EVOLUCION_ARCHIVOS.md`
- `docs/EVOLUCION_IMPLEMENTACION.md`
- `docs/MERCADO.md`
- `docs/PENDIENTES_EXTERNOS.md`
- `docs/PRIVACIDAD_BORRADOR.md`
- `docs/PRODUCCION.md`
- `docs/PUBLICACION_TIENDAS.md`
- `docs/benchmarks/market-load-100.json`
- `docs/benchmarks/market-load-1000.json`
- `docs/benchmarks/market-load-10000.json`
- `docs/benchmarks/validation-final.json`
- `docs/images/evolution-home.png`
- `docs/images/evolution-settings.png`
- `docs/openapi-market.json`

## server

- `server/build.gradle.kts`
- `server/src/main/kotlin/com/fadetechs/conviene/server/Main.kt`
- `server/src/main/kotlin/com/fadetechs/conviene/server/MarketAggregate.kt`
- `server/src/main/kotlin/com/fadetechs/conviene/server/MarketApi.kt`
- `server/src/main/kotlin/com/fadetechs/conviene/server/MarketAuth.kt`
- `server/src/main/kotlin/com/fadetechs/conviene/server/MarketStore.kt`
- `server/src/main/resources/db/market/V1__market.sql`
- `server/src/main/resources/db/market/V2__coverage.sql`
- `server/src/main/resources/db/market/V3__sampling.sql`
- `server/src/main/resources/db/market/V4__aggregate_extrema.sql`
- `server/src/main/resources/db/market/V5__ingest_metrics.sql`
- `server/src/main/resources/db/market/V6__ingest_metric_shards.sql`
- `server/src/main/resources/logback.xml`
- `server/src/test/kotlin/com/fadetechs/conviene/server/MarketAuthTest.kt`
- `server/src/test/kotlin/com/fadetechs/conviene/server/MarketLoadTest.kt`
- `server/src/test/kotlin/com/fadetechs/conviene/server/MarketStoreTest.kt`

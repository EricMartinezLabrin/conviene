# Validación local de ventas, acceso y rangos

Fecha: 2 de diciembre de 2026, zona America/Mexico_City. Código local; no constituye un despliegue en Dokploy.

## Comprobaciones

- Servidor: 22 pruebas aprobadas; una prueba de carga optativa omitida. PostgreSQL 17 temporal en `127.0.0.1:55439`, base `conviene_test_commerce`; ninguna migración remota. Distribución del servidor generada con `-PserverOnly :server:installDist`.
- Siete casos comerciales ejecutados contra PostgreSQL real: aislamiento entre líderes del mismo país y ventas entre países; excepción del vendedor directo del superadmin; acceso y anulación por alcance; regalos y reintentos idempotentes; restricciones de jerarquía y país; totales por moneda/medio; extensiones concurrentes y paginación con fechas idénticas; rutas HTTP protegidas. El caso HTTP comprueba además que un líder con permiso viewer antiguo no pueda consultar la operación global.
- Android: 23 pruebas unitarias aprobadas, APK debug e instrumentación compilados, Lint sin errores (38 advertencias). La prueba de acceso verifica en lógica independiente que el acceso manual funciona en release y que una compra Play inactiva no lo elimina.
- Emulador aislado `emulator-5560`: 25 pruebas aprobadas en 199.548 s. El caso comercial verifica acceso manual con debug apagado, sin compra activa, persistencia al recrear la actividad, consentimiento estadístico desactivado y aislamiento entre cuentas. También pasan pruebas existentes de Uber, DiDi, inDrive, OCR, radar, finanzas y outbox. No se operó el teléfono del conductor.
- Web: cuatro pruebas del cliente API aprobadas; TypeScript y Vite build correctos. Aviso de bundle inicial superior a 500 kB. No se completó una sesión real de Clerk ni se probó un cobro real desde el navegador; el panel registra pagos externos ya recibidos.

## Pasos externos pendientes

1. Respaldar PostgreSQL y desplegar el servidor actualizado; el arranque aplica Flyway V7.
2. Desplegar `admin/dist` o iniciar `npm run dev` con Clerk/API y orígenes configurados.
3. Ingresar como superadmin, registrar las cuentas reales del equipo y clientes; probar una venta/regalo explícitamente autorizado.
4. Instalar el APK actualizado y consultar la vigencia desde Premium. Las pruebas con identidades sintéticas no acreditan un flujo real de Clerk.
5. Acordar conservación de contactos, ventas y auditoría comercial. Estos datos no se eliminan mediante la retención de ofertas de viajes.

Flujo, permisos y límites: [CONTRATO_ADMIN.md](CONTRATO_ADMIN.md).

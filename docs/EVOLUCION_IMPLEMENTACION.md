# Evolución integral: registro de implementación

Objetivo aprobado: recomendaciones deterministas, configuración guiada, cuentas Clerk, panel React/Vite, contribución estadística consentida, PostgreSQL particionado y consultas analíticas. La especificación es el plan aprobado en la conversación del 1 de diciembre de 2026.

## Etapas

- [x] Motor financiero, contratos y estadísticas combinables.
- [x] Configuración guiada y temas claro/oscuro.
- [x] Identidad Clerk, propiedad de datos y migración local (ingreso real pendiente de claves).
- [x] Cola consentida y sincronización sin bloquear el radar.
- [x] Backend autenticado, migraciones, agregación y retención.
- [x] Panel Vite y contratos OpenAPI.
- [x] Regresiones, carga aislada y documentación de resultados.

## Invariantes

No cambiar adaptadores Uber/DiDi/inDrive ni gestos de tarjetas. No recalcular veredictos guardados. No enviar finanzas personales, capturas, OCR, GPS ni tokens de compra a estadísticas. No utilizar una tarifa por hora de oferta como ingreso por hora de jornada. No cambiar umbrales activos sin confirmación. No aplicar migraciones a producción ni contratar servicios.

## Decisiones aprobadas

Cuenta obligatoria con Clerk; primer acceso en línea, identidad local conservada para uso posterior sin conexión, API con token vigente. Premium conserva su política. Confirmar antes de vincular datos previos y aislar cuentas. Panel administrativo React/TypeScript/Vite. Referencias sin respaldo solo para simulación; nunca inventar cifras nacionales.

## Evidencia

Los resultados históricos de VALIDACION.md no acreditan esta evolución. Esta entrega agrega pruebas propias y ensaya PostgreSQL exclusivamente en bases locales `conviene_test_*`.

## Funcionalidad y decisiones

Se conservaron adaptadores de Uber, DiDi e inDrive, OCR, semáforos, gestos de doble toque/arrastre, estacionamiento, historial y verificación de Google Play. Se agregaron costos variables adicionales y base explícita de comisión sin alterar los criterios históricos guardados. La comprobación de compras sigue consultando Google; solo su persistencia se liga a la cuenta que inició la operación.

La configuración guiada permite avanzar/volver, guardar borrador, calcular mantenimiento/km diarios, editar mínimos manualmente, aplicar recomendaciones individualmente o en conjunto, rechazarlas recuperando mínimos previos y confirmar antes de guardar. No confunde ingresos de oferta con jornada. Hay modo claro, oscuro y sistema; ajustes avanzados preservados.

Clerk protege el acceso de Android y del panel. La identidad local se cifra con Keystore; Room/DataStore separan propietarios y confirman importar datos antiguos. Las operaciones asíncronas de UI conservan su propietario; respuestas atrasadas y posiciones del overlay no deben escribir en otra cuenta. Errores genéricos HTTP 401 no se consideran por sí mismos prueba de revocación ni detienen el radar; sí se atienden las señales explícitas de revocación de Clerk.

El panel React/Vite/Material UI consulta métricas, percentiles, tendencias, filtros de estado/hora/día/servicio/base, salud, referencias, regiones y auditoría. Viewer consulta; admin modifica con revisión y confirmación. No implementa el contrato antiguo de activaciones manuales de Premium.

Se eligieron histogramas combinables y bitmaps sin extensiones PostgreSQL ni nuevos servicios distribuidos. La precisión y sus límites se detallan en [MERCADO.md](MERCADO.md). Flyway V1–V6 es aditivo y aislado de compras; Room 1→2 conserva cargas previas. No se aplicaron migraciones a producción.

## API y documentación

Hay 18 rutas distintas de mercado/analítica/administración en [OpenAPI](openapi-market.json), incluyendo GET de política pública autenticada. Algunas rutas tienen GET y PUT. Incluyen lotes idempotentes, consentimiento, borrado, catálogo, recomendaciones, alternativas, consultas, comparaciones, series, política, referencias, regiones, salud y auditoría. No aceptan SQL ni acceden a finanzas personales. JWT reales se verifican criptográficamente; los tests HTTP inyectan identidades sintéticas dentro del servidor de prueba.

[MERCADO.md](MERCADO.md) contiene fórmulas, diccionario, capa semántica, precisión, retención, arquitectura y contrato futuro MCP/function calling. [DESPLIEGUE_MERCADO.md](DESPLIEGUE_MERCADO.md) explica compilación, configuración, despliegue, respaldo y recuperación. [PENDIENTES_EXTERNOS.md](PENDIENTES_EXTERNOS.md) concentra la información que puede recabarse externamente. Política de privacidad y contrato administrativo antiguo distinguen lo implementado y lo propuesto.

## Pruebas y límites de capacidad

Comprobaciones locales ejecutadas: `:core:test` (57, cero fallos), `:server:test` (11 superadas y una carga opt-in omitida en esa ejecución; integración PostgreSQL ejecutada), `:app:testDebugUnitTest` (19, cero fallos), `:app:assembleDebug`, `:app:assembleDebugAndroidTest` y `:app:lintDebug`. El panel pasó `npm run build`, cuatro pruebas `npm test` y `npm audit` con cero vulnerabilidades reportadas. Se compiló también con clave pública ficticia configurada para incluir el panel completo, sin autenticar contra Clerk. Vite advierte de un bloque JS de ~574 kB sin gzip (~172 kB comprimido); no impide compilar.

La suite instrumentada de 22 pruebas pasó en `emulator-5560`: migración Room, aislamiento y operaciones atrasadas, límites/deduplicación de cola, rechazo de recomendaciones después de aplicarlas al borrador, persistencia y confirmación, regresiones de lectura/consentimiento y overlays de plataformas. Se añadió después una prueba de contraste de barras del sistema al detectar iconos blancos sobre fondo claro en la inspección visual. La última ejecución y sus resultados se registran al pie del informe.

La suite HTTP comprueba 401/403, viewer sin escritura, auditoría, rechazo de SQL arbitrario, límite de cuerpo y cuota. Las pruebas criptográficas usan claves RSA generadas para comprobar firma, expiración, emisor, audiencia, `azp` y escalamiento de rol. PostgreSQL prueba reintentos concurrentes, revisiones contradictorias, estados monotónicos, regiones/monedas, progresión nacional/local, histogramas históricos y retención sin perder agregados. No prueban ingreso real ni tráfico público.

| Perfil sintético | Ofertas | Ingestión | Ofertas/s | Lote p95 | Agregación | Consulta | Reintentos |
|---|---:|---:|---:|---:|---:|---:|---:|
| [100 cuentas](benchmarks/market-load-100.json) | 20,000 | 5.619 s | 3,559 | 466 ms | 581 ms | 7 ms | 0 |
| [1,000 cuentas](benchmarks/market-load-1000.json) | 200,000 | 18.522 s | 10,798 | 172 ms | 4,163 ms | 11 ms | 0 |
| [10,000 cuentas](benchmarks/market-load-10000.json) | 2,000,000 | 339.440 s | 5,892 | 355 ms | 27,003 ms | 9 ms | 14 |

Los perfiles de 100 y 1,000 se repitieron con la arquitectura final. La variación de throughput refleja arranque, caché, IO y cargas del equipo; no representa escalado lineal. Los tres completaron exactamente el tamaño esperado y se ejecutaron solo contra `conviene_test_load`.

La carga usa Ktor HTTP en proceso y PostgreSQL 17 local, 8 emisores concurrentes, lotes de 100, 200 ofertas por cuenta, tres regiones y una hora de observación. El entorno Windows tiene 12 procesadores lógicos; PostgreSQL conserva `shared_buffers=128MB`, `max_wal_size=1GB` y valores iniciales de checkpoint. No es una máquina dedicada ni un despliegue con TLS, red pública o Clerk real.

El perfil de 10,000 cuentas terminó con **2,000,000 de ofertas**: ingestión 339.440 s (5,892 ofertas/s), lote p50 38 ms y p95 355 ms incluyendo reintentos, agregación 27.003 s y consulta 9 ms. Hubo **14 reintentos HTTP 503**, recuperados con los mismos UUID sin duplicar el resultado. Es una prueba de recuperación, no de ausencia de errores transitorios. Resultado original: [market-load-10000.json](benchmarks/market-load-10000.json).

Para ese perfil, el esquema ocupó 2,741,698,560 bytes: tablas 1,613,832,192 e índices 1,127,866,368. WAL observado del clúster: 4,287,846,384 bytes. Heap al final: 56,389,024 bytes; suma de picos de pools de heap: 216,500,736 (no es RSS total ni pico simultáneo exacto). CPU del proceso JVM: 132.984 s; no incluye CPU de PostgreSQL. EXPLAIN ANALYZE usó índice en una única partición diaria y leyó tres agregados: ejecución SQL 0.029 ms, distinta de los 9 ms de la consulta completa.

Se observaron timeouts de bloqueo `55P03` en intentos grandes previos; se repartió telemetría en 64 grupos y se validó recuperación mediante reintentos. No se atribuyen todos los bloqueos a esa tabla sin evidencia por relación. El límite de 60 s del ejecutor Ktor también se corrigió para carga, usando un límite explícito de 15 min; no era una medición de saturación del servidor. Se corrigió lectura JDBC sin cursor para no cargar millones de filas en memoria. No se ejecutó el escenario de 100,000 cuentas/20 millones: este equipo y una sola hora sintética no representan ese entorno.

### Estimaciones de planificación, no capacidad certificada

Usando aproximadamente 1.4 kB por oferta con índices y 30 días de originales, sin compresión ni réplicas:

| Cuentas | Ofertas/día | Originales, 30 días |
|---:|---:|---:|
| 100 | 20,000 | ~0.84 GB |
| 1,000 | 200,000 | ~8.4 GB |
| 10,000 | 2,000,000 | ~84 GB |
| 100,000 | 20,000,000 | ~840 GB |

Agregar agregados, consentimientos, auditoría, WAL, temporales, respaldos y réplicas. Los agregados dependen de cohortes observadas (ciudad, plataforma, servicio, base, estado, hora y día de semana), no solo de cuentas; no se generan combinaciones vacías. La densidad del benchmark es baja y no estima el máximo de esas combinaciones. La retención de ofertas no afecta el historial financiero local.

Los cuellos de botella a verificar en staging son WAL/IO, bloqueos en ráfagas, reconstrucción repetida de días al llegar revisiones y crecimiento de cohortes. Siguiente paso de capacidad: medir carga distribuida en 24 horas, lectores simultáneos, varias instancias y atraso de trabajos antes de aumentar el servicio. No se afirma capacidad de producción para 100,000 usuarios.

## Pendientes externos

Faltan claves/configuración de Clerk, validación de ingreso y revocación en su instancia real, despliegue HTTPS y migraciones autorizadas, referencias nacionales comparables aprobadas, responsable y revisión legal de privacidad/eliminación de cuenta, configuración de Google Play y pruebas voluntarias con plataformas actuales. No se inventaron cifras nacionales: las fuentes investigadas y por qué no se sembraron están en MERCADO.md. No hay chatbot, proveedor IA ni servidor MCP: solo contratos analíticos preparados para integrarlos posteriormente.

## Archivos y revisión visual

Inventario: [EVOLUCION_ARCHIVOS.md](EVOLUCION_ARCHIVOS.md). Capturas nuevas de emulador sin datos personales: [Inicio](images/evolution-home.png), [configuración guiada](images/evolution-settings.png). El inicio real de Clerk y las vistas autenticadas del panel requieren la configuración externa; su compilación y pruebas de API no se presentan como validación visual autenticada.

## Cierre de comprobaciones locales

La última suite instrumentada terminó con **OK (23 tests)** en 99.098 s, incluyendo la corrección de contraste claro/oscuro. El APK y APK de pruebas compilaron nuevamente después del ajuste de sincronización que pausa la contribución ante una revisión remota de consentimiento; Lint y las 19 pruebas JVM Android permanecen en verde. El intercambio real con Clerk y sincronización pública siguen pendientes de configuración externa, no se deducen de estas pruebas.

[validation-final.json](benchmarks/validation-final.json) resume los conteos: núcleo 57, servidor 11 superadas más la carga opt-in omitida en la ejecución general, Android JVM 19, instrumentación 23 y web 4; los tres perfiles de carga se ejecutaron separadamente. No hubo fallos en las ejecuciones finales. El flujo CI se amplió con PostgreSQL aislado y validación de Vite; no se ejecutó GitHub Actions desde esta sesión. Se validó que las 21 operaciones de las 18 rutas OpenAPI tengan seguridad declarada y que sus referencias JSON existan.

No se hizo commit, push, despliegue, modificación de servicios externos ni migración de producción.

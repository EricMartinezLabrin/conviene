# Configurar y probar la evolución

## 1. Clerk (pendiente de configuración externa)

Actualización del 2 de diciembre de 2026: la clave pública de desarrollo proporcionada por el titular ya se configuró localmente en Android y el panel web. Ambos compilaron; se comprobó la conexión pública de Clerk y que Android muestra el formulario de acceso en el emulador. El `.env` local ya contiene el emisor de Clerk y el usuario administrador para el servidor de estadísticas. Todavía falta completar un ingreso con una cuenta real y comprobar la sincronización contra el servidor en ejecución. No se crearon cuentas de usuario ni se modificó la configuración remota de Clerk durante esta comprobación.

Crear o seleccionar una aplicación Clerk del titular, habilitar Native API para Android y los métodos de acceso deseados. Registrar paquete `com.fadetechs.conviene`, huellas SHA-256 debug/release y enlaces/callbacks exigidos por el método elegido. Registrar el origen web del panel. Revisar proveedores y telemetría de los SDK en la divulgación de privacidad. No se creó ni modificó ninguna instancia externa en esta implementación.

Android usa `clerkPublishableKey`; Vite usa `VITE_CLERK_PUBLISHABLE_KEY`. Son claves **públicas**. Ninguna clave secreta de Clerk debe entrar en Android o Vite. El servidor valida JWKS por HTTPS y no necesita una clave secreta para ese paso.

## 2. Android

### Si no sabes Kotlin

No necesitas editar código. Para probar el acceso, se configura una vez la clave pública de tu aplicación Clerk y se genera el instalador APK. En esta computadora la clave se guarda en `local.properties`, con el nombre `clerkPublishableKey`; ese archivo no se sube a Git. El panel web usa la misma clave pública en `admin/.env.local`.

Después de configurar la clave, para generar otro APK desde PowerShell en la carpeta de Conviene basta:

```powershell
.\gradlew.bat :app:assembleDebug
```

El instalador aparece en `app/build/outputs/apk/debug/app-debug.apk`. Instálalo en el teléfono y abre Conviene para iniciar sesión o crear tu cuenta. No debes pegar la clave secreta `sk_` en Android. Las estadísticas en línea y compras reales requieren además el servidor; la clave Clerk permite configurar el acceso, pero no configura esos servicios.

### Detalles técnicos y otras computadoras

JDK 17, SDK 36; Kotlin 2.2.21, KSP 2.3.5 y Hilt 2.57.2. Clerk UI 0.1.5 (API 0.1.31) es la combinación compilada con la base Android actual. Actualizarla exige comprobar conjuntamente metadatos Kotlin/Hilt y requisitos de AGP.

Las propiedades `-P` del siguiente comando tienen prioridad sobre `local.properties`. Sustituye los ejemplos por tus valores; no ejecutes los marcadores `TU_…` literalmente. `billingApiUrl` y `privacyPolicyUrl` también pueden guardarse en `local.properties`.

```powershell
.\gradlew.bat :app:assembleDebug `
  -PclerkPublishableKey=pk_test_TU_CLAVE_PUBLICA `
  -PbillingApiUrl=https://TU_API `
  -PprivacyPolicyUrl=https://TU_POLITICA
```

Instalar `app/build/outputs/apk/debug/app-debug.apk`. Sin clave Clerk se muestra configuración pendiente; no se simula un ingreso para usuarios. Iniciar sesión, decidir si importar datos antiguos y abrir Ajustes → Configuración guiada. Probar mínimos manuales, recomendaciones opcionales, confirmación y restauración. En Cuenta y estadísticas elegir apariencia y ciudad; la contribución empieza desactivada. Premium de desarrollo sigue disponible solo en debug y requiere cuenta.

Release exige clave `pk_live_`, API y política HTTPS. Un APK compilado sin claves para pruebas instrumentadas **no constituye una aplicación configurada para uso real**. Las pruebas inyectan identidad únicamente en el emulador mediante código de `androidTest`.

## 3. Backend

### Desarrollo local con PostgreSQL en Dokploy

El archivo `.env` se guarda en la raíz de `conviene`, junto a `.env.example`. El servidor ya lo carga automáticamente con `:server:run`; no tienes que exportar cada variable en PowerShell. Las variables que configures directamente en Dokploy tienen prioridad sobre el archivo. `.env` no se sube a Git ni se copia a la imagen Docker.

La configuración de desarrollo preparada usa tu conexión **externa** de PostgreSQL, tu instancia Clerk, tu usuario administrador y una clave HMAC aleatoria propia. Las compras están apagadas mediante `BILLING_ENABLED=false`: puedes probar cuentas, panel y estadísticas sin archivos de Google Play. Esto no concede Premium; las rutas de verificación de compras y RTDN responden `503 BILLING_DISABLED`. Para analizar ofertas reales en un APK debug puedes usar Premium de desarrollo dentro de la app.

### Servidor remoto en Dokploy

La API indicada por el titular es `https://conviene-server-gn2kze-52da9a-192-99-168-116.sslip.io`. Android usa esta URL en `billingApiUrl` de `local.properties`; el panel web la usa en `VITE_API_BASE_URL` de `admin/.env.local`. Ambos archivos son locales y no se versionan. Recompilar el APK y el panel después de cambiar la URL; si Vite está abierto, reiniciarlo para recargar las variables.

Comprobar `/health`: debe responder HTTP 200 y `ok`. Un 502 indica que el proxy no logra atender la solicitud desde la API; revisar los logs de ejecución del contenedor y que el dominio apunte al puerto 8080, con `HOST=0.0.0.0` y `PORT=8080`. La raíz `/` no tiene una página web; no sustituye la prueba de `/health`.

Con esta API remota, el teléfono puede usar Wi-Fi o datos móviles; no necesita estar en la red de la PC ni requiere iniciar el backend local. El panel sí se puede ejecutar localmente con `pnpm dev` desde `admin/`. En Dokploy, mantener los orígenes locales del panel en `ADMIN_ORIGINS` y `CLERK_AUTHORIZED_PARTIES`; al publicar el panel, añadir su origen HTTPS exacto. No usar la URL de la API como reemplazo del origen del panel.

La configuración de PostgreSQL sigue en el servidor. El dominio público de la API no reemplaza `JDBC_URL`, `DB_USER` ni `DB_PASSWORD`, y esas credenciales nunca se incluyen en el APK o el panel.

### Alternativa: probar todas las funciones sin Google Play con servidor local

1. Arranca el servidor con el comando siguiente y deja la terminal abierta.
2. Conecta el teléfono al Wi-Fi de la misma red que tu PC. Para esta alternativa, cambia `billingApiUrl` a la IP privada actual de tu PC (por ejemplo `http://192.168.1.4:8080`) y recompila el APK; cambia también `VITE_API_BASE_URL` a `http://localhost:8080` en el panel. Si Windows pregunta por Java, permite el acceso en redes privadas. No necesitas abrir un puerto público del backend.
3. Instala el APK debug actualizado e inicia sesión con Clerk. En **Premium → Premium de desarrollo**, activa el interruptor: simula una suscripción vigente durante 24 horas. Para renovarlo, desactívalo y vuelve a activarlo.
4. Configura vehículo, gastos y semáforos; acepta la lectura de pantalla y concede los permisos para probar el radar y los paneles de ofertas reales. La configuración guiada calcula recomendaciones localmente y consulta referencias cuando el servidor está disponible.
5. En **Ajustes → Cuenta y estadísticas**, selecciona la ciudad y acepta la contribución. Confirma en Mis gastos/Ajustes avanzados si el importe de cada plataforma ya descuenta comisión: los valores sin base identificada no se mezclan con métricas de pago al conductor. Las ofertas reales se guardan en una cola y se sincronizan con el servidor de desarrollo. Las ofertas del botón Simular no se envían al mercado.
6. En otra terminal ejecuta `cd admin` y `npm run dev`. Abre la dirección de Vite e inicia sesión con la cuenta administradora para revisar estadísticas y referencias.

El APK debug no consulta Google Play por defecto. `debugPlayBillingEnabled=true` permite volver a probar compras reales en debug, con API HTTPS y configuración de Google completas. Release siempre habilita Google Play, ignora los permisos Premium de desarrollo y exige HTTPS. Solo debug permite HTTP hacia IP privadas; las compras mantienen HTTPS incluso en debug. Clerk sigue siendo un ingreso real, independiente del permiso local de suscripción.

Validación local del modo dev (2 de diciembre de 2026): 22 pruebas unitarias Android y 24 pruebas instrumentadas pasaron en el emulador aislado `emulator-5560`, incluida la activación/desactivación de Premium sin Google Play y la contribución inicialmente desactivada. APK debug generado; Android Lint sin errores (38 advertencias). Se inspeccionaron BuildConfig y manifiesto release: compras habilitadas y HTTP bloqueado; no se generó un APK release. Estas comprobaciones no sustituyen el ingreso real con Clerk ni un envío de estadísticas al PostgreSQL de desarrollo; no se arrancó el servidor contra esa base ni se aplicaron migraciones remotas.

La dirección del backend está en `billingApiUrl` dentro de `local.properties` (archivo local no versionado). Si cambia la IP de la PC, actualiza ese valor y recompila el APK. Si usas el emulador, puedes compilar con `-PbillingApiUrl=http://10.0.2.2:8080`. Fuera de la red local el radar y los cálculos siguen funcionando con el acceso de desarrollo; los envíos esperan a recuperar la conexión, sujetos al límite de cola de 7 días. Para consultar datos en vivo fuera de esa red, configura una API de desarrollo HTTPS accesible desde el teléfono.

Para arrancar desde PowerShell en la carpeta `conviene`:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat -PserverOnly :server:run
```

Deja esa terminal abierta. Abre `http://localhost:8080/health`: debe mostrar `ok`. El archivo `.env` de desarrollo ya usa `HOST=0.0.0.0`, de modo que también admite conexiones desde el teléfono en la red local. En este escenario local, el panel debe apuntar a `http://localhost:8080` y el APK a la dirección privada de la PC. Esto no modifica el despliegue remoto.

**El primer arranque con `MARKET_ENABLED=true` crea/migra las tablas de mercado en la base configurada.** La comprobación inicial de conexión hecha para preparar `.env` fue de solo lectura y no aplicó esas migraciones. Si la base ya contiene información importante, respáldala antes de arrancar.

Clerk proporciona cuentas e inicio de sesión, no credenciales de Google Play. Pub/Sub es el servicio de Google que envía avisos automáticos cuando una suscripción se renueva, cancela o cambia. No necesitas configurarlo para estas pruebas de estadísticas; sus campos y la ruta del JSON quedaron comentados en `.env` y `.env.example`.

### Compras reales y despliegue

Para habilitar Google Play, cambia `BILLING_ENABLED` a `true` y completa `GOOGLE_APPLICATION_CREDENTIALS`, `PUBSUB_AUDIENCE` y `PUBSUB_SERVICE_ACCOUNT` según [PRODUCCION.md](PRODUCCION.md). Si omites `BILLING_ENABLED`, el servidor mantiene compras habilitadas por defecto y exige las credenciales reales; no crea compras ficticias. El archivo JSON debe permanecer fuera del repositorio. En Dokploy, `HOST` debe ser `0.0.0.0` para permitir que el proxy del contenedor alcance la API.

Añadir o adaptar en el entorno del servidor:

```dotenv
BILLING_ENABLED=true
MARKET_ENABLED=true
CLERK_ISSUER=https://TU_INSTANCIA.clerk.accounts.dev
CLERK_AUDIENCE=TU_AUDIENCIA_SI_FUE_CONFIGURADA
CLERK_AUTHORIZED_PARTIES=https://TU_PANEL
CLERK_ADMIN_SUBJECTS=user_ID_ADMIN
CLERK_VIEWER_SUBJECTS=user_ID_LECTOR
MARKET_HMAC_SECRET=SECRETO_ALEATORIO_DE_AL_MENOS_32_BYTES
ADMIN_ORIGINS=https://TU_PANEL
```

`CLERK_AUDIENCE` es opcional: omitirla si los tokens emitidos no tienen esa audiencia; no usar el texto de ejemplo. Las listas aceptan elementos separados por coma. Comprobar issuer exacto y `azp` real de los tokens web/nativos sin registrarlos en logs. En desarrollo web autorizar el origen exacto `http://localhost:5173`. Tokens nativos sin `azp` son admitidos. No asignar roles desde metadatos editables por usuarios. Guardar y respaldar `MARKET_HMAC_SECRET`: cambiarlo corta el vínculo con consentimientos y contribuciones anteriores, por lo que requiere una migración deliberada.

```powershell
.\gradlew.bat -PserverOnly :server:installDist
.\gradlew.bat -PserverOnly :server:run
```

Puerto por defecto 8080. El mismo servidor sirve compras y mercado. Vite se despliega como sitio estático separado, detrás de HTTPS; no requiere otro backend de negocio.

Antes del primer inicio con mercado: autorizar la migración, respaldar PostgreSQL completo y ensayar restauración. Flyway V1–V7 se ejecuta al iniciar y requiere permisos de esquema/DDL para particiones; usar un rol dedicado y aislar el acceso al servidor. Verificar `/health`, sesión `/v1/market/me` y salud administrativa. Probar lectura con viewer y denegación de escritura. Configurar límites de cuerpo, conexiones y solicitudes en el proxy, sin confiar en headers reenviados desde orígenes públicos.

Recuperación: detener instancias que escriben, conservar respaldo y registros de Flyway. Deshabilitar `MARKET_ENABLED` permite volver temporalmente a compras sin destruir estadísticas. Para volver a un binario antiguo de Android, conservar una exportación/imagen del almacenamiento de pruebas: Room no degrada de 2 a 1. No borrar volúmenes ni ejecutar `Flyway clean` en producción. Restaurar una base desde respaldo pierde aportaciones posteriores al respaldo; evaluar ese impacto antes de hacerlo. Las migraciones son aditivas y no se revierten borrando tablas en un sistema activo.

## 4. Panel web

```powershell
cd admin
npm ci
Copy-Item .env.example .env.local
# Completar VITE_CLERK_PUBLISHABLE_KEY y VITE_API_BASE_URL
npm run dev
```

Abrir la URL que muestra Vite, iniciar sesión con el sujeto autorizado y consultar Mercado, tendencias, Referencias, Retención/calidad, Operación y Regiones/auditoría. Las modificaciones presentan revisión y confirmación. El panel incluye ventas externas, regalos de días y equipos comerciales con permisos por rango; consulta `CONTRATO_ADMIN.md` para el flujo y las limitaciones. Para desplegar: `npm run build` y servir `admin/dist` como archivos estáticos; configurar fallback de rutas para el inicio de sesión.

## 5. Validación aislada

```powershell
.\gradlew.bat :core:test :server:test :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

Los tests PostgreSQL requieren `MARKET_TEST_JDBC_URL=jdbc:postgresql://127.0.0.1:55439/conviene_test_market`, usuario local de prueba `conviene_test` sin contraseña. **El fixture elimina exclusivamente el esquema `market` de esa base aislada**. Sin esa variable se omiten pruebas de integración, por lo que un build verde por sí solo no demuestra PostgreSQL. No ejecutar contra una base con datos que quieras conservar.

Ejecutar instrumentación solo sobre un emulador seleccionado, por ejemplo `adb -s emulator-5560 shell am instrument -w com.fadetechs.conviene.test/androidx.test.runner.AndroidJUnitRunner`. Nunca usar `-d` ni el teléfono activo del conductor. Asegurar que no haya captura manual u overlay de otra prueba abierto.

## 6. Carga reproducible

Crear localmente una base exclusiva `conviene_test_load`, usuario `conviene_test`. El test rechaza hosts remotos y otros nombres; **recrea el esquema de esa base en cada perfil**. Usa autenticación sintética inyectada exclusivamente en test hosting; no existe un bypass equivalente en el servidor de producción.

```powershell
$env:MARKET_LOAD_JDBC_URL='jdbc:postgresql://127.0.0.1:55439/conviene_test_load'
$env:MARKET_LOAD_USERS='100' # Después 1000, 10000; 100000 solo con recursos apropiados
.\gradlew.bat -PserverOnly :server:test --tests '*MarketLoadTest' --rerun-tasks
```

Cada perfil genera 200 ofertas/cuenta mediante peticiones HTTP Ktor en proceso, 8 emisores concurrentes, lotes de 100 y tres ciudades. Mide ingestión, percentiles de latencia por lote incluyendo reintentos, agregación, consulta, almacenamiento, heap/pico de heap, CPU del proceso JVM, WAL del clúster y EXPLAIN ANALYZE. Cuenta los reintentos HTTP 503 (hasta tres, con los mismos UUID y contenido); no los oculta como peticiones exitosas al primer intento. El test tiene un límite total de 15 minutos. No mide TLS, red pública, Clerk real ni un día distribuido en 24 horas. El JSON queda en `.gradle/market-load-N.json`; trasladar resultados revisados a documentación. No extrapolar throughput de un perfil a una garantía de capacidad diaria.

Objetivos iniciales para evaluación: lote p95 <1 s sin errores, consulta agregada <500 ms y recuperación completa del atraso. Un fallo de timeout, memoria o cuota es un límite observado, no debe ocultarse al informar resultados. Medir WAL, CPU, IO y particiones en un entorno de staging comparable antes de dimensionar producción. Las cifras por usuario son escenarios de planificación, no predicciones de clientes.

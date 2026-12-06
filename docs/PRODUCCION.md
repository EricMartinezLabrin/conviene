# Preparación de producción

Para la secuencia actual de publicación y el editor de precios del admin, consulta [GOOGLE_PLAY_LANZAMIENTO.md](GOOGLE_PLAY_LANZAMIENTO.md).

La configuración de cuentas Clerk, mercado y panel React se añade en [DESPLIEGUE_MERCADO.md](DESPLIEGUE_MERCADO.md). Esta guía conserva los requisitos independientes de compras y Google Play. No activar la recopilación real sin aprobar migración, privacidad y plazos de retención.

En producción, mantener `BILLING_ENABLED=true` (valor predeterminado cuando no se define). La plantilla `.env.example` está orientada a desarrollo y lo establece en `false`; cambiarlo al preparar compras reales. Las credenciales JSON y Pub/Sub no son necesarias cuando las compras se deshabilitan explícitamente, y ningún endpoint concede acceso Premium en ese modo.

## 1. Identidad y productos de Google Play

1. Crea la app **Conviene** con paquete `com.fadetechs.conviene`. Conserva esta identidad: no puede cambiarse para una publicación existente.
2. Configura Play App Signing y mantén la clave de subida fuera del repositorio.
3. Crea una suscripción con ID **`conviene_premium`**.
4. Añade planes base **`monthly`** (mensual) y **`annual`** (anual), con precios y disponibilidad para México y Chile.
5. En cada plan, configura una oferta de prueba de **7 días** para nuevos suscriptores elegibles. La app consulta las ofertas que Play devuelve y no promete prueba si la cuenta no es elegible.
6. Activa los planes y ofertas. Añade testers de licencia y una pista de pruebas internas. Los productos pueden tardar en propagarse.

El inicio de prueba confirma una suscripción con renovación automática. Las condiciones y precios deben ser visibles antes de comprar; cancelar en Google Play detiene la renovación y normalmente conserva acceso hasta la vigencia confirmada.

## 2. Google Cloud y permisos

1. Habilita **Google Play Android Developer API** en tu proyecto de Google Cloud.
2. Crea una cuenta de servicio para el servidor y concédele en Play Console los permisos mínimos para consultar compras/suscripciones y reconocerlas.
3. Usa credenciales de carga de trabajo si tu proveedor lo permite. Para el Compose de ejemplo, descarga una clave JSON y guárdala **fuera de esta carpeta**; móntala en modo lectura. Nunca la incluyas en la imagen ni el APK.
4. Crea un tema Pub/Sub para Real-time Developer Notifications y concede publicación a `google-play-developer-notifications@system.gserviceaccount.com`.
5. Configura el tema en la sección de notificaciones de monetización de Play Console.
6. Crea otra cuenta de servicio para autenticar el push de Pub/Sub. Configura una suscripción push HTTPS hacia `https://TU_DOMINIO/v1/google/rtdn`, autenticación OIDC, audiencia exactamente igual a `PUBSUB_AUDIENCE`, y el correo de esa cuenta en `PUBSUB_SERVICE_ACCOUNT`.
7. Configura los permisos IAM necesarios para que Pub/Sub emita el token OIDC de esa cuenta. Usa los controles de IAM de Google Cloud, sin claves de servicio para los pushes.

## 3. Servidor y base de datos

Copia `.env.example` como `.env` y reemplaza los valores. El archivo no debe versionarse.

```text
DB_PASSWORD=<contraseña aleatoria larga>
PLAY_CREDENTIALS_FILE=<ruta absoluta externa al repositorio>
PUBSUB_AUDIENCE=https://TU_DOMINIO/v1/google/rtdn
PUBSUB_SERVICE_ACCOUNT=<cuenta de servicio del push>
```

Con Docker instalado:

```powershell
docker compose up --build -d
```

Esta orden **crea una base de datos persistente**. Ejecútala únicamente al preparar tu despliegue autorizado. La implementación no ejecuta esta operación por ti.

El servidor escucha en **8080** y Compose expone solo **127.0.0.1:8080**. Configura un proxy inverso con TLS válido, límite de cuerpo de 32 KiB, límite de solicitudes para `/v1/purchases/verify` y timeouts. No publiques PostgreSQL. El limitador interno identifica la conexión directa y no confía en cabeceras de IP; tras un proxy su límite se comparte entre clientes, por lo que debes dimensionarlo y aplicar el límite público en el proxy antes de abrir tráfico masivo.

Para Dokploy, usa el Dockerfile `server/Dockerfile` con contexto raíz, PostgreSQL persistente y las mismas variables. Mantén credenciales fuera del contexto de construcción.

Variables del proceso sin Compose:

```text
JDBC_URL=jdbc:postgresql://HOST:5432/conviene
DB_USER=conviene
DB_PASSWORD=...
GOOGLE_APPLICATION_CREDENTIALS=/ruta/externa/credenciales.json
PUBSUB_AUDIENCE=https://TU_DOMINIO/v1/google/rtdn
PUBSUB_SERVICE_ACCOUNT=...
PORT=8080
```

Compilación del servidor sin Android SDK:

```powershell
.\gradlew.bat -PserverOnly :server:test :server:installDist
```

Al arrancar crea las dos tablas iniciales de forma aditiva e idempotente. Realiza respaldos PostgreSQL antes de futuras migraciones. No borres el volumen para actualizar ni como solución a errores.

## 4. Contrato HTTP

- `GET /health`: disponibilidad del proceso.
- `POST /v1/purchases/verify`: JSON `{ "purchaseToken": "...", "productId": "conviene_premium" }`. Restaura/consulta acceso contra Google y reconoce una compra válida si es necesario. El token es un secreto de acceso: requiere HTTPS, no debe registrarse ni incluirse en URLs públicas.
- Respuesta: `{ "active": true, "expiresAt": 0, "verifiedAt": 0, "status": "SUBSCRIPTION_STATE_ACTIVE" }`; tiempos Unix en milisegundos, valores de ejemplo reemplazados por Google.
- `POST /v1/google/rtdn`: sobre Pub/Sub autenticado con OIDC; vuelve a consultar Google antes de actualizar. Un emisor o audiencia incorrectos recibe 401. Si Google falla devuelve error para que Pub/Sub reintente.
- Errores: 400 para entrada inválida, 429 por límite, 503 si no es posible verificar.

No envíes a estos endpoints viajes, ubicaciones, capturas, importes de ofertas ni datos de pasajeros. No hay endpoint de creación manual de acceso Premium.

## 5. Compilar y probar compras

```powershell
.\gradlew.bat :app:bundleRelease -PbillingApiUrl=https://TU_DOMINIO -PprivacyPolicyUrl=https://URL_PUBLICA_DE_PRIVACIDAD
```

Las tareas release fallan si alguna de las dos URL falta o no es HTTPS pública. `-PskipReleaseChecks=true` solo sirve para inspeccionar el binario en local (16 KB, tamaño); ese AAB no debe subirse.

Configura firma de subida en Android Studio antes de distribuir: la configuración del repositorio no contiene claves privadas. Sube el AAB a pruebas internas, instala desde Play con una cuenta tester y prueba compra, prueba gratuita, restauración, cancelación, expiración y cuenta no elegible.

Envía una notificación de prueba desde Play Console, verifica respuesta 204 y confirma posteriormente una actualización real de suscripción. Un ping 204 por sí solo no acredita compras.

El acceso sin conexión dura hasta 24 h desde la última verificación local y nunca más allá del vencimiento. Cambiar el reloj o manipular el cliente no tiene una protección absoluta; la autoridad para renovaciones y compras sigue siendo Google.

## 6. Publicación y operación

- Publica política de privacidad y declaraciones de accesibilidad, captura, ubicación y servicios en primer plano consistentes con el funcionamiento real.
- Verifica requisitos vigentes de target SDK y Play Billing antes de subir. El proyecto parte de SDK 36 y Billing 8.0.0; actualiza Billing si la fecha de publicación exige una versión posterior.
- Justifica el servicio `specialUse` de overlay durante la revisión; la aprobación no está garantizada por compilar el manifiesto. La captura tiene su propio tipo `mediaProjection`.
- Observa salud del proceso, errores de Google, respuestas 503, retrasos/reintentos Pub/Sub y estado PostgreSQL. No habilites logs de cuerpos o cabeceras de autorización.
- Limita retención de recibos de notificación y suscripciones según tu política de datos. No guardan contenido del conductor, pero siguen siendo datos operativos sensibles.
- Para revertir una versión del servidor, conserva PostgreSQL y despliega la imagen anterior compatible. Para Android, no distribuyas versiones con migración destructiva.

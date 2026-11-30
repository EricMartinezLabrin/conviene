# Contrato del panel administrador de Conviene

Versión de diseño: 1.0 · 30 de noviembre de 2026.

**Estado: las rutas administrativas de este documento son una propuesta para implementar, no endpoints disponibles.** El backend del repositorio solo verifica Google Play. Este archivo permite construir el frontend con mocks y define lo que debe implementar el backend y consumir Android. No se ha confirmado una URL desplegada.

## 1. Dónde conectar el frontend

| Entorno | URL base | Estado |
| --- | --- | --- |
| Desarrollo | `http://localhost:8080` | Puerto por defecto del servidor; requiere arrancarlo y configurar sus dependencias |
| Producción | `https://TU_DOMINIO_API` | Sustituir cuando exista un despliegue HTTPS |

Configurar la URL como `ADMIN_API_BASE_URL` en la configuración del frontend, usando el mecanismo de su framework. No es una variable que el servidor actual lea. Si el navegador y la API están en orígenes diferentes, hay que implementar CORS con los orígenes exactos permitidos; actualmente no está configurado. También se puede publicar frontend y API detrás del mismo proxy y origen.

El frontend no se conecta a PostgreSQL ni a Google Play directamente. No debe contener claves de servicio, contraseñas de base de datos ni credenciales de Pub/Sub.

## 2. API que realmente existe hoy

Implementación: `server/src/main/kotlin/com/fadetechs/conviene/server/Main.kt`.

| Método | Ruta | Autorización actual | Resultado |
| --- | --- | --- | --- |
| GET | `/health` | Ninguna | `200`, texto `ok`; comprueba el proceso, no la salud de PostgreSQL o Google |
| POST | `/v1/purchases/verify` | Token de compra en el cuerpo; consulta Google | `200`, acceso verificado por Google Play |
| POST | `/v1/google/rtdn` | Bearer OIDC de la cuenta de servicio de Pub/Sub, con audiencia verificada | `204`, notificación procesada |

Solicitud real de verificación:

```json
{
  "purchaseToken": "TOKEN_DE_COMPRA_DE_GOOGLE_PLAY",
  "productId": "conviene_premium"
}
```

Respuesta ilustrativa real de acceso; tiempos Unix en **milisegundos**:

```json
{
  "active": true,
  "expiresAt": 1893456000000,
  "verifiedAt": 1796032800000,
  "status": "SUBSCRIPTION_STATE_ACTIVE"
}
```

El serializador actual puede omitir propiedades que tengan su valor predeterminado: `active=false`, `expiresAt=0`, `verifiedAt=0`, `status="UNCONFIGURED"`. El consumidor debe aplicar esos valores si faltan. Los ejemplos no son una suscripción que se pueda activar copiándolos.

Errores actuales: `400` entrada inválida, `401` notificación sin autorización, `429` límite de verificación y `503` fallo de verificación. Cuerpo: `{"error":"Invalid request"}`, `{"error":"Unauthorized"}`, `{"error":"Try later"}` o `{"error":"Verification temporarily unavailable"}`. Verificación admite un cuerpo de hasta 16 KiB y limita a 30 solicitudes/minuto por conexión/IP directa; RTDN admite hasta 32 KiB. Las cabeceras de IP reenviada no se consideran confiables.

Estas rutas **no son una API administrativa**. La tabla `subscriptions` guarda hashes de tokens, producto, estado y vigencias; no tiene usuarios, correos, cuentas administradoras, facturación cobrada ni estadísticas de viajes. Editar esa tabla manualmente no implementa una activación: la próxima consulta a Google puede reemplazar el estado y la app no tiene un usuario al que vincularla.

## 3. Autenticación prevista para el administrador — pendiente

Todas las rutas `/v1/admin/*` requieren:

```http
Authorization: Bearer <ACCESS_TOKEN_DEL_ADMINISTRADOR>
Accept: application/json
Content-Type: application/json
```

- Identidad por OAuth/OIDC con Authorization Code + PKCE; proveedor aún por configurar. Las rutas de login pertenecen al proveedor, no existen en este backend.
- El servidor valida firma, emisor, audiencia y vencimiento del access token, y autoriza el rol en cada operación. No acepta un ID token como sustituto del access token.
- Roles previstos: `admin` puede consultar y modificar accesos; `viewer` solo consulta. La asignación de roles es del servidor/proveedor, nunca del cuerpo enviado por el navegador.
- El frontend obtiene tokens mediante el SDK del proveedor y los mantiene en memoria. No incrustar una clave de administración compartida en el bundle.
- `401`: sesión ausente o vencida. `403`: sesión válida sin permiso. Ocultar un botón no sustituye la autorización del servidor.

`GET /v1/admin/me` → `200`:

```json
{
  "id": "adm_01",
  "email": "admin@example.com",
  "displayName": "Administrador de prueba",
  "role": "admin"
}
```

## 4. Convenciones del contrato propuesto

- JSON con nombres `camelCase`. IDs opacos que el frontend no interpreta.
- Fechas administrativas en ISO 8601 UTC: `2026-12-30T18:00:00Z`. La API real de compras y el DTO `Entitlement` de Android mantienen sus milisegundos.
- El servidor decide si un acceso está activo usando su reloj. El vencimiento es exclusivo: a la hora exacta de `expiresAt` ya está vencido.
- Paginación: `limit=25` por defecto, máximo 100; `cursor` opaco. Respuesta `{ "items": [], "nextCursor": null, "total": 0 }`. `total` cuenta todos los resultados filtrados, no solo la página. Orden de usuarios: registro descendente, con ID como desempate.
- Búsqueda `search` por correo, nombre o ID. País: `country=MX|CL`. Todas las entradas se validan en servidor.
- Los ejemplos siguientes son **datos ficticios para mocks**. Un `404` actual de estas rutas significa que falta implementarlas; no significa que no haya usuarios o estadísticas.
- `effectiveAccess` siempre contiene `active` (booleano), `sources` (lista sin duplicados de `manual` y/o `google_play`), `expiresAt` (fecha ISO o `null` si está inactivo) y `checkedAt` (fecha ISO). Un acceso inactivo lleva `sources: []`. Estos objetos administrativos no se envían directamente al decodificador `Entitlement` de Android.

## 5. Usuarios y detalle

### Listar

`GET /v1/admin/users?search=&country=MX&access=active&source=manual&limit=25`

Filtros opcionales: `search`, `country`, `access=active|inactive`, `source=manual|google_play`; además `limit` y `cursor`. `source` filtra por una fuente actualmente vigente. Un usuario puede tener ambas fuentes y debe aparecer una sola vez.

`200`:

```json
{
  "items": [
    {
      "id": "usr_01",
      "email": "conductor@example.com",
      "displayName": "Conductor de prueba",
      "country": "MX",
      "createdAt": "2026-11-30T18:00:00Z",
      "effectiveAccess": {
        "active": true,
        "sources": ["manual"],
        "expiresAt": "2026-12-30T18:00:00Z",
        "checkedAt": "2026-11-30T18:00:00Z"
      }
    }
  ],
  "nextCursor": null,
  "total": 1
}
```

`GET /v1/admin/users/{userId}` → `200`: el mismo objeto de usuario, más:

```json
{
  "currentManualGrant": {
    "id": "grant_01",
    "userId": "usr_01",
    "startsAt": "2026-11-30T18:00:00Z",
    "expiresAt": "2026-12-30T18:00:00Z",
    "revokedAt": null,
    "reason": "Acceso de prueba autorizado",
    "createdBy": "adm_01",
    "createdAt": "2026-11-30T18:00:00Z",
    "updatedAt": "2026-11-30T18:00:00Z",
    "version": 1
  },
  "googlePlayAccess": null
}
```

El fragmento anterior se añade al usuario; no sustituye sus campos. `currentManualGrant` es `null` cuando no hay concesión vigente. `googlePlayAccess` es `null` si no hay compra vinculada, o `{ "active": true, "productId": "conviene_premium", "status": "SUBSCRIPTION_STATE_ACTIVE", "expiresAt": "2026-12-30T18:00:00Z", "verifiedAt": "2026-11-30T18:00:00Z" }`. Nunca devuelve el token de compra ni su hash.

El contrato no incluye alta de usuarios desde el panel: primero debe existir una cuenta autenticada y vinculada a Android. No se identifica al conductor mediante el correo escrito libremente por otra persona, Android ID, IMEI o un token de compra pegado en el navegador.

## 6. Activar, ampliar y revocar acceso manual

Todas estas operaciones requieren rol `admin`, motivo de 5 a 500 caracteres y auditoría. No ejecutan cobros ni cancelan pagos de Google Play. La confirmación de la interfaz debe mostrar el usuario, el vencimiento y la operación antes de enviarla.

Las mutaciones requieren `Idempotency-Key: <UUID>`: la misma clave con el mismo método, ruta y cuerpo reproduce el resultado original sin duplicar operaciones ni auditoría; la misma clave con otro cuerpo devuelve `409`. El frontend conserva la clave al reintentar por un fallo de red, y usa una nueva para una nueva intención. El servidor persiste la deduplicación, acotada por administrador, durante al menos 24 h.

### Activar

`POST /v1/admin/users/{userId}/manual-grants`

```json
{
  "expiresAt": "2026-12-30T18:00:00Z",
  "reason": "Acceso de prueba autorizado"
}
```

El inicio es inmediato según el reloj del servidor. `expiresAt` debe estar en el futuro. Solo se permite una concesión manual vigente por usuario: si ya existe, `409 MANUAL_GRANT_EXISTS`; ampliar requiere la ruta siguiente. Una concesión vencida o revocada se conserva en el historial y una nueva recibe otro ID.

`201`:

```json
{
  "grant": {
    "id": "grant_01",
    "userId": "usr_01",
    "startsAt": "2026-11-30T18:00:00Z",
    "expiresAt": "2026-12-30T18:00:00Z",
    "revokedAt": null,
    "reason": "Acceso de prueba autorizado",
    "createdBy": "adm_01",
    "createdAt": "2026-11-30T18:00:00Z",
    "updatedAt": "2026-11-30T18:00:00Z",
    "version": 1
  },
  "effectiveAccess": {
    "active": true,
    "sources": ["manual"],
    "expiresAt": "2026-12-30T18:00:00Z",
    "checkedAt": "2026-11-30T18:00:00Z"
  }
}
```

### Ampliar

`PATCH /v1/admin/manual-grants/{grantId}`

```json
{
  "expiresAt": "2027-01-30T18:00:00Z",
  "reason": "Ampliación de prueba autorizada",
  "expectedVersion": 1
}
```

`200`: `{ "grant": <concesión actualizada>, "effectiveAccess": <acceso recalculado> }`; `version` aumenta. Solo se amplían concesiones vigentes, con fecha posterior al vencimiento actual. No se edita el usuario ni se convierte una concesión revocada en activa. Versión obsoleta: `409 VERSION_CONFLICT`; el frontend vuelve a cargar el detalle antes de una nueva confirmación.

### Revocar

`POST /v1/admin/manual-grants/{grantId}/revoke`

```json
{
  "reason": "Finalizó el periodo de prueba",
  "expectedVersion": 2
}
```

`200`: el mismo envoltorio `grant` + `effectiveAccess`. La concesión registra `revokedAt` del servidor y aumenta su versión. Una petición repetida con la misma clave idempotente devuelve el mismo resultado. No se borra el registro.

**Revocar acceso manual no revoca una compra vigente de Google Play.** Si también existe compra válida, `effectiveAccess.active` sigue siendo `true` y `sources` contiene `google_play`. La interfaz debe mostrar ese resultado, no asumir que revocar un permiso manual desactiva toda la cuenta.

### Historial

`GET /v1/admin/users/{userId}/manual-grants?limit=25` → envoltorio paginado con objetos de concesión vigentes, vencidos y revocados, ordenados por creación descendente.

## 7. Estadísticas administrativas

Se incluyen estadísticas de usuarios y accesos. No se presentan como ingresos cobrados: una verificación de Google o una activación manual no prueba un cobro. Hoy los viajes, ofertas, gastos y ganancias se guardan localmente en Android, por lo que no hay estadísticas globales de esos datos en el servidor.

### Resumen

`GET /v1/admin/stats/summary?from=2026-11-01&to=2026-11-30&timeZone=America%2FMexico_City&country=MX`

`from` y `to` son fechas de calendario inclusivas en `timeZone` IANA; el servidor convierte a un rango UTC de inicio inclusivo y final exclusivo del día siguiente. Por defecto: últimos 30 días incluyendo hoy, zona `America/Mexico_City`, todos los países. Máximo 366 días. Fecha invertida o zona inválida: `400`.

`200`, ejemplo ficticio:

```json
{
  "generatedAt": "2026-11-30T18:00:00Z",
  "range": {"from":"2026-11-01","to":"2026-11-30","timeZone":"America/Mexico_City","country":"MX"},
  "current": {
    "registeredUsers": 100,
    "usersWithAccess": 35,
    "usersWithManualAccess": 20,
    "usersWithGooglePlayAccess": 18,
    "activeManualGrants": 20,
    "usersExpiringWithin7Days": 4
  },
  "period": {"newUsers":12,"manualGrantsCreated":8,"manualGrantsRevoked":2},
  "historyAvailableFrom": "2026-11-01T00:00:00Z"
}
```

`current` representa el instante `generatedAt`, no el final del rango elegido. `period` cuenta eventos dentro del rango. `country` se aplica a ambos. Los usuarios con acceso se cuentan por unión de fuentes: 20 manuales y 18 de Play pueden dar 35 usuarios únicos por solapamiento. La expiración en 7 días usa el vencimiento efectivo considerando todas las fuentes, no el de una concesión aislada. No confundir `usersWithAccess` con usuarios que abrieron la app recientemente.

### Serie diaria

`GET /v1/admin/stats/daily` con los mismos filtros → `200`:

```json
{
  "range": {"from":"2026-11-01","to":"2026-11-30","timeZone":"America/Mexico_City","country":"MX"},
  "historyAvailableFrom": "2026-11-01T00:00:00Z",
  "items": [
    {"date":"2026-11-01","newUsers":2,"manualGrantsCreated":1,"manualGrantsRevoked":0}
  ]
}
```

La respuesta completa contiene cada día del rango, en orden ascendente. Cero significa un día cubierto sin eventos; `null` significa dato histórico no disponible, por ejemplo antes de instrumentar el registro. No reconstruir series históricas usando solo el estado actual de la tabla de compras. Si un rango incluye datos incompletos, los contadores de periodo afectados son `null` y el frontend indica “Sin historial suficiente”, sin reemplazarlo por cero.

Si posteriormente se solicitan estadísticas de uso del radar, ofertas o ganancias, se necesita un contrato adicional de agregados desde Android, con información al usuario, minimización y retención. Este contrato no autoriza subir capturas, direcciones ni datos de pasajeros.

## 8. Auditoría

`GET /v1/admin/audit?userId=usr_01&limit=25` → envoltorio paginado. Filtros opcionales adicionales: `actorId`, `action`, `from`, `to`, `timeZone`, con las mismas reglas de fechas.

Elemento:

```json
{
  "id": "audit_01",
  "actorId": "adm_01",
  "userId": "usr_01",
  "grantId": "grant_01",
  "action": "manual_grant.created",
  "reason": "Acceso de prueba autorizado",
  "occurredAt": "2026-11-30T18:00:00Z",
  "before": null,
  "after": {"expiresAt":"2026-12-30T18:00:00Z","revokedAt":null,"version":1}
}
```

Acciones: `manual_grant.created`, `manual_grant.extended`, `manual_grant.revoked`. La ampliación y revocación registran `before` y `after`. Cambio, control de concurrencia, registro idempotente y auditoría se confirman en una única transacción. No existe una ruta para editar o borrar la auditoría desde el panel. No incluir credenciales ni tokens en motivos o logs.

## 9. Errores de la API propuesta

La API administrativa usa este formato, distinto del error simple de la API legacy de compras:

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Revisa los campos indicados",
    "fields": {"expiresAt":"Debe ser una fecha futura"},
    "requestId": "req_01"
  }
}
```

| HTTP | Código/uso | Comportamiento del frontend |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | Mostrar errores en los campos |
| 401 | `UNAUTHENTICATED` | Recuperar sesión o solicitar login |
| 403 | `FORBIDDEN` | Mostrar falta de permiso |
| 404 | `USER_NOT_FOUND` / `GRANT_NOT_FOUND` | Volver al listado y actualizar |
| 409 | `VERSION_CONFLICT` / `MANUAL_GRANT_EXISTS` / `GRANT_NOT_ACTIVE` / `IDEMPOTENCY_CONFLICT` | Recargar detalle; no repetir cambios a ciegas |
| 429 | `RATE_LIMITED` | Respetar `Retry-After` |
| 503 | `SERVICE_UNAVAILABLE` | Permitir reintentar; conservar la clave idempotente si fue una mutación |

El panel distingue carga, lista vacía, falta de permiso y fallo de red. Tras una mutación exitosa actualiza el detalle, lista y estadísticas desde el servidor. No incrementa contadores ni marca al conductor activo solo por haber pulsado un botón.

## 10. Conexión necesaria con Android — pendiente

El APK actual no tiene login de usuarios ni consulta de concesiones manuales. Además, si Google Play no devuelve compras, `Subscriptions.refresh()` guarda acceso inactivo. Por tanto, **implementar únicamente el frontend administrativo no activa el APK actual**.

Contrato previsto para la app, autenticado con la identidad del conductor, sin rol administrativo:

| Método | Ruta nueva | Propósito |
| --- | --- | --- |
| POST | `/v1/me/register` | Alta idempotente del perfil autenticado; cuerpo `{"displayName":"Conductor de prueba","country":"MX"}`; `200` con ID y perfil |
| GET | `/v1/me/entitlement` | Acceso efectivo para el usuario del token; `200` con el DTO Android `Entitlement` |
| POST | `/v1/me/purchases/verify` | Verificar una compra y vincularla de forma segura al usuario autenticado; mismo cuerpo de la ruta legacy; devuelve acceso efectivo |

El usuario se resuelve por el sujeto verificado del proveedor de identidad; no por un `userId` recibido en el cuerpo. El correo se obtiene de una identidad verificada. La vinculación de compras requiere comprobar la asociación de cuenta en Google Play, además del token válido, e impedir reasignaciones entre usuarios. No exponer tokens de compra al panel.

Reglas del acceso efectivo:

1. Manual vigente: inicio alcanzado, sin revocación y vencimiento futuro.
2. Google Play vigente: estado confirmado por Google según la política existente; cancelar renovación no necesariamente termina el acceso antes del vencimiento.
3. Acceso activo si cualquiera de las dos fuentes está vigente. El vencimiento efectivo es el mayor de las fuentes vigentes. Si ninguna lo está: `active=false`, `expiresAt=0`.
4. Para Android, `status` puede ser `MANUAL_ACTIVE`, `GOOGLE_PLAY_ACTIVE`, `MULTIPLE_ACTIVE` o `INACTIVE`; `verifiedAt` y `expiresAt` son milisegundos. Deben enviarse todas las propiedades, incluso cuando valen cero o falso.
5. Android consulta acceso al iniciar sesión, al iniciar el radar y al volver al primer plano; mientras el radar está activo, como máximo cada 15 minutos. Debe poder revalidar aunque el conductor no tenga ninguna compra en Play. El resultado de Play por sí solo no borra un permiso manual vigente.
6. El acceso sin conexión conserva el límite actual: hasta 24 h desde la última comprobación y nunca después del vencimiento. Una revocación administrativa no es instantánea en un teléfono desconectado; puede conservar acceso cacheado hasta ese límite. Una activación tampoco llega a un equipo desconectado.

El panel debe mostrar “Acceso concedido en servidor; pendiente de sincronizar en el teléfono” si solo conoce el éxito de la concesión. Ninguna respuesta administrativa de este contrato confirma que el APK la haya recibido.

## 11. Trabajo pendiente para tener un panel funcional

- Backend: identidad/roles, usuarios, vínculo de compras, concesiones manuales, resolución de acceso efectivo, transacciones/auditoría/idempotencia y todas las rutas nuevas anteriores.
- Persistencia: migraciones aditivas para perfiles, concesiones, auditoría, claves idempotentes y eventos necesarios para estadísticas. Conservar las compras existentes; no inventar titulares para hashes antiguos ni borrar datos para migrar.
- Infraestructura: proveedor OIDC, URL pública HTTPS, proxy/CORS, secretos del servidor y límites por identidad. Los permisos de Pub/Sub no sirven como sesión de administrador.
- Android: login/perfil, vinculación segura de cuenta y consulta del acceso efectivo sin depender exclusivamente de compras de Play. Mantener el acceso de desarrollo separado y solo en debug.
- Frontend: login, estadísticas, listado/detalle, alta/ampliación/revocación de acceso manual e historial. Puede desarrollarse con mocks de este contrato; debe indicar si aún está en modo demo.
- Verificación: `viewer` no puede modificar; un conductor no puede llamar rutas admin ni consultar a otro usuario; expiración, revocación, doble fuente, reintentos, cambios simultáneos, fechas/zonas, historial incompleto y sincronización real en Android.

Esta entrega documenta el contrato. No implementa esas rutas, no modifica suscripciones y no ejecuta migraciones ni despliegues.

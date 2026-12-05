# Contrato del panel administrador de Conviene

Implementación local: 2 de diciembre de 2026. Este documento reemplaza la propuesta anterior. El despliegue remoto se verifica por separado.

## Conexión y acceso

Frontend React/Vite: `admin/`. Configurar `VITE_API_BASE_URL` y `VITE_CLERK_PUBLISHABLE_KEY` en `admin/.env.local`. API local: `http://localhost:8080`. Público: HTTPS. `ADMIN_ORIGINS` y `CLERK_AUTHORIZED_PARTIES` deben incluir el origen exacto del panel.

Todas las rutas siguientes requieren `Authorization: Bearer <JWT de Clerk>`. Los rangos se resuelven en el servidor; no se aceptan roles enviados por el navegador ni metadatos editables del usuario. Los sujetos de `CLERK_ADMIN_SUBJECTS` son superadmins. Las cuentas de líderes y vendedores se asignan desde Equipo; no requieren claves secretas de Clerk en el panel.

## Rangos y aislamiento

| Rango | Información comercial | Estadísticas de viajes |
| --- | --- | --- |
| Superadmin | Todos los clientes, ventas, cobros, regalos y equipos | Globales, con administración de referencias y operación |
| Líder de país | Ventas propias y del equipo, incluso de clientes de otro país; nunca ventas de otro líder ni del superadmin | Su país, aunque otro equipo opere allí |
| Vendedor de líder | Sus clientes y ventas | Sin acceso a consultas estadísticas de otros conductores |
| Vendedor directo del superadmin | Sus clientes y ventas, más clientes y ventas de su superadmin directo; no las de otros vendedores | Sin acceso global |

La excepción del vendedor directo permite consultar ventas del superadmin, pero no anularlas ni administrar equipos. Un líder puede crear/desactivar sus vendedores; solo el superadmin crea líderes o vendedores directos. No se permite cambiar rango, país ni superior de una asignación existente desde la API: una reasignación requiere un procedimiento deliberado. Desactivar al líder bloquea el acceso comercial de su equipo.

La pertenencia del cliente y la venta se guarda al registrarlos, no se reconstruye a partir del país del cliente. Dos líderes del mismo país quedan aislados comercialmente. La auditoría comercial completa es exclusiva del superadmin. Las cuentas `viewer` anteriores conservan solo sus permisos estadísticos, sin acceso a ventas.

## Operación desde el panel

1. Iniciar sesión con la cuenta superadmin ya autorizada.
2. En **Equipo**, registrar User ID de Clerk, nombre, rango, país y superior. Las personas deben tener previamente una cuenta de Clerk.
3. En **Clientes y cuentas**, registrar nombre, país y User ID exacto del cliente. El usuario puede copiarlo desde Ajustes → Cuenta y estadísticas en Android. Email/teléfono son opcionales. El formulario no crea usuarios ni contraseñas en Clerk.
4. En **Ventas y estadísticas**, elegir cliente, importe realmente recibido, moneda, medio, días y una nota/referencia. Revisar y confirmar.
5. Para regalar días, elegir **Días de regalo**: importe cero obligatorio. Para una venta pagada, el importe debe ser positivo. Monedas actuales: MXN y CLP; los totales se separan, sin conversión.
6. En Android, abrir **Premium → Actualizar acceso de mi cuenta**, o reabrir la app con conexión. No se necesita el interruptor debug para consumir estos días.

El panel registra cobros externos en efectivo, tarjeta, transferencia u otra plataforma. No procesa tarjetas, crea cargos, confirma depósitos automáticamente ni guarda datos de tarjeta. Los reportes comerciales no incorporan importes automáticos de Google Play: la integración actual de Play verifica acceso, no reportes financieros.

## API comercial implementada

| Método | Ruta | Función |
| --- | --- | --- |
| GET | `/v1/admin/commerce/me` | Rango, país, superior y tipo de superior |
| GET / PUT | `/v1/admin/commerce/team` | Listar / crear o activar-desactivar miembros dentro del alcance |
| GET | `/v1/admin/commerce/customers?search=...` | Hasta 100 clientes visibles; nombre o email parcial sin distinguir mayúsculas, o User ID exacto. Se ignoran espacios al inicio/final. |
| GET | `/v1/admin/commerce/customers/{id}/access` | Consultar la vigencia manual de un cliente visible |
| POST | `/v1/admin/commerce/customers` | Registrar cliente; UUID estable para reintentos |
| GET | `/v1/admin/commerce/sales?from=...&until=...&country=MX&method=CASH&before=...` | Totales del rango completo y página de 100 registros visibles |
| POST | `/v1/admin/commerce/sales` | Registrar cobro/regalo y conceder días en una transacción |
| POST | `/v1/admin/commerce/sales/{id}/void` | Anular dentro del alcance; motivo obligatorio |
| GET | `/v1/admin/commerce/audit?before=...` | Auditoría superadmin; 50 registros por página |
| GET | `/v1/account/access` | Vigencia manual exclusivamente de la cuenta autenticada |

Crear cliente:

```json
{"id":"12345678-1234-4234-8234-123456789001","subject":"user_IDDELCLIENTE","name":"Cliente","country":"MX","email":"","phone":""}
```

Registrar venta (no sustituir el ID al reintentar la misma operación):

```json
{"id":"12345678-1234-4234-8234-123456789002","customer":"12345678-1234-4234-8234-123456789001","amount":"150.00","currency":"MXN","method":"CASH","days":30,"note":"Cobro recibido presencialmente"}
```

Medios: `CASH`, `CARD`, `TRANSFER`, `PLATFORM`, `GIFT`. Días enteros: 1–3660. Importes decimales como string, máximo dos decimales. No se admiten negativos. Un reintento con el mismo UUID y datos diferentes devuelve `409`. Las extensiones concurrentes de una misma cuenta se serializan incluso si existen fichas del cliente en diferentes equipos.

Tiempos en milisegundos UTC. `from` incluido, `until` excluido; ventana máxima de cinco años por consulta. `before` es el cursor opaco `nextBefore` de la respuesta. Los totales no se limitan a la página mostrada. Las anulaciones se conservan en el listado y quedan fuera de los totales. Respuestas de error: `{"error":"CODIGO"}`; 400 entrada inválida, 401 sesión, 403 alcance, 404 recurso inaccesible, 409 conflicto, 429 límite.

## Vigencia, anulaciones y Google Play

Cada día equivale a 24 horas. Se suma a la vigencia manual existente, o empieza ahora si no la hay. La vigencia de Google Play se mantiene independiente; no se apilan días manuales al vencimiento de una compra Play que este sistema no vincula a la cuenta Clerk. Android concede acceso cuando cualquiera de las fuentes verificadas está vigente. No sobrescribe compras Play ni convierte una venta en compra Google.

Una anulación retira únicamente el período de ese registro. Los períodos posteriores conservan sus fechas originales; puede quedar un intervalo sin acceso. No realiza devoluciones de dinero. La app actualiza al abrirse o pulsar actualizar; sin conexión conserva como máximo 24 horas desde la última verificación, sin exceder el vencimiento. Una revocación remota puede tardar ese plazo en reflejarse en un teléfono sin conexión.

## Despliegue y datos

Requiere `MARKET_ENABLED=true`. `BILLING_ENABLED=false` permite ventas manuales sin credenciales Google. La migración Flyway **V7** añade `market.staff`, `customers`, `sales` y `commerce_audit` al arrancar. Respaldar PostgreSQL antes del despliegue. Las tablas comerciales son independientes de las particiones/retención de ofertas: no se borran al limpiar estadísticas de viajes. Definir el plazo legal de conservación comercial antes de producción.

No se aplicaron migraciones a la base remota de Dokploy durante esta implementación. La validación de PostgreSQL usa exclusivamente una instancia temporal en localhost. El radar, parsers y captura de las plataformas no se modifican.

Las rutas estadísticas y su metodología continúan documentadas en [MERCADO.md](MERCADO.md) y [openapi-market.json](openapi-market.json). `/health` comprueba disponibilidad del proceso; las rutas de Google Play mantienen su contrato independiente.

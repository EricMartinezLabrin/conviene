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

**Tu equipo → Eliminar** retira al miembro del listado y revoca su acceso comercial tras una confirmación. Un líder solo puede eliminar vendedores de su propio equipo y país; el superadmin puede eliminar miembros de cualquier equipo. No se permite eliminar el acceso propio ni cuentas configuradas como administradores generales. Un líder con miembros a cargo no se puede eliminar hasta retirar a todos, incluidos los desactivados. Se conservan la cuenta de la app, perfiles, clientes, ventas, concesiones y auditoría.

La eliminación guarda una baja interna (`deleted_at`, `active=false`) para conservar la jerarquía histórica. No se puede reactivar con una solicitud antigua de guardar miembro. Para agregarlo nuevamente, usar **Invitar miembro → La persona ya tiene una cuenta en Conviene** con su correo verificado y la misma asignación original; no se permite cambiar rango, país o superior mediante eliminar/agregar. Las invitaciones pendientes no pueden otorgar permisos desde un remitente eliminado. La baja y las altas de equipo se serializan para evitar que se elimine un líder a la vez que se crea un vendedor a su cargo.

Para desplegar esta función, respaldar la base y desplegar primero el servidor, que aplicará `V12__removed_team_members.sql`, y después el admin. No requiere una actualización Android. No se han eliminado miembros ni aplicado migraciones en producción desde las pruebas locales. Si se revierte el admin, conservar el servidor nuevo: una versión anterior del servidor no interpreta las bajas y podría volver a mostrar esos miembros desactivados o permitir reactivarlos. No borrar la columna ni los registros de baja para revertir una interfaz.

Validación local: eliminación autorizada e idempotente, rechazo de vendedores y equipos ajenos, protección del acceso propio, líderes con miembros inactivos, concurrencia con altas, auditoría, preservación de datos y restauración sin cambiar jerarquía. Interfaz con datos simulados: confirmar/cancelar, eliminar activos y desactivados, conservar el diálogo ante errores y mantener desactivar/reactivar. Capturas: [escritorio](images/admin-team-removal-desktop.png) y [móvil](images/admin-team-removal-mobile.png). Estas comprobaciones no acreditan un despliegue ni eliminaciones reales.

La pertenencia comercial y las ventas se guardan al registrarlas. Los líderes pueden consultar clientes y su acceso manual en su país, además de su cartera histórica; esta consulta no permite registrar ventas para clientes de otro equipo ni consultar sus ventas históricas. La auditoría comercial completa es exclusiva del superadmin. Las cuentas `viewer` anteriores conservan solo sus permisos estadísticos, sin acceso a ventas.

## Registro automático de cuentas

Para dar de alta personas nuevas se utilizan **Invitar cliente** e **Invitar miembro**, mediante invitaciones oficiales de Clerk. No se solicita el User ID ni una contraseña. Las invitaciones pendientes se convierten en clientes o miembros al completar el registro con un correo verificado y conservan el alcance autorizado del remitente. En **Equipo → Invitar miembro**, marcar **La persona ya tiene una cuenta en Conviene** permite agregar una cuenta existente por su correo principal verificado, rango, país y superior. La asignación es inmediata: no envía otro correo de registro ni cambia su cartera. Se conservan las restricciones de jerarquía y las asignaciones existentes. Ver [REGISTRO_POR_INVITACION.md](REGISTRO_POR_INVITACION.md).

Una cuenta del equipo no implica que la persona sea conductora ni que haya utilizado Android. Los miembros sin perfil de app confirmado no aparecen en **Cuentas registradas sin asignar**. El panel indica **App: perfil confirmado** o **App: uso sin confirmar**. La confirmación se registra cuando Android envía su perfil a `/v1/account/profile`; no se infiere del correo, el rango o el país asignado por una invitación. Las cuentas históricas del equipo permanecen sin confirmación hasta su siguiente sincronización de perfil desde Android. No se borran clientes ni ventas históricos.

El servidor importa nombre y correo principal verificado de las cuentas de Clerk cada 60 segundos, incluyendo las anteriores al despliegue. Configurar `CLERK_SECRET_KEY` únicamente en el servidor, de la misma instancia Production que `CLERK_ISSUER`. Nunca ponerla en Vite, Astro ni Android. Sin esa clave el panel muestra una advertencia; la autenticación JWT y las ventas existentes siguen funcionando.

En **Clientes y cuentas → Cuentas registradas sin asignar**:

- Superadmin ve todas las cuentas pendientes, incluidas las que todavía no tienen país.
- Líderes y vendedores activos ven las pendientes del país que tienen asignado.
- Android solicita confirmar México o Chile. No se infiere el país del correo, GPS, IP ni metadatos editables de Clerk. El país queda pendiente hasta la confirmación; las instalaciones anteriores necesitan actualizarse para enviarla.
- Un vendedor pulsa **Asignar a cartera** y confirma su propia cartera. El líder puede elegir su cartera o un vendedor de su equipo del mismo país. El superadmin puede elegir su cartera o un miembro activo del país correspondiente.
- Las asignaciones se serializan por cuenta. El primer vendedor que confirma obtiene la cuenta; otro recibe `ACCOUNT_ALREADY_ASSIGNED`. Reintentar para el mismo responsable devuelve la misma ficha.
- Las cuentas asignadas desaparecen del listado de pendientes y se consultan en la cartera. Importar o asignar nunca activa Premium ni crea ventas. Los clientes ya creados manualmente conservan sus asignaciones y ventas; no se generan fichas adicionales para ellos.
- El listado tiene búsqueda y paginación de 100 en 100, y se actualiza cada minuto mientras está abierto. La búsqueda del formulario también se aplica a los registros pendientes. El correo importado se refresca sin cambiar ventas ni asignaciones.

Capturas del nuevo panel con cuentas sintéticas, sin datos de usuarios reales: [escritorio](images/admin-registered-accounts.png) y [móvil](images/admin-registered-accounts-mobile.png).

### Despliegue paso a paso

1. Publicar estos cambios del servidor y del admin. En Dokploy, en el servicio **server → Environment**, añadir `CLERK_SECRET_KEY` con la secret key de Production obtenida en **Clerk → API keys**. No compartirla en capturas ni en el chat. Conservar `MARKET_ENABLED=true` y la configuración JWT existente.
2. Hacer redeploy del server. La migración aditiva Flyway `V8__registered_accounts.sql` se ejecuta al iniciar: crea una tabla y su índice, sin borrar clientes ni ventas. Respaldar la base de datos con el procedimiento habitual antes del despliegue.
3. Hacer redeploy del admin y de la landing (el aviso de privacidad explica la sincronización comercial). Abrir **Clientes y cuentas** como superadmin y comprobar la hora de última sincronización. Si aparece error, comprobar que la clave sea de la instancia correcta y permita lectura de usuarios; no mostrar respuestas privadas de Clerk.
4. Preparar una nueva versión Android con código de versión superior al publicado y distribuirla por la pista de prueba. No se ha generado un AAB final como parte de este cambio.
5. Entrar con una cuenta existente y otra nueva, confirmar su país, y reabrir Premium o pulsar **Actualizar acceso de mi cuenta** si no había conexión. Comprobar su aparición en el admin, filtrado por país y asignación a cartera. Probar que un vendedor de otro país no las ve.

La importación de cuentas existentes puede completarse sin una nueva compilación; la confirmación de país desde Android requiere esta actualización. No hace falta configurar un webhook en Clerk: este flujo usa su API de lectura. El estado de sincronización se muestra únicamente al superadmin. No se eliminan cuentas del servidor automáticamente cuando desaparecen de Clerk; la eliminación integral de cuenta debe tratar también esta tabla y las obligaciones de conservación comercial.

## Operación desde el panel

1. Iniciar sesión con la cuenta superadmin ya autorizada.
2. En **Equipo → Invitar miembro**, invitar a una persona nueva por nombre y correo, o marcar que ya tiene cuenta para agregarla con su correo actual. Elegir rango, país y superior dentro del alcance permitido.
3. En **Clientes y cuentas**, invitar clientes nuevos o asignar cuentas registradas sin cartera. Las cuentas exclusivamente del equipo se mantienen separadas.
4. En **Ventas y regalos → Registrar venta**, buscar por correo completo (sin distinguir mayúsculas ni espacios al inicio/final). Se encuentra también un cliente de otra cartera; conserva su vendedor y la nueva venta pertenece al operador que la registra. La búsqueda no da acceso a las ventas anteriores de otro vendedor. Una cuenta registrada sin cartera se incorpora a la cartera del operador al resolverla para la venta; debe tener país confirmado. No se conceden días hasta confirmar el cobro. Si el correo no existe, completar nombre/país y enviar la invitación desde el formulario; después de su registro, volver a buscarlo y confirmar la venta. Nunca se guarda un cobro pendiente sobre una invitación.
5. Para regalar días, elegir **Días de regalo**: importe cero y **1–30 días por registro**, exigidos por servidor e interfaz. Las ventas pagadas admiten 1–3660 días e importe positivo. Monedas actuales: MXN y CLP; los totales se separan, sin conversión.
6. En Android, abrir **Premium → Actualizar acceso de mi cuenta**, o reabrir la app con conexión. No se necesita el interruptor debug para consumir estos días.

El panel registra cobros externos en efectivo, tarjeta, transferencia u otra plataforma. No procesa tarjetas, crea cargos, confirma depósitos automáticamente ni guarda datos de tarjeta. Los reportes comerciales no incorporan importes automáticos de Google Play: la integración actual de Play verifica acceso, no reportes financieros.

### Estadísticas de ventas

El apartado **Estadísticas de ventas** está disponible para superadmins y líderes. Muestra cobros por moneda, cantidad de ventas pagadas, regalos, días y gráfica diaria del periodo completo; no se limita a la página de 100 ventas del historial. Excluye anulaciones. Las fechas de selección usan la zona local del navegador y la serie diaria se agrupa en UTC.

- Superadmin: todas las ventas; puede combinar país de la venta y miembro que la registró, y marcar **Ignorar mis ventas** (solo excluye las del superadmin autenticado).
- Líder: ventas del país del cliente, de todos los equipos, excluyendo siempre ventas registradas por cualquier superadmin. El servidor fija el país; no depende de filtros del navegador. La propiedad histórica `seller=root` identifica las ventas del superadmin al momento de registrarlas.
- Los vendedores no tienen acceso a esta consulta. El historial de **Ventas y regalos** conserva sus permisos por vendedor/equipo, independientes de los totales agregados del país. Ningún filtro de estadísticas amplía los permisos para consultar o anular ventas.

## API comercial implementada

| Método | Ruta | Función |
| --- | --- | --- |
| GET | `/v1/admin/commerce/me` | Rango, país, superior y tipo de superior |
| GET / PUT | `/v1/admin/commerce/team` | Listar / crear o activar-desactivar miembros dentro del alcance |
| DELETE | `/v1/admin/commerce/team/{subject}` | Eliminar miembro del equipo autorizado; baja idempotente y auditada, sin borrar cuenta ni historial |
| POST | `/v1/admin/commerce/team/existing` | Agregar cuenta existente: `email`, `role`, `country`, `parent`; sin cambios de cartera |
| POST | `/v1/admin/commerce/sales/customer` | Resolver correo exacto para vender; devuelve ficha mínima sin teléfono, o `SALES_EMAIL_NOT_FOUND` |
| GET | `/v1/admin/commerce/sales/statistics?from=...&until=...&country=MX&seller=...&ignoreMine=true` | Totales y serie diaria; solo superadmin/líder, con alcance por país exigido en servidor |
| GET | `/v1/admin/commerce/customers?search=...` | Hasta 100 clientes visibles; nombre o email parcial sin distinguir mayúsculas, o User ID exacto. Se ignoran espacios al inicio/final. |
| GET | `/v1/admin/commerce/customers/{id}/access` | Consultar la vigencia manual de un cliente visible |
| POST | `/v1/admin/commerce/customers` | Registrar cliente; UUID estable para reintentos |
| GET | `/v1/admin/commerce/sales?from=...&until=...&country=MX&method=CASH&before=...` | Totales del rango completo y página de 100 registros visibles |
| POST | `/v1/admin/commerce/sales` | Registrar cobro/regalo y conceder días en una transacción |
| POST | `/v1/admin/commerce/sales/{id}/void` | Anular dentro del alcance; motivo obligatorio |
| GET | `/v1/admin/commerce/audit?before=...` | Auditoría superadmin; 50 registros por página |
| GET | `/v1/account/access` | Vigencia manual exclusivamente de la cuenta autenticada |
| PUT | `/v1/account/profile` | Confirmar país de la cuenta autenticada: `{"country":"MX"}`; no acepta subject, roles ni vendedor |
| GET | `/v1/admin/commerce/registrations?search=...&before=...` | Cuentas pendientes según país/rango; respuesta `items`, `nextBefore` |
| GET | `/v1/admin/commerce/registrations/sync` | Estado de importación; solo superadmin |
| POST | `/v1/admin/commerce/registrations/{subject}/assign` | Asignar cuenta: `{"seller":"user_..."}`; valida equipo/país y no duplica clientes |

Crear cliente:

```json
{"id":"12345678-1234-4234-8234-123456789001","subject":"user_IDDELCLIENTE","name":"Cliente","country":"MX","email":"","phone":""}
```

Registrar venta (no sustituir el ID al reintentar la misma operación):

```json
{"id":"12345678-1234-4234-8234-123456789002","customer":"12345678-1234-4234-8234-123456789001","amount":"150.00","currency":"MXN","method":"CASH","days":30,"note":"Cobro recibido presencialmente"}
```

Medios: `CASH`, `CARD`, `TRANSFER`, `PLATFORM`, `GIFT`. Días enteros: 1–3660 en ventas pagadas; 1–30 para `GIFT` (`GIFT_DAYS_LIMIT` si se excede). Importes decimales como string, máximo dos decimales. No se admiten negativos. Un reintento con el mismo UUID y datos diferentes devuelve `409`. Las extensiones concurrentes de una misma cuenta se serializan incluso si existen fichas del cliente en diferentes equipos.

Tiempos en milisegundos UTC. `from` incluido, `until` excluido; ventana máxima de cinco años por consulta. `before` es el cursor opaco `nextBefore` de la respuesta. Los totales no se limitan a la página mostrada. Las anulaciones se conservan en el listado y quedan fuera de los totales. Respuestas de error: `{"error":"CODIGO"}`; 400 entrada inválida, 401 sesión, 403 alcance, 404 recurso inaccesible, 409 conflicto, 429 límite.

## Vigencia, anulaciones y Google Play

Cada día equivale a 24 horas. Se suma a la vigencia manual existente, o empieza ahora si no la hay. La vigencia de Google Play se mantiene independiente; no se apilan días manuales al vencimiento de una compra Play que este sistema no vincula a la cuenta Clerk. Android concede acceso cuando cualquiera de las fuentes verificadas está vigente. No sobrescribe compras Play ni convierte una venta en compra Google.

Una anulación retira únicamente el período de ese registro. Los períodos posteriores conservan sus fechas originales; puede quedar un intervalo sin acceso. No realiza devoluciones de dinero. La app actualiza al abrirse o pulsar actualizar; sin conexión conserva como máximo 24 horas desde la última verificación, sin exceder el vencimiento. Una revocación remota puede tardar ese plazo en reflejarse en un teléfono sin conexión.

## Despliegue y datos

Requiere `MARKET_ENABLED=true`. `BILLING_ENABLED=false` permite ventas manuales sin credenciales Google. La migración Flyway **V7** añade `market.staff`, `customers`, `sales` y `commerce_audit` al arrancar. Respaldar PostgreSQL antes del despliegue. Las tablas comerciales son independientes de las particiones/retención de ofertas: no se borran al limpiar estadísticas de viajes. Definir el plazo legal de conservación comercial antes de producción.

No se aplicaron migraciones a la base remota de Dokploy durante esta implementación. La validación de PostgreSQL usa exclusivamente una instancia temporal en localhost. El radar, parsers y captura de las plataformas no se modifican.

Las rutas estadísticas y su metodología continúan documentadas en [MERCADO.md](MERCADO.md) y [openapi-market.json](openapi-market.json). `/health` comprueba disponibilidad del proceso; las rutas de Google Play mantienen su contrato independiente.

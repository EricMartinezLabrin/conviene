# Registro por invitación de Clerk

## Flujo de uso

1. En **Clientes y cuentas → Invitar cliente**, escribe únicamente nombre y correo como datos de registro. El superadmin elige país; líderes y vendedores utilizan su país asignado. No se pide teléfono, contraseña ni identificador de autenticación.
2. Pulsa **Enviar invitación**. El servidor crea una invitación oficial de Clerk y Clerk envía el correo. La persona abre el enlace y completa el registro en las páginas alojadas por Clerk, con los requisitos de autenticación de tu instancia. No debes crearle una contraseña ni copiar un ID.
3. En **Invitaciones de registro** se muestra **Pendiente de registro**. Cuando termine, el servidor importa la cuenta y la vincula a la cartera del remitente. Puede tardar hasta un minuto desde la siguiente sincronización correcta con Clerk. El estado cambia a **Registro completado**.
4. Ya puedes registrar una venta o regalo de días para ese cliente. La invitación por sí misma no concede días ni Premium. El conductor inicia sesión con esa misma cuenta en Android y actualiza su acceso.

En **Equipo → Invitar miembro** funciona igual. El superadmin invita líderes o vendedores y puede elegir el líder responsable de un vendedor. Un líder solo invita vendedores a su propio equipo y país. Un vendedor solo invita clientes. El rango se aplica al terminar el registro; nunca se toma de datos editables por el usuario.

Clerk crea el usuario definitivo al aceptar y completar el registro. Antes existe una invitación pendiente, no una cuenta con contraseña puesta por el administrador.

La interfaz del admin utiliza únicamente lenguaje de Conviene. No muestra nombres de proveedores o dependencias, variables de entorno ni instrucciones de configuración. Las referencias técnicas de esta guía son para quien mantiene el proyecto. País, rango y superior son opciones comerciales protegidas por permisos; no son datos de autenticación que deba proporcionar la persona invitada.

## Si todavía se pide User ID

Ese formulario pertenece a una versión anterior del panel. Reconstruye y despliega **server** y **admin**, en ese orden, siguiendo la configuración de producción de abajo. El contenedor del admin debe compilar `admin/src` con `admin/Dockerfile`, contexto raíz del repositorio; no debe publicar una copia antigua de `admin/dist`. Reiniciar un contenedor anterior no actualiza su código. Si el servicio de invitaciones responde 404, el servidor publicado todavía no dispone de ese flujo. Actualizar solo el navegador o solo el panel no añade la ruta al servidor.

## Configuración manual para producción

1. En Clerk Dashboard, abre la aplicación **Conviene**, instancia **Production**. En **API keys**, utiliza su clave secreta de backend (`sk_live_…`). Debe corresponder a la misma instancia que `CLERK_ISSUER` y las claves públicas de Android/admin.
2. En las variables de entorno del servicio **server** en Dokploy, configura `CLERK_SECRET_KEY` con esa clave y conserva `MARKET_ENABLED=true`, el issuer, los orígenes autorizados y los administradores existentes. Si ya se sincronizan las cuentas de Clerk, esta clave ya está configurada; no es necesario sustituirla. Nunca la pongas en variables `VITE_*`, `PUBLIC_*`, Android, Git o capturas.
3. En Clerk, comprueba que las **Account Portal / Clerk Hosted Pages** de esa instancia estén disponibles para el registro y que el correo de invitación esté habilitado. El servidor usa esas páginas oficiales, sin un enlace de registro propio ni un `redirect_url`. El enlace de invitación se procesa en Clerk. Conserva los métodos de registro que quieras exigir; los campos obligatorios se completan allí.
4. Despliega primero **server** y después **admin**. El arranque del servidor aplica la migración aditiva `V9__registration_invitations.sql` mediante Flyway. No borres tablas, volúmenes ni datos para actualizar. No necesitas una migración de Android para usar los nuevos formularios del panel.
5. Desde el admin desplegado, prueba con un correo nuevo bajo tu control: invítalo, comprueba el correo recibido, abre el enlace, termina el registro y actualiza el listado después de un minuto. Verifica que aparezca en la cartera o equipo correcto. Para un cliente, registra días de prueba y confirma el acceso en Android con esa cuenta.

No requiere Google Workspace. Clerk gestiona los correos según los límites y condiciones de tu plan; el envío está sujeto a sus cuotas. Una invitación vence a los 30 días.

## Errores y reintentos

- **Envío sin confirmar:** la solicitud queda guardada. Usa **Reintentar envío** desde la cuenta que la creó. Se reutiliza la misma referencia; si Clerk ya la creó, el servidor recupera esa invitación. No genera otra notificación por un simple reintento confirmado.
- **Correo ya registrado:** para un miembro, en **Equipo → Invitar miembro** marca **La persona ya tiene una cuenta en Conviene** y agrega su correo, rango, país y superior. Se incorpora inmediatamente sin otro correo de registro. Para un cliente, utiliza la búsqueda por correo de la venta o **Cuentas registradas sin asignar**. No se borra ni se modifica su contraseña.
- **Acaba de aceptar y no puede abrir el panel:** el acceso se asigna durante la siguiente sincronización. El mensaje indica **vuelve a intentarlo en 1 minuto**; pulsar **Reintentar conexión**. Si persiste, comprobar la cuenta usada y el estado de la invitación, sin asumir que es un error de conexión.
- **Invitación pendiente para el correo:** revisa el listado o consulta al superadmin. Un segundo vendedor no puede apropiarse de una invitación de otro equipo.
- **Invitación vencida:** crea una nueva invitación desde el formulario. No se reutiliza el enlace vencido.
- **Requiere revisión del superadmin:** la cuenta se registró, pero el remitente o su equipo se desactivaron, perdieron permisos o la cuenta ya estaba asignada. No se concede un rango ni se cambia la cartera automáticamente. El superadmin debe revisar la identidad y resolver la asignación mediante los flujos existentes; el historial no se reescribe.
- **Error de Clerk o límite de envíos:** el panel muestra el fallo sin afirmar que el correo fue enviado. Verifica la clave y el estado del proveedor; ante límite de cuota espera antes de reintentar.

Las invitaciones guardan su alcance comercial en PostgreSQL. En `public_metadata` de Clerk solo se incluye una referencia opaca a la invitación, necesaria para vincular el registro; no se guardan allí permisos, rangos, días ni credenciales. El servidor exige que la dirección invitada figure entre los correos verificados de la cuenta importada. Los enlaces y tickets de invitación no se devuelven al navegador del admin ni se escriben en logs.

La compilación y las pruebas locales no despliegan estos cambios ni comprueban la entrega real de correos de producción.

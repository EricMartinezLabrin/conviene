# Notificaciones desde el admin y prueba de siete días

## Comportamiento implementado

- Tocar el precio de un plan abre directamente la compra de Google Play. Se conservan los precios, renovación y condiciones en la tarjeta; la confirmación final pertenece a Google Play.
- Radar y Premium muestran «Pruébalo gratis por 7 días» únicamente si el servidor confirma que la cuenta no tiene historial Premium y Play devuelve una oferta gratuita de siete días para esa cuenta. Un error al consultar el historial no se interpreta como cuenta nueva. Un regalo o venta del admin ya iniciados también cuentan como historial. Una compra vencida no vuelve a convertir la cuenta en nueva. La variante manual no anuncia compras ni pruebas de Play.
- En el **admin web**, la pantalla **Notificaciones** permite escribir título y mensaje, elegir una cuenta por correo o todas las cuentas dentro del alcance del operador, revisar la cantidad de cuentas/dispositivos y confirmar. No requiere Premium activo en el destinatario.
- En Android, la **campana de la barra superior** abre la bandeja de notificaciones, con contador de mensajes sin leer. Conserva los últimos 100 mensajes recibidos en ese teléfono para la cuenta activa, permite marcarlos como leídos y mantiene el historial al reiniciar. Cambiar de cuenta no muestra los mensajes de otra. Tocar un aviso de Android abre esta bandeja. No requiere Premium. El historial comienza con esta actualización: no recupera envíos anteriores ni se sincroniza entre dispositivos; solo guarda mensajes que lleguen a la app.
- El alcance se obtiene de los permisos comerciales del servidor, igual que en Clientes y cuentas. Superadmin incluye cuentas sin cartera; líderes y vendedores quedan limitados a su alcance autorizado. Se vuelve a comprobar antes de cada entrega y se omiten dispositivos si cambió la cuenta, el token o la autorización del remitente.
- Los envíos quedan en PostgreSQL. Reenviar la misma solicitud no duplica la campaña. Se reintentan hasta tres veces las respuestas temporales de rechazo; una respuesta perdida o un reinicio durante un envío queda **sin confirmar**, sin repetirse automáticamente. Android también descarta IDs de mensaje repetidos recientes.
- **Aceptado** indica aceptación del proveedor, no entrega, visualización ni lectura. Android puede retrasar mensajes por ahorro de batería, falta de red o una app detenida forzosamente.

## 1. Preparar Firebase

1. Abre [Firebase Console](https://console.firebase.google.com/), selecciona el proyecto de Conviene o crea uno.
2. En **Configuración del proyecto → General → Tus apps**, registra una app Android con paquete **`com.fadetechs.conviene`**. El paquete debe coincidir exactamente, también para la distribución manual.
3. Descarga **`google-services.json`** y colócalo en **`app/google-services.json`**. Está excluido de Git. No lo confundas con una clave privada de cuenta de servicio.
4. En **Configuración del proyecto → Cloud Messaging**, comprueba que esté habilitada la **Firebase Cloud Messaging API (V1)**. Si aparece un enlace para administrarla, actívala en Google Cloud para ese mismo proyecto.
5. En Google Cloud, crea una cuenta de servicio exclusiva para notificaciones y asígnale en ese proyecto el rol **Firebase Cloud Messaging API Admin** (`roles/firebasecloudmessaging.admin`). Puede usarse una identidad de servicio equivalente con `cloudmessaging.messages.create` en lugar de una clave descargada.
6. Si el servidor no dispone de una identidad de servicio, crea una clave JSON de esa cuenta. Guárdala fuera del repositorio y móntala en el servidor en modo de solo lectura, por ejemplo **`/run/secrets/conviene-fcm.json`**. No la pegues en el admin, en Android, en logs ni en Git.

## 2. Preparar el servidor

1. Respalda la base de producción antes de desplegar. La migración nueva **`V13__push_notifications.sql`** crea instalaciones, campañas y entregas; no borra clientes, ventas, viajes ni accesos. La inicialización de compras añade `subscriptions.ever_active` y conserva el historial anterior reconocible. Estas escrituras solo ocurren al arrancar la versión desplegada; las pruebas usan una base local aislada.
2. Configura estas variables en el servicio del backend, junto con sus variables existentes:

   ```dotenv
   MARKET_ENABLED=true
   FCM_ENABLED=true
   FCM_PROJECT_ID=el-id-del-proyecto-firebase
   FCM_CREDENTIALS_FILE=/run/secrets/conviene-fcm.json
   ```

   `FCM_PROJECT_ID` es el ID de texto del proyecto, no su número. Si utilizas credenciales predeterminadas de Google mediante la identidad del servidor, omite `FCM_CREDENTIALS_FILE`.
3. Conserva `BILLING_ENABLED` y las credenciales de Google Play según la distribución existente. Las notificaciones no requieren habilitar compras; sí requieren el módulo comercial y una sesión autenticada.
4. Despliega primero el servidor y comprueba `/health`. El proceso existente del backend atiende la cola; no requiere un segundo servicio ni un cron externo. Si se ejecutan varias réplicas, los bloqueos de filas evitan que reclamen la misma entrega simultáneamente.
5. Despliega el admin. Entra con un operador autorizado y abre **Notificaciones**. El estado debe permitir revisar el envío. Si todavía no está disponible, revisa la configuración y los montajes en el servidor, sin introducir datos técnicos en la interfaz.

## 3. Publicar la app Android

1. Compila una actualización con `app/google-services.json`, el mismo paquete, la firma existente y un código de versión mayor que el instalado. Para Play utiliza el flujo de publicación existente; para una versión manual utiliza `direct` y entrega solo el APK firmado.
2. Sin ese archivo, el proyecto sigue compilando para desarrollo, pero esa compilación no registra dispositivos de notificaciones. No distribuyas una compilación sin él si necesitas esta función.
   Publica también la política actualizada de la app en la landing y revisa las declaraciones de datos de la tienda para incluir los identificadores de instalación y la mensajería.
3. El usuario inicia sesión y permite las notificaciones de Android. La app registra automáticamente su dispositivo al iniciar sesión, volver al primer plano, conceder el permiso o renovar el token. Los fallos de conexión se reintentan mediante WorkManager.
4. Si se desactiva el permiso, la app elimina el registro al volver al primer plano y descarta mensajes mientras el permiso esté denegado. Se filtran instalaciones sin renovación durante 60 días. Los tokens invalidados por el proveedor se eliminan.
5. Al cambiar o cerrar la cuenta se limpian los avisos visibles. Los mensajes usan datos, sin la carga de notificación que Android mostraría automáticamente: la app comprueba que la cuenta destinataria sea la cuenta actual antes de mostrar cualquier texto. Nunca concede Premium ni activa el radar al recibir un mensaje.

## 4. Configurar los siete días en Google Play

1. En Play Console, abre Conviene → **Monetizar con Play → Productos → Suscripciones** y selecciona **`conviene_premium`**.
2. En el plan base correspondiente (`monthly` o `annual`), crea o revisa una oferta con una fase de **prueba gratuita de siete días**, seguida del precio de renovación correcto. Activa los países y la oferta.
3. Configura la adquisición de clientes nuevos como criterio de elegibilidad, para quienes no hayan tenido una suscripción. No uses una oferta de elegibilidad decidida por el desarrollador para simular un trial general.
4. Guarda y activa la oferta. Comprueba con una cuenta de prueba elegible que Play devuelva `P7D` o `P1W`, importe cero y una sola fase/ciclo de prueba. La app no convierte pruebas de otras duraciones en siete días ni concede días desde el banner.
5. Los registros antiguos de compra sin cuenta vinculada no permiten reconstruir por correo el historial anterior. La restauración autenticada existente vincula las compras; la oferta de Play sigue siendo necesaria para mostrar el banner. No se asume elegibilidad solo porque no aparezca una compra vinculada.

## 5. Comprobación real después del despliegue

1. En un dispositivo de pruebas con la actualización, inicia sesión y permite avisos. Desde Notificaciones, selecciona el correo de esa cuenta. La revisión debe contar al menos un dispositivo.
2. Envía un mensaje corto de prueba desde el propio admin. Comprueba recepción con la app abierta y en segundo plano. Tocar el aviso debe abrir Conviene.
3. Repite con otra cuenta en el mismo dispositivo y confirma que no se muestre un mensaje dirigido a la anterior. Revoca el permiso y comprueba que no aparezcan nuevos avisos.
4. Con un vendedor, comprueba que una cuenta fuera de su alcance no genere destinatarios. Confirma por separado el envío global autorizado antes de usarlo con usuarios reales.
5. Comprueba el banner con una cuenta nueva elegible, otra con regalo/venta manual y otra con suscripción vencida. Verifica que tocar un precio abra Play directamente y que cancelar allí no conceda acceso.

Las pruebas locales utilizan mensajes, compras y dispositivos sintéticos, sin enviar notificaciones reales. No acreditan una publicación, una compra ni la entrega de Firebase en producción.

Validación local: pruebas JVM del servidor con PostgreSQL aislado, reglas de elegibilidad y recepción por cuenta en Android, compilación y lint. Se ejecutaron ocho pruebas de pantalla en el emulador del proyecto. El formulario del admin se comprobó en escritorio y móvil, incluyendo una respuesta perdida y un reintento con el mismo ID, sin duplicar la campaña simulada. Capturas sintéticas: [escritorio](images/admin-notifications-desktop.png), [móvil](images/admin-notifications-mobile.png) y [revisión del mensaje](images/admin-notifications-review.png).

Para revertir, desactiva `FCM_ENABLED` y conserva las tablas y `ever_active`; no borres el historial para volver a una versión anterior. Las entregas pendientes no se procesan mientras el envío esté deshabilitado.

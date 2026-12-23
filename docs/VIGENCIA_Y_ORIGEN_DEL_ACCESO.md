# Vigencia automática y origen del acceso

En **Clientes y cuentas**, el listado consulta la vigencia en lote al cargar o buscar. Mientras la sección está abierta, vuelve a consultar cada minuto y al recuperar el foco de la ventana. También se actualiza después de guardar o anular una venta o regalo. Ya no hace falta consultar cliente por cliente.

La tabla **Cuentas registradas sin asignar** también muestra **Vigencia y origen**, con las mismas fuentes, estados y fechas que la cartera. La API `/v1/admin/commerce/registrations?includeAccess=true` añade el acceso a cada página del listado autorizado, sin asignar cuentas ni alterar la paginación. No requiere una migración adicional ni un cambio Android para mostrar los datos ya vinculados. Las compras antiguas de Google que aún no tengan vínculo conservan el estado «vigencia sin confirmar».

Cada cliente muestra la vigencia global y sus fuentes por separado:

- **Venta · Admin** y **Regalo · Admin**: registros manuales no anulados. Los días futuros aparecen como programados con fecha de inicio. Una cadena continua puede extender la fecha global sin presentar como actual el origen del próximo periodo.
- **Venta · Google Play**: fase actual de precio base o introductorio confirmada por Google.
- **Prueba gratuita (trial) · Google Play**: fase actual `offerPhase.freeTrial` confirmada por Google.
- **Promoción al registrarse · Google Play**: se informó un código promocional en el alta. No significa que una renovación actual sea gratuita ni que exista un regalo; se muestra además de la fase actual.
- **Compra de prueba de Google Play**: compra de un entorno de pruebas reportada por Google. Es distinta de un trial comercial.
- **Tipo sin confirmar**: Google no proporcionó una fase reconocida. No se infiere venta, trial o regalo por el nombre del plan, el precio del catálogo ni la fecha.

El admin no tiene un tipo separado de trial: los días concedidos sin cobro se registran como regalo. Google Play no informa un campo general «regalo» en `SubscriptionPurchaseV2`; por eso se muestra la promoción confirmada sin inventar esa clasificación.

## Vinculación de compras y compatibilidad

Antes de este cambio, `subscriptions` guardaba hash del token y estado, sin cuenta asociada. No es posible relacionar esas filas con un cliente por correo o nombre.

La nueva app envía su sesión al verificar/restaurar las compras existentes. La primera restauración autenticada puede vincular un token antiguo todavía sin propietario. Una compra ya vinculada nunca se mueve a otra cuenta. Para compras nuevas, Android envía a Google el SHA-256 del identificador de la cuenta mediante `setObfuscatedAccountId`; el servidor contrasta ese valor con la sesión y también puede recibirlo en las notificaciones de Google. Los tokens de compra y las sesiones no se almacenan en SQL ni se incluyen en la respuesta del admin.

Las versiones anteriores siguen pudiendo verificar compras, pero si Google no informa la cuenta, esas verificaciones no crean una vinculación. La nueva app restaura automáticamente al consultar sus compras, sin un formulario adicional. Una compra antigua sin vínculo aparece como **Google Play: sin compra vinculada; vigencia sin confirmar**, nunca como evidencia de que el usuario no haya pagado.

La vigencia de Google es el último estado verificado almacenado, actualizado por la app o RTDN. Se muestra su fecha de verificación. Abrir el listado no hace una llamada a Google por cada cliente: los tokens originales no se conservan y el listado no puede reconsultarlos directamente. El acceso manual y el de Google permanecen independientes; anular un regalo no cancela una suscripción de Google.

## Pasos manuales para producción

Android vuelve a consultar `/v1/account/access` al pulsar Play si no tiene acceso vigente guardado. Los días del admin funcionan también en la versión de Google Play, aunque no haya una compra. Una consulta fallida muestra un error de verificación y permite reintentar; solo una respuesta confirmada sin acceso abre Premium. La sincronización del país no bloquea esta consulta. Se conserva el límite de verificación sin conexión de 24 horas y el vencimiento real del acceso.

El primer uso después del inicio de sesión solicita únicamente los mínimos del semáforo y revisa los permisos. La moneda se puede cambiar en el mismo semáforo. Vehículo, energía, mantenimiento, comisiones y meta quedan opcionales en Reglas; los importes opcionales pueden dejarse en blanco. El radar y la simulación funcionan sin esos datos. Cuando faltan rendimiento o precio de energía, los costos completos y la utilidad estimada quedan sin calcular; la caja real sigue usando ingresos y gastos confirmados. Los borradores antiguos se conservan y los pasos anteriores de vehículo, costos y meta continúan ahora en Semáforos. Guardar el semáforo y avanzar a Permisos es una sola escritura local.

1. Respaldar la base de producción y revisar el despliegue del servidor. Este cambio no ejecuta reparaciones remotas ni vuelve a crear usuarios.
2. Desplegar primero el servidor. Su inicialización de compras añade de forma idempotente las columnas `account_hash`, `access_kind`, `promotion`, `test_purchase` y el índice `subscriptions_account_hash`. No borra ni reclasifica las compras existentes; quedan sin cuenta y con tipo `UNKNOWN` hasta una nueva verificación. Esta inicialización solo se ejecuta cuando está habilitada la facturación. No activar facturación sin tener configurada la cuenta de servicio y RTDN según `PRODUCCION.md`.
3. Desplegar después el admin. Usa `GET /v1/admin/commerce/customers?includeAccess=true`; la consulta conserva el alcance por usuario, equipo y país. La ruta individual `/customers/{id}/access` conserva `active`, `expiresAt` y `verifiedAt`, y añade `sources` y `playStatus`.
4. Publicar una actualización Android con el cambio de `Subscriptions.kt`, conservando aplicación y firma. No requiere borrar datos ni reinstalar desde cero. Las compras antiguas se vincularán conforme la app actualizada restaure/verifique el token con la cuenta correcta. Un cambio solo del servidor/admin no puede identificar retrospectivamente todas las compras antiguas.
5. Comprobar con una cuenta autorizada una venta, un regalo, un trial de Google y una renovación. Confirmar en cada caso origen, fecha y última verificación. Una cuenta de prueba de Play debe identificarse como tal. Si Google no está habilitado, el panel muestra **consulta no disponible** y sigue mostrando las concesiones manuales.
6. Confirmar que una anulación elimine únicamente la concesión manual correspondiente y que la vigencia de Google se mantenga cuando corresponda.

Para revertir, se puede volver al código anterior sin eliminar columnas ni el índice añadido. Mantener el servidor nuevo mientras convivan apps nuevas y antiguas conserva la protección de vinculación de cuentas. No eliminar vínculos ni reasignarlos manualmente sin autorización y una investigación de propiedad.

Referencia del esquema consultado: [Android Publisher API v3, documento oficial de descubrimiento](https://androidpublisher.googleapis.com/$discovery/rest?version=v3), `SubscriptionPurchaseV2`, `SubscriptionPurchaseLineItem`, `OfferPhase` y `SignupPromotion`.

## Validación local

Se comprueban fases de Google sin inferencias, vinculación inmutable y concurrente, orden de notificaciones, permisos del listado en lote, regalos y extensiones programadas, anulación independiente de Google y restauración de cuentas. Las pruebas de PostgreSQL usan exclusivamente una base local aislada con nombre `conviene_test_*`.

El flujo de escritorio y móvil se verifica con API y sesión simuladas: carga automática en lote, recarga por tiempo y foco, actualización después de una venta y conservación del listado ante un error. Capturas con datos sintéticos: [escritorio](images/admin-access-origins-desktop.png) y [móvil](images/admin-access-origins-mobile.png).

La sección de cuentas sin asignar se comprueba con trial, venta y compra sin vínculo; cargar más conserva la vigencia de cada página y asignar una cuenta mantiene su acceso. Capturas sintéticas: [cuentas sin asignar en escritorio](images/admin-unassigned-access-desktop.png) y [móvil](images/admin-unassigned-access-mobile.png).

Estas comprobaciones no acreditan un despliegue ni compras o notificaciones reales de Google Play. La publicación Android y la comprobación de producción quedan como pasos manuales.

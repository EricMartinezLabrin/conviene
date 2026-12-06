# Publicar Conviene con suscripciones de Google Play

Estado local revisado el 6 de diciembre de 2026. Compilar no acredita una compra real, un despliegue ni aprobación de Google. Esta guía enumera los pasos pendientes y el funcionamiento del nuevo editor de precios.

## 1. Preparar Play Console

1. Completa la verificación del titular y crea/configura la app con paquete `com.fadetechs.conviene`.
2. Completa el perfil de pagos de Google, datos fiscales y cuenta bancaria para recibir los ingresos. Revisa los acuerdos y condiciones directamente en Console.
3. Configura Play App Signing. Conserva el keystore de subida y su contraseña en un respaldo privado. El AAB local existente no está firmado: no puede subirse así.
4. Registra el certificado **de firma de aplicaciones de Google Play**, además del certificado del APK directo, en las configuraciones correspondientes de Clerk y Google OAuth para Android. El cliente Web sigue siendo el de la conexión Google de Clerk. Resuelve y comprueba el ingreso real antes de enviar a revisión.
5. En la sección de monetización/suscripciones crea `conviene_premium`. Dentro, crea planes base de renovación automática `monthly` con periodo mensual y `annual` con periodo anual. Configura México (MXN) y Chile (CLP) y activa los planes. Los identificadores deben coincidir exactamente.
6. Si vas a ofrecer prueba gratuita, configura en Console la oferta de 7 días y su elegibilidad. La app muestra únicamente las ofertas que Google permite a cada cuenta. No se edita esa oferta desde el nuevo panel de precios.

No crees una compra de pago único para sustituir estos planes: la implementación actual concede acceso hasta la vigencia de una **suscripción**.

## 2. Autorizar al servidor en Google

1. Habilita Google Play Android Developer API en el proyecto de Google Cloud.
2. Crea/selecciona una cuenta de servicio y añádela a Play Console, limitada a esta app. Necesita consultar compras y suscripciones, reconocer compras y administrar el catálogo/precios de suscripciones. Tener acceso de consulta de compras por sí solo no permite editar precios. Consulta la [configuración oficial de acceso](https://developers.google.com/android-publisher/getting_started).
3. Monta sus credenciales JSON como archivo secreto de solo lectura en Dokploy, fuera del repositorio, imagen y APK. Usa identidad de carga de trabajo cuando esté disponible. La ruta de abajo es un ejemplo de montaje: el archivo debe existir dentro del contenedor.
4. Configura en el **entorno del servidor**:

```dotenv
BILLING_ENABLED=true
GOOGLE_APPLICATION_CREDENTIALS=/run/secrets/google-play.json
PUBSUB_AUDIENCE=https://conviene-server.fadetechs.com/v1/google/rtdn
PUBSUB_SERVICE_ACCOUNT=CUENTA_PUSH@TU_PROYECTO.iam.gserviceaccount.com
ADMIN_ORIGINS=https://conviene-admin.fadetechs.com,https://conviene.fadetechs.com
```

Conserva las variables PostgreSQL y Clerk que ya funcionan. `CLERK_ADMIN_SUBJECTS` identifica a los superadmins que podrán modificar precios; no se concede este permiso a vendedores, líderes ni lectores. La landing usa consultas anónimas y no necesita una clave privada ni añadirse a las partes autorizadas de Clerk.

5. Crea el tema Pub/Sub de RTDN, permite publicar a `google-play-developer-notifications@system.gserviceaccount.com` y configúralo en Play Console. Configura una suscripción push autenticada OIDC a la URL anterior, con audiencia y cuenta de servicio exactamente iguales al entorno. Ver detalles en [PRODUCCION.md](PRODUCCION.md).
6. Despliega el servidor y comprueba `/health`, `/v1/catalog/prices` y la notificación de prueba. Configura límites de solicitudes en el proxy, especialmente para compras y catálogo público. No registres tokens de compra, cabeceras de autorización ni cuerpos de Google.

Activar compras inicia el almacenamiento de suscripciones que ya contempla el servidor. Respalda PostgreSQL antes del despliegue autorizado. Este cambio de catálogo no introduce tablas ni ejecuta cambios en tu base de datos durante las pruebas.

## 3. Desplegar admin y landing

1. Despliega el admin con su API actual `https://conviene-server.fadetechs.com` y la clave pública de Clerk de producción.
2. Para la landing configura `PUBLIC_API_BASE_URL=https://conviene-server.fadetechs.com` en la compilación de Astro/Dokploy. El Dockerfile acepta ese argumento; también es el valor predeterminado. Mantén `PUBLIC_SITE_URL=https://conviene.fadetechs.com` y la ficha real en `PUBLIC_PLAY_STORE_URL` cuando esté disponible.
3. Entra como superadmin a **Precios y suscripciones**. Actualiza el catálogo, selecciona un plan/país, edita el precio y revisa el diálogo antes de **Guardar en Google Play**. MXN admite dos decimales; CLP admite enteros. No hay precios inventados si Google no está configurado.
4. El backend lee de Google, modifica exclusivamente el importe elegido y conserva el resto del documento de planes base. Usa `monetization.subscriptions.patch`, valida la revisión y descubre la versión regional mediante la API de conversión; los precios de conversión no se aplican. Google registra la actualización del catálogo; el servidor registra actor, plan, país e importe aceptado en su log operativo.
5. La landing consulta el precio base por país al abrirse, al volver a la pestaña y cada minuto con la pestaña visible. El servidor comparte una caché de hasta un minuto y la invalida al guardar un precio. Si falla o caduca la consulta, muestra que se consulte Google Play en lugar de conservar un importe antiguo. La referencia web no incluye descuentos/pruebas personalizados.
6. La app ya consulta `ProductDetails` de Google Play al iniciar/volver a primer plano o al pulsar **Restaurar / verificar compras**. No utiliza un importe editable local para efectuar el cobro. El diálogo de Google confirma el precio, moneda y oferta aplicables a esa cuenta.

La propagación de Play puede tardar: no es una actualización instantánea entre todos los dispositivos. Los precios editados aplican a nuevas contrataciones. **No se migran los suscriptores existentes a un precio nuevo**; ese proceso separado puede requerir avisos y aceptación y se administra deliberadamente desde Play Console. Los precios de ventas manuales del CRM y los accesos ya otorgados no cambian.

El editor detecta una revisión desactualizada antes de escribir y serializa ediciones en un proceso servidor. Mantén una sola instancia escritora del catálogo y evita editar simultáneamente en Play Console: Google no ofrece aquí una operación condicional sobre una revisión de nuestro panel. Tras un timeout o error de guardado, actualiza el catálogo antes de repetir: Google pudo haber aplicado la petición aunque no llegara su respuesta.

## 4. Completar privacidad y contenido de la app

1. Completa `landing/src/legal-policy.mjs` y los datos públicos del responsable, país y correo de privacidad. Hoy hay campos vacíos: las páginas siguen en preparación. Define plazos de conservación, respaldos, proveedores y procedimiento real para atender solicitudes. Ejecuta `npm run check:launch` en `landing/` hasta que no reporte faltantes.
2. Completa una ruta accesible **dentro de la app** para solicitar eliminar cuenta y datos, además de la página `/eliminar-cuenta/`. Implementa y valida el procedimiento que borra/desvincula la identidad Clerk y los datos asociados, con las excepciones de conservación declaradas. Eliminar aportes estadísticos o cerrar sesión no elimina la cuenta.
3. En Console declara correctamente Seguridad de los datos, acceso a la app para revisión, público objetivo, clasificación y anuncios. Si no hay anuncios, el Pixel de la landing no es por sí mismo un SDK de anuncios dentro del APK. Revisa lo que realmente contienen el APK y sus SDK.
4. Completa las declaraciones de accesibilidad y servicios en primer plano (`specialUse` y `mediaProjection`) con vídeos que muestren divulgación, consentimiento, uso y detención. Explica que Conviene no acepta viajes automáticamente y que no es una herramienta destinada principalmente a personas con discapacidad. Usa [JUSTIFICACION_FGS.md](JUSTIFICACION_FGS.md) y la política oficial como guía.
5. Prepara icono de 512 × 512, gráfico de 1024 × 500, capturas sin datos privados y descripciones fieles. Proporciona instrucciones/cuenta de revisión que permitan comprobar las funciones Premium.

## 5. Validar por pruebas internas antes de producción

1. Firma el AAB de la variante `release` con la clave de subida; no subas `direct`. La variante directa no tiene Google Play Billing. Incrementa `versionCode` si ese código ya se usó en Console. SDK objetivo local: 36; Billing local: 8.0.0. Revisa los requisitos de Console el día del envío.
2. Sube el AAB firmado a pruebas internas e instala **desde Google Play**, con testers de licencia configurados. Un APK instalado por USB no demuestra que la compra publicada funcione.
3. Prueba ingreso Google/email, compra mensual y anual, cuenta elegible/no elegible para prueba, compra pendiente, restauración, renovación, cancelación, vencimiento, gracia/retención y reembolso/revocación. Comprueba que solo una compra pagada/verificada concede acceso y que RTDN provoca la reconsulta a Google. Una notificación de prueba 204 no demuestra el ciclo completo.
4. Cambia un precio de prueba desde el admin y comprueba el catálogo, landing MX/CL y `ProductDetails` una vez propagado. Comprueba que una cuenta sin permiso no pueda escribir y que una oferta personalizada no se anuncie en la landing como precio universal.
5. Comprueba acceso manual del admin y su vencimiento junto con compras de Play; cerrar/cambiar de cuenta no debe mezclar datos ni acceso local. Comprueba eliminación de cuenta y cancelación por separado: borrar la cuenta no cancela automáticamente la suscripción en Google.
6. Revisa el informe previo al lanzamiento, funcionamiento con páginas de memoria de 16 KB, permisos y flujos de consentimiento en dispositivos de prueba.
7. Si tu cuenta personal fue creada después del 13 de noviembre de 2023, Google exige prueba cerrada con al menos 12 testers inscritos continuamente durante 14 días antes de solicitar acceso a producción. Confirma el requisito que muestre tu Console.

## Fuentes oficiales

- [Catálogo y propagación](https://developer.android.com/google/play/billing/manage-catalog)
- [API para actualizar suscripciones](https://developers.google.com/android-publisher/api-ref/rest/v3/monetization.subscriptions/patch)
- [Migrar precios de suscriptores existentes](https://developers.google.com/android-publisher/api-ref/rest/v3/monetization.subscriptions.basePlans/migratePrices)
- [Efectos de cambiar precios y cohortes anteriores](https://developer.android.com/google/play/billing/price-changes)
- [Eliminación de cuenta](https://support.google.com/googleplay/android-developer/answer/13327111)
- [Accesibilidad](https://support.google.com/googleplay/android-developer/answer/10964491)
- [API objetivo](https://support.google.com/googleplay/android-developer/answer/11926878)
- [Pruebas de cuentas personales](https://support.google.com/googleplay/android-developer/answer/14151465)

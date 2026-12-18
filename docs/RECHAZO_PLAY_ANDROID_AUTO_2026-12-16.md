# Rechazo de Android Auto: diagnóstico y solución propuesta

Revisión: 16 de diciembre de 2026. Las secciones de diagnóstico describen el código anterior a la retirada. Después del diagnóstico, el titular autorizó retirarla y conservar las instrucciones de recuperación. La implementación local está terminada; no se ha enviado una versión a Google.

## Resultado de la retirada autorizada

Versión preparada: **1.0.6, código 7**. Se retiraron la declaración y el descriptor Android Auto, la dependencia de automóvil y las notificaciones con formato de conversación y respuesta por voz. Los avisos normales del teléfono conservan métricas, el canal silencioso y la selección de cada cuenta. El control se llama ahora «Avisos de ofertas». Las tarjetas flotantes y los sonidos se conservan.

Pasaron 80 pruebas core y 37 pruebas unitarias Android, compilación debug/release, instrumentación compilada y Lint (0 errores, 45 advertencias). Dos regresiones de notificaciones pasaron en el emulador aislado `emulator-5560`, servidor ADB 5038. Se verificó el AAB con bundletool: código 7, versión 1.0.6 y sin declaraciones de Android Auto ni AD_ID. Es un AAB **sin firma**; requiere firma local con la clave existente antes de subirlo. No se probó el teléfono del conductor ni se publicaron cambios.

La recuperación está documentada en [RESTABLECER_ANDROID_AUTO.md](RESTABLECER_ANDROID_AUTO.md), con un parche reversible y los documentos originales archivados. La firma local se realiza con `scripts/firmar-aab.ps1`; solicita la contraseña en la consola y compara el certificado con el AAB de publicación anterior.

## Evidencia

Las capturas proporcionadas por el titular identifican el código 5, versión 1.0.4, en Prueba interna y Producción. Google señala dos problemas independientes: falta de dos credenciales distintas y `Message functionality`. El titular ya agregó dos registros de acceso; sus permisos y las dos sesiones no se comprobaron en esta revisión.

En el código local:

- `app/src/main/AndroidManifest.xml` declara `com.google.android.gms.car.application`.
- `app/src/main/res/xml/automotive_app_desc.xml` declara `<uses name="notification" />`.
- `OfferNotifications.kt` presenta evaluaciones de viajes con `MessagingStyle`, categoría de mensaje, un remitente ficticio llamado «Asistente Conviene» y acciones de responder/marcar como leído.
- En release, responder «leído», «leido» u «ok» cierra el aviso. Las demás respuestas no envían mensajes a otra persona. La aceptación experimental de DiDi está limitada a debug y tampoco es mensajería entre personas.
- La UI de Radar anuncia «Avisos Android Auto» y solicita habilitar avisos de mensajes del automóvil.

Esto explica el conflicto con las reglas de mensajería. No se inspeccionó el AAB remoto: el diagnóstico del código local coincide con el motivo de rechazo, pero no demuestra el detalle de cada prueba ejecutada por Google sobre el código 5.

## Requisitos oficiales consultados

https://developer.android.com/docs/quality-guidelines/car-app-quality?hl=en

- **MF-1:** la app debe recibir mensajes entrantes.
- **MF-3:** el usuario debe poder responder a un mensaje.
- **MF-5:** «The app must implement a peer-to-peer messaging service and not notification services, such as those for weather, stocks, and sport scores.»
- **PC-1:** las funciones deben pertenecer a los tipos de aplicaciones admitidos para automóviles.
- **NF-1:** una aplicación de navegación debe proporcionar indicaciones giro a giro.

https://developer.android.com/training/cars/messaging?hl=en

El formato de notificación, la respuesta y marcar como leído extienden una conversación real a Android Auto. Implementar esos botones no sustituye el servicio de mensajería.

https://developer.android.com/training/cars?hl=en

La categoría Navegación incluye proveedores de servicios para conductores y entregas que ofrecen navegación giro a giro. Conviene actualmente evalúa ofertas: no basta con cambiar la categoría o añadir un enlace a otra aplicación de mapas. Una experiencia de navegación real sería otro proyecto, con diseño, implementación y validación propios; su aprobación no se puede prometer.

## Solución recomendada para el alcance actual

La propuesta original fue retirar la integración de mensajería de Android Auto del artefacto de Google Play. Esta es también la alternativa indicada expresamente por Google en el aviso recibido. El titular autorizó la pérdida de las tarjetas de ofertas proyectadas en Android Auto y solicitó conservar la recuperación del prototipo.

Alcance técnico acordado (ya implementado; firma y publicación pendientes):

1. Retirar los metadatos y el descriptor que anuncian notificaciones de Android Auto del artefacto de Play.
2. Convertir los avisos de ofertas en notificaciones normales del teléfono, sin `MessagingStyle`, remitente ficticio, categoría de mensaje ni respuesta de mensajería. Mantener su carácter optativo y el canal silencioso del teléfono. La acción ordinaria para descartar un aviso no debe presentarse como conversación.
3. Ajustar el interruptor y su explicación en Radar para describir las notificaciones reales del teléfono; dejar de prometer alertas en Android Auto. Conservar los ajustes existentes de las cuentas sin borrar datos.
4. Revisar el uso de la biblioteca de automóvil y retirar dependencias que queden sin uso. Revisar las pruebas y la documentación de la experiencia final.
5. Conservar los cálculos, las tarjetas flotantes del teléfono y los sonidos del semáforo. El audio usa la salida multimedia seleccionada por Android: no garantiza escucharse por Bluetooth ni por el automóvil; requiere prueba física. No usar la categoría multimedia ni el canal de navegación para simular compatibilidad con Android Auto.
6. Ejecutar pruebas pertinentes de notificaciones, compilación y lint; inspeccionar el manifiesto del nuevo AAB firmado y comprobar que no anuncia Android Auto. Usar el certificado existente y un código de versión superior al máximo ya usado en Play, comprobándolo en la consola.

No basta con ocultar el interruptor, añadir una respuesta automática, cambiar etiquetas o desactivar la opción por defecto: el problema es la función declarada y su propósito.

## Pasos manuales en Play Console después de preparar y validar el AAB

1. Confirmar que los dos accesos guardados corresponden a cuentas distintas, que ambas funcionan y tienen acceso vigente, sin códigos que el revisor no pueda obtener.
2. En Prueba interna, preparar una nueva versión con el AAB corregido y verificar que el código 5 no quede incluido.
3. En Producción, preparar la versión corregida y verificar igualmente que el código 5 no quede incluido. Si el mismo artefacto ya está cargado, seleccionarlo desde la biblioteca según lo permita la consola.
4. Revisar cualquier otro canal que conserve un paquete con la misma declaración y aplicar las instrucciones del aviso a todos los canales afectados. No borrar historiales ni datos de usuarios.
5. Corregir cualquier texto de la ficha que anuncie una compatibilidad con Android Auto que se haya retirado.
6. Revisar los cambios en Resumen de publicación y enviarlos a revisión. La revisión de Google determina la aceptación; la validación local no equivale a aprobación ni descarta otros problemas de políticas.

No se han publicado cambios, creado cuentas, modificado bases de datos ni cambiado canales de Play durante este diagnóstico.

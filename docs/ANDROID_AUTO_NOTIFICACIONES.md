# Avisos experimentales de ofertas para Android Auto

## Dependencias y alcance

El proyecto ya resolvía `androidx.core:core:1.16.0` transitivamente. Se declara `androidx.core:core-ktx:1.16.0` directamente porque ahora la integración depende explícitamente de sus APIs. No se añade Car App Library, `CarAppService`, launcher ni otra aplicación.

Los avisos están disponibles en **debug y release**, desactivados por defecto y guardados por cuenta. La aceptación experimental de DiDi sigue siendo exclusiva de debug. Emite notificaciones `NotificationCompat.MessagingStyle` del bot identificado como **Asistente Conviene**, con veredicto, plataforma, pago ofrecido, km totales, pago/km y, cuando existe, duración total y pago/hora. No incluye datos de pasajeros. Las imágenes y nodos de accesibilidad siguen procesándose localmente.

La integración declara soporte de notificaciones para que Android Auto pueda consumir el formato de mensajería. **No garantiza que el host acepte estos avisos ni constituye una integración aprobada para producción.** Android Auto decide la tarjeta, su ubicación, qué texto muestra y las acciones. En release solo se ofrecen lectura y cierre. Solo en debug existe el botón directo en el teléfono y la solicitud por voz «aceptar viaje». Las respuestas «leído», «leido» u «ok» solo cierran el aviso. Abrir o marcar como leído nunca acepta un viaje.

## Archivos y Manifest

- `service/OfferNotifications.kt`: canal nuevo de importancia alta, notificaciones por oferta, acciones y `OfferActionReceiver`. No cambia el canal bajo del servicio de radar. El canal no añade otro sonido: se conservan los tres tonos del semáforo.
- `service/OfferActionTicket.kt`: token aleatorio en memoria, cuenta, oferta exacta, vencimiento y consumo único. El proceso no conserva acciones tras reiniciarse.
- `RadarService`: observa las evaluaciones existentes y retira los avisos al desaparecer las ofertas, desactivar la opción, cambiar de cuenta o detenerse.
- `OfferAccessibilityService`: recibe únicamente solicitudes explícitas mediante el helper compartido y verifica nuevamente la pantalla antes de `ACTION_CLICK`.

En `app/src/main/AndroidManifest.xml`, dentro de `<application>`:

```xml
<receiver android:name=".service.OfferActionReceiver" android:exported="false" />
```

`POST_NOTIFICATIONS` ya existía y se solicita en ejecución desde **Radar → Permisos → Permitir notificaciones**, para Android 13 o superior. No se añade otro permiso. El servicio de accesibilidad ya tiene `BIND_ACCESSIBILITY_SERVICE` y puede recuperar nodos; `ACTION_CLICK` no requiere habilitar `canPerformGestures`.

En `app/src/main/AndroidManifest.xml` se declara para todas las compilaciones:

```xml
<meta-data android:name="com.google.android.gms.car.application"
    android:resource="@xml/automotive_app_desc" />
```

`app/src/main/res/xml/automotive_app_desc.xml` declara `<automotiveApp><uses name="notification" /></automotiveApp>`. Estos metadatos se incluyen también en release para permitir que Android Auto descubra los avisos. La descripción debug del servicio y el aviso de accesibilidad explican el toque solicitado por el usuario.

## Aceptación de DiDi (solo debug)

El `PendingIntent` de aceptación es explícito e inmutable. Solo el de respuesta por voz es mutable, para recibir `RemoteInput`; sigue dirigido al receptor no exportado. Cada oferta tiene su propio token. No se usa la acción de marcar como leído para aceptar ni se ejecutan acciones por recibir o leer el aviso.

El intento requiere: opción activa, sesión y consentimiento vigentes, radar activo, acceso válido, token de la misma cuenta/oferta sin consumir y menor de 60 segundos, teléfono encendido y desbloqueado, DiDi visible, misma firma de oferta leída otra vez y un único botón Aceptar accesible dentro de su tarjeta. Ofertas simuladas, otras plataformas, firmas duplicadas o datos insuficientes no permiten aceptar.

Si no hay nodos suficientes y solo se puede leer por OCR, se informa del fallo. No se pulsan coordenadas aproximadas, contraofertas, botones de otra tarjeta ni una aplicación traída al frente automáticamente. El resultado **«Toque enviado» no significa «Viaje aceptado»**: DiDi todavía puede rechazar o retirar la oferta. La comprobación y el clic no son una operación atómica de DiDi; esta integración es un intento condicionado por la pantalla disponible.

## Validación desde Google Play

1. Publicar e instalar la actualización que contiene esta corrección. La versión 1.0.2 anterior no publica estos avisos en release.
2. En Conviene → Radar, activar **Avisos Android Auto**. La opción permanece apagada hasta que el usuario la activa.
3. En Radar → Permisos, permitir notificaciones. En Ajustes de Android → Apps → Conviene → Notificaciones, habilitar **Ofertas de viaje · Android Auto**.
4. En los ajustes de Android Auto, permitir notificaciones de mensajes y comprobar su acceso a las notificaciones del teléfono.
5. Con el auto estacionado, conectar el teléfono, iniciar el radar y usar **Simular oferta**. Verificar primero el aviso del Asistente Conviene en el teléfono y después en el auto.
6. En release solo se ofrecen lectura y cierre; no hay botón ni respuesta por voz para aceptar viajes. Una respuesta «aceptar viaje» no ejecuta toques.

La compilación local y la declaración de metadatos no demuestran que Android Auto acepte la presentación de estas notificaciones ni sustituyen la revisión de Google Play. Falta validar en el host del vehículo.

## Prueba manual de desarrollo

### Preparar Android Auto para una APK instalada por fuera de Google Play

Además de los permisos de Conviene, Android Auto exige una fuente de instalación confiable o habilitar su opción de desarrollo **Fuentes desconocidas / Unknown sources** para probar notificaciones de mensajería. Este ajuste pertenece a Android Auto y es distinto del modo desarrollador del teléfono.

1. En el teléfono, abrir Ajustes y buscar **Android Auto**.
2. Al final de sus ajustes, abrir **Versión** y tocar **Información de versión y permisos** diez veces. Aceptar la activación del modo desarrollador.
3. Abrir el menú **⋮ → Ajustes de desarrollador** y habilitar **Fuentes desconocidas / Unknown sources**.
4. En los ajustes normales de Android Auto, revisar que las notificaciones de mensajes estén habilitadas. Activar la vista previa si se desea ver el texto.
5. Verificar en Conviene **Radar → Avisos Android Auto · pruebas** y el permiso de notificaciones. La tarjeta flotante no demuestra que se haya publicado el aviso: comprobar también la barra de notificaciones del teléfono, donde debe aparecer el aviso del **Asistente Conviene**, además del estado del detector.
6. Desconectar y reconectar el cable USB. Ya conectado, generar una oferta simulada nueva; un aviso anterior puede haber vencido o no reenviarse.

Si el aviso aparece en la barra del teléfono pero no en el auto, revisar Android Auto (incluido su acceso a notificaciones), versión, ajustes y fuente de instalación. Si solo aparece el overlay, revisar la opción experimental y el permiso/canal de notificaciones de Conviene antes de atribuirlo al host. Estos pasos son requisitos de preparación, no prueba de compatibilidad real de este prototipo.

Fuente oficial: https://developer.android.com/training/cars/testing#allow-unknown-sources

### Recorrido de validación

1. Instalar el APK debug actualizado en un dispositivo de pruebas y conceder notificaciones y accesibilidad.
2. En **Radar**, activar **Avisos Android Auto · pruebas**, y conectar el teléfono por USB al auto estacionado. Revisar también los ajustes de notificaciones de mensajes en Android Auto.
3. Usar **Simular oferta** para comprobar el aviso sin poder aceptar viajes. Comparar veredicto y métricas con la tarjeta del teléfono.
4. Si Android Auto no presenta el aviso, registrar versiones de Android/Android Auto, instalación del APK, ajustes y captura del host; no asumir que el aviso del teléfono prueba compatibilidad del auto.
5. En un entorno de prueba de DiDi, comprobar aceptación explícita, lectura sin aceptación, dos ofertas distintas, cambio de precio, vencimiento, doble pulsación, desconexión de accesibilidad, permisos revocados y cambio de cuenta. No ejecutar pruebas automáticas contra el teléfono del conductor.

Las pruebas JVM cubren formato, tokens y comandos. Compilar o ejecutar lint no demuestra recepción en Android Auto ni aceptación de un viaje real. La elegibilidad de esta experiencia para Google Play queda sin validar.

Referencia: https://developer.android.com/training/cars/communication/notification-messaging

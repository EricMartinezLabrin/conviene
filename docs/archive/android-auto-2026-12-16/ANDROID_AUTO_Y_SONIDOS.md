# Android Auto y sonidos del semáforo

> Archivo histórico anterior a la retirada del 16 de diciembre de 2026. No describe la versión actual ni acredita cumplimiento de Google Play. Ver ../../RESTABLECER_ANDROID_AUTO.md.

## Implementado en Android

El servicio del radar usa sus evaluaciones existentes para reproducir tres avisos locales: verde, dos notas ascendentes; rojo, dos notas descendentes; amarillo, una nota neutra. Los datos desconocidos no generan una señal que pueda confundirse con una recomendación.

Los avisos están activos por defecto y se pueden desactivar en **Radar → Sonidos del semáforo**. La preferencia se guarda por cuenta. La simulación existente permite probar la señal correspondiente al resultado calculado. Las actualizaciones repetidas de una misma oferta y color no vuelven a sonar; los cambios de color sí. Si aparecen varias ofertas nuevas, sus señales se reproducen en secuencia. Una actualización nueva sustituye una secuencia pendiente; no se acumulan sonidos de ofertas antiguas.

El audio usa la salida multimedia elegida por Android, pide foco transitorio y lo libera al terminar o detener el radar. Respeta silencio, vibración, volumen multimedia cero y No molestar. No fuerza altavoz, Bluetooth ni una salida de vehículo. Un error de audio no detiene el radar ni cambia cálculos, parsers o tarjetas.

## Avisos del vehículo

Android Auto conectado al teléfono y un estéreo que ejecuta APK Android son plataformas distintas. La tarjeta `TYPE_APPLICATION_OVERLAY` del teléfono no se proyecta automáticamente en Android Auto. Las notificaciones Android normales tampoco garantizan aparecer allí.

Los avisos optativos `MessagingStyle` del **Asistente Conviene** están disponibles en debug y release, sin launcher ni pantalla para el auto. Car App Library permite detectar la proyección y conservar importancia alta en el auto mientras el teléfono usa un canal bajo sin ventana emergente. Solo la aceptación experimental de DiDi sigue limitada a debug. El host de Android Auto controla la visibilidad, la tipografía y las acciones; no se ha verificado aún en un vehículo ni implica elegibilidad para publicar en Google Play. Ver [configuración, acciones y validación](ANDROID_AUTO_NOTIFICACIONES.md).

Referencias oficiales consultadas:

- https://developer.android.com/training/cars
- https://developer.android.com/training/cars/apps/library/set-up-project
- https://developer.android.com/training/cars/communication/notification-messaging

## Validación manual pendiente

En un dispositivo de pruebas, con el vehículo estacionado, comprobar los tres resultados, varias ofertas, silencio, No molestar, volumen cero, interrupción por llamadas y cambios de salida entre teléfono, Bluetooth y Android Auto. Confirmar que desactivar el interruptor o detener el radar interrumpe la señal y que habilitarlo de nuevo no reproduce ofertas ya anunciadas. La compilación y las pruebas JVM no verifican el enrutamiento real de un estéreo.

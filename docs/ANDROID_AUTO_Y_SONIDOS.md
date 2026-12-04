# Android Auto y sonidos del semáforo

## Implementado en Android

El servicio del radar usa sus evaluaciones existentes para reproducir tres avisos locales: verde, dos notas ascendentes; rojo, dos notas descendentes; amarillo, una nota neutra. Los datos desconocidos no generan una señal que pueda confundirse con una recomendación.

Los avisos están activos por defecto y se pueden desactivar en **Radar → Sonidos del semáforo**. La preferencia se guarda por cuenta. La simulación existente permite probar la señal correspondiente al resultado calculado. Las actualizaciones repetidas de una misma oferta y color no vuelven a sonar; los cambios de color sí. Si aparecen varias ofertas nuevas, sus señales se reproducen en secuencia. Una actualización nueva sustituye una secuencia pendiente; no se acumulan sonidos de ofertas antiguas.

El audio usa la salida multimedia elegida por Android, pide foco transitorio y lo libera al terminar o detener el radar. Respeta silencio, vibración, volumen multimedia cero y No molestar. No fuerza altavoz, Bluetooth ni una salida de vehículo. Un error de audio no detiene el radar ni cambia cálculos, parsers o tarjetas.

## Pantalla del vehículo: pendiente

Android Auto conectado al teléfono y un estéreo que ejecuta APK Android son plataformas distintas. La tarjeta `TYPE_APPLICATION_OVERLAY` del teléfono no se proyecta automáticamente en Android Auto. Las notificaciones Android normales tampoco garantizan aparecer allí.

Android Auto exige una categoría admitida y una interfaz específica. Conviene actualmente analiza ofertas; no proporciona navegación paso a paso, mensajería ni reproducción multimedia. No se declara una categoría falsa para conseguir acceso al auto. Esta implementación **no añade una aplicación visual de Android Auto**. La presentación en la pantalla del vehículo queda pendiente de confirmar el tipo de equipo y una vía compatible con su plataforma.

Referencias oficiales consultadas:

- https://developer.android.com/training/cars
- https://developer.android.com/training/cars/apps/library/set-up-project
- https://developer.android.com/training/cars/communication/notification-messaging

## Validación manual pendiente

En un dispositivo de pruebas, con el vehículo estacionado, comprobar los tres resultados, varias ofertas, silencio, No molestar, volumen cero, interrupción por llamadas y cambios de salida entre teléfono, Bluetooth y Android Auto. Confirmar que desactivar el interruptor o detener el radar interrumpe la señal y que habilitarlo de nuevo no reproduce ofertas ya anunciadas. La compilación y las pruebas JVM no verifican el enrutamiento real de un estéreo.

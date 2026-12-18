# Avisos de ofertas del teléfono

Desde 1.0.6 (código 7), Conviene ya no declara integración de notificaciones de Android Auto. Las ofertas son evaluaciones locales, no conversaciones entre personas. Google exige mensajería entre personas para esa categoría (MF-5).

## Uso actual

1. En Radar, activar **Avisos de ofertas**.
2. Permitir las notificaciones de Conviene en Android.
3. Consultar los avisos en la barra de notificaciones del teléfono. La simulación permite probarlos sin una plataforma real.

Cada aviso conserva pago ofrecido, importe por kilómetro, importe por hora, distancia y tiempo total. Usa el canal existente `offer_phone_quiet_v2`, importancia baja, sin sonido ni ventana emergente. **Descartar** cierra el aviso; una actualización idéntica no lo vuelve a mostrar. También se retira cuando la oferta desaparece, vence o cambia la cuenta.

Los avisos son locales al teléfono (localOnly), con texto expandido y categoría de estado. No usan remitentes ficticios, MessagingStyle, respuestas por voz ni extensiones de automóvil. En release nunca aceptan viajes ni pulsan botones de otra aplicación. El botón de aceptación experimental de DiDi permanece solo en debug, con la oferta y la cuenta verificadas.

La preferencia conserva su clave persistida `offer_car_alerts_debug` para no perder la elección existente de cada cuenta. El nombre interno no implica soporte de automóvil. No se borran datos, canales ni preferencias.

Las tarjetas flotantes y los sonidos del semáforo son independientes y se conservan. Ver [sonidos](ANDROID_AUTO_Y_SONIDOS.md).

## Investigación futura

Se guardaron el parche reversible, la documentación histórica y las instrucciones en [Restablecer el prototipo de Android Auto](RESTABLECER_ANDROID_AUTO.md). Recuperar el prototipo no lo convierte en apto para Google Play.

Política: https://developer.android.com/docs/quality-guidelines/car-app-quality

# Avisos cuando el radar se detiene

Un radar que llegó a estar activo muestra **El radar de Conviene se apagó** si se detiene inesperadamente. El aviso contiene una razón breve: pérdida de accesibilidad, retirada del permiso de tarjeta flotante, acceso Premium vencido o pendiente de verificación, sesión invalidada o cierre inesperado del servicio.

Pulsar la notificación o **Revisar y activar** abre **Radar**, cierra las otras pantallas de la app y muestra Play. La pulsación no activa el análisis: el usuario vuelve a pulsar Play y se verifican acceso, consentimiento y permisos con las mismas reglas existentes. La navegación del aviso se consume una sola vez; girar o recrear la pantalla después no obliga a volver a Radar.

## Paradas voluntarias

No genera este aviso al pulsar Stop/Detener, cerrar o cambiar la cuenta, modificar la configuración o finalizar una simulación. Retirar el consentimiento desde la app primero detiene el radar explícitamente; no se presenta como un fallo inesperado.

## Cierre del proceso y límites de Android

La sesión activa guarda un marcador local con propietario de cuenta, fecha de inicio y proceso. Si Android reinicia el servicio tras matar el proceso, el servicio recupera el aviso y se detiene: **no reinicia el análisis automáticamente**. También se comprueba el marcador al volver a abrir la app.

Cuando Android ofrece información de salida del proceso (Android 11 o posterior), se utiliza una causa confirmada, como falta de memoria, error, falta de respuesta, cambios de permisos o uso excesivo de recursos. Si no hay información suficiente se indica que no se pudo confirmar la causa; no se atribuye el cierre a la batería por suposición.

**No se garantiza aviso inmediato ante una detención forzada, apagado del teléfono o bloqueo del proceso por el fabricante.** Android puede impedir toda ejecución y cancelar notificaciones; la recuperación necesita que el sistema vuelva a ejecutar el servicio o que el usuario abra la app. No se añaden alarmas exactas, reinicios por arranque ni un proceso que ignore la detención forzada.

Se necesitan notificaciones permitidas y el canal **Interrupciones del radar** habilitado. El canal es independiente de los avisos de ofertas, que conservan su comportamiento silencioso en el teléfono. Una interrupción se notifica una sola vez; una nueva sesión activa cancela el aviso anterior. Cerrar/cambiar la cuenta elimina el marcador y el aviso pendientes.

## Validación

`RadarStopNotificationTest` prueba el permiso de accesibilidad retirado durante una sesión real del emulador, razón y navegación del aviso, ausencia de autoarranque, Stop voluntario, recuperación deduplicada y separación entre propietarios. La prueba de proceso anterior utiliza un PID simulado: no certifica los tiempos de reinicio del sistema ni el comportamiento de todos los fabricantes ante un cierre forzado.

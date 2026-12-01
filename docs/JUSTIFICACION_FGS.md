# Servicios en primer plano: justificación para Play Console

Borrador para **App content → Foreground service permissions**. Describe el comportamiento del código de esta rama;
revisarlo si cambian `CaptureService`, `RadarService` o los avisos. La lista de casos de uso de Play no es exhaustiva:
ambos servicios se declaran como casos no listados, con su descripción y vídeo. La aprobación no está garantizada.

## `mediaProjection` — `CaptureService`

### Comportamiento comprobado en el código

| Aspecto | Implementación |
| --- | --- |
| Inicio | Solo por acción del usuario: radar activo → «Autorizar sesión OCR» → aviso propio «Captura de pantalla para OCR» con «Aceptar y continuar» / «No aceptar» → diálogo del sistema de MediaProjection (`MainActivity`). |
| Consentimiento por sesión | Cada sesión exige el diálogo del sistema; sin `RESULT_OK` no se inicia el servicio. Además se exige el consentimiento de lectura de la app (`Radar.permitsScreenReading`). |
| Notificación | Persistente mientras dura: «Conviene: captura OCR autorizada», con acción **Detener**. |
| Qué captura | Fotogramas en memoria cada ~0,7 s, **solo** si la app en primer plano es una plataforma habilitada en Ajustes, la pantalla está encendida y el radar activo. |
| Tratamiento | OCR local con ML Kit; la imagen se recicla tras leerla. No se guardan capturas ni se envía texto o imágenes a servidores. |
| Detención | Acción Detener, parada del sistema (`MediaProjection.Callback.onStop`), fin del display virtual, radar detenido, consentimiento retirado o radar sin permiso de lectura. `START_NOT_STICKY`; no arranca al reiniciar el teléfono. |
| Por qué existe | En Android 11+ el radar captura primero con `AccessibilityService.takeScreenshot`, sin este servicio. MediaProjection es la alternativa para Android 8–10 (sin esa API) y para dispositivos donde la captura por accesibilidad falla. Android exige un servicio en primer plano de tipo `mediaProjection` para mantener la proyección. |

### Texto propuesto para la declaración (inglés)

> Conviene helps ride-hailing drivers evaluate trip offers. When the driver starts the radar and explicitly authorizes an
> OCR session (in-app disclosure plus the system screen-capture dialog, required for every session), this foreground
> service keeps the MediaProjection session alive. While a ride platform the driver enabled is in the foreground, it reads
> screen frames in memory, recognizes the offer's fare, distance and time with on-device OCR, and shows the result in the
> app's overlay. Images are never stored or uploaded. A persistent notification with a Stop action is shown for the whole
> session; the session also ends when the driver stops the radar, withdraws consent or the system stops the projection.
> On Android 11+ the app first uses accessibility screenshots; this service is the fallback for Android 8–10 and for
> devices where that capture fails.
>
> Impact if deferred or interrupted: new offers, which stay on screen only a few seconds, are not evaluated until the
> driver authorizes a new session. No data is lost.

### Guion de vídeo (dispositivo de pruebas, sin conducir, sin datos de pasajeros)

1. Abrir Conviene → Inicio → **▶ Iniciar radar** (radar activo).
2. Pulsar **Autorizar sesión OCR** → mostrar el aviso completo → **No aceptar**: no aparece el diálogo del sistema.
3. Repetir → **Aceptar y continuar** → diálogo del sistema → aceptar.
4. Mostrar la notificación «Conviene: captura OCR autorizada» con **Detener**.
5. Abrir una plataforma habilitada con una oferta (o reproducción anónima) y mostrar la evaluación en el overlay.
6. Pulsar **Detener** en la notificación: la notificación desaparece y una nueva sesión exige autorización otra vez.

## `specialUse` — `RadarService`

Subtipo declarado en el manifiesto: `User initiated local ride offer evaluation overlay`.

| Aspecto | Implementación |
| --- | --- |
| Inicio | Botón **▶ Iniciar radar** o **Simular oferta**. Ambos validan configuración y permiso de overlay; el radar real exige además consentimiento de lectura, acceso vigente y accesibilidad activa. |
| Notificación | «Conviene: detector activo» o «Conviene: simulación», con **Detener**. Se retira al parar. |
| Función | Mantiene la sesión que muestra el panel de evaluación sobre las plataformas mientras el conductor trabaja. No acepta ni rechaza viajes. |
| Detención | Botón en Inicio, acción Detener, permisos revocados (overlay, accesibilidad), consentimiento retirado o acceso vencido. `START_NOT_STICKY`. |
| Por qué `specialUse` | Ningún tipo específico (ubicación, multimedia, llamada, sincronización, etc.) describe un panel de evaluación iniciado por el usuario. |

### Texto propuesto (inglés)

> User-initiated session that keeps Conviene's offer-evaluation overlay available while the driver works in a ride-hailing
> app. Started only when the driver taps Start radar (or Simulate), shown with a persistent notification with a Stop action,
> and stopped from the app, the notification, or automatically when overlay/accessibility permission, consent or access is
> revoked. It does not accept or reject trips. If deferred or interrupted, offers are simply not evaluated until the driver
> restarts the radar.

Vídeo: Inicio → **▶ Iniciar radar** → notificación → oferta evaluada en el overlay → **■ Detener radar** → notificación retirada.

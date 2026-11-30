# Política de privacidad — borrador para revisión

> **Borrador técnico, no publicado.** Los campos entre `[[ ]]` deben completarlos el titular de la app.
> No publicar hasta confirmar titular, contacto, URL pública y plazo de conservación del servidor.
> El inventario de la sección 8 se obtuvo del código de esta rama; revisarlo si cambia la app.

**Responsable:** [[Nombre legal del titular o empresa]] · [[País]]
**Contacto de privacidad:** [[correo de soporte]]
**Vigente desde:** [[fecha]] · **URL pública:** [[https://…]]

## 1. Qué hace Conviene

Conviene ayuda a conductores a evaluar ofertas de viaje de Uber, DiDi e inDrive y a llevar sus finanzas. No está afiliada a esas plataformas. No acepta ni rechaza viajes y no pulsa botones de otras aplicaciones.

## 2. Lectura de pantalla (accesibilidad y captura)

Solo si aceptas el aviso dentro de la app, activas el servicio de accesibilidad e inicias el radar, Conviene:

- lee el texto visible y, en Android 11 o superior, toma capturas de pantalla **únicamente mientras una plataforma que habilitaste en Ajustes está en primer plano**;
- como alternativa, usa la captura de pantalla de Android (MediaProjection) cuando la autorizas para una sesión.

Ese contenido puede incluir datos visibles del viaje y del pasajero. Se procesa **en el teléfono** con reconocimiento de texto local. Las imágenes y el texto de pantalla **no se guardan ni se envían** a nuestro servidor ni a terceros. De cada oferta reconocida se guarda localmente: plataforma, país, tarifa, distancias, tiempos, fecha y la evaluación calculada.

Puedes retirar el consentimiento desde **Inicio → Permisos y lectura → Retirar consentimiento**, detener el radar desde Inicio o la notificación, desactivar la accesibilidad en los ajustes de Android o detener la captura desde su aviso del sistema.

## 3. Datos guardados solo en tu teléfono

- Configuración del vehículo, costos, metas y plataformas habilitadas.
- Ofertas evaluadas, viajes, gastos, ingresos adicionales y jornadas que registres.
- Ubicación de estacionamiento: solo cuando pulsas «Guardar dónde estacioné» y concedes la ubicación mientras usas la app. No hay seguimiento continuo ni en segundo plano.

Estos datos no se sincronizan ni se envían a nuestro servidor. La copia de seguridad automática de Android está desactivada. Desinstalar la app o borrar sus datos los elimina.

## 4. Suscripción

Las compras se procesan con Google Play. Para verificar tu suscripción, la app envía a nuestro servidor el **token de compra** y el identificador del producto. El servidor consulta a Google y guarda un **hash SHA-256 del token**, el producto, el estado y las fechas de vigencia. No recibe tu nombre, correo, ubicación, viajes ni capturas. Conservación: [[plazo y criterio definidos por el titular]].

Google trata los datos del pago según su propia política de privacidad.

## 5. Servicios de terceros incluidos en la app

- **Google Play Billing** (compras).
- **Google ML Kit, reconocimiento de texto local**: el análisis ocurre en el teléfono; Google indica que ML Kit puede enviar métricas de uso y diagnóstico del SDK. [[Revisar la divulgación de datos de ML Kit vigente antes de publicar.]]

No usamos publicidad ni analítica propia.

## 6. Permisos

Accesibilidad, mostrar sobre otras apps, servicio en primer plano (radar y captura), notificaciones y ubicación mientras se usa la app. Cada uno se solicita para la función descrita y puede revocarse desde Android.

## 7. Tus derechos y contacto

Para consultas o solicitudes sobre el registro de suscripción del servidor, escribe a [[correo de soporte]]. [[Agregar derechos según la legislación aplicable en México y Chile.]]

## 8. Inventario técnico (para Data safety, no publicar tal cual)

| Dato | Dónde | Sale del teléfono | Origen en el código |
| --- | --- | --- | --- |
| Texto/capturas de otras apps | Memoria temporal | No | `OfferAccessibilityService`, `CaptureService`, `ScreenOcr` |
| Ofertas evaluadas (números, sin pasajero) | Room local | No | `Radar.process` → `LedgerRepository.offer` |
| Viajes, gastos, extras, jornadas | Room local | No | `LedgerRepository` |
| Configuración y consentimiento | DataStore local | No | `Preferences` |
| Ubicación de estacionamiento | DataStore local | No | `ParkingPage` → `Preferences.saveParking` |
| Token de compra + producto | Servidor propio (hash) | Sí, HTTPS | `Subscriptions.verify` → `/v1/purchases/verify` |
| Datos de compra | Google Play | Sí (Google) | Play Billing |
| Métricas del SDK ML Kit | Google | Posible, según Google | `com.google.mlkit:text-recognition` |

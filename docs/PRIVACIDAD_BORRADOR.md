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

## 3. Datos locales y financieros

- Configuración del vehículo, costos, metas y plataformas habilitadas.
- Ofertas evaluadas, viajes, gastos, ingresos adicionales y jornadas que registres.
- Ubicación de estacionamiento: solo cuando pulsas «Guardar dónde estacioné» y concedes la ubicación mientras usas la app. No hay seguimiento continuo ni en segundo plano.

Las finanzas personales y la ubicación de estacionamiento no se sincronizan. Las ofertas pueden aportar exclusivamente los campos estadísticos de la sección 9 cuando lo aceptes por separado. La copia de seguridad automática de Android está desactivada. Desinstalar la app o borrar sus datos elimina el historial local. En dispositivos compartidos los registros y preferencias se separan por cuenta; importar registros anteriores requiere confirmación.

## 4. Suscripción

Las compras se procesan con Google Play. Para verificar tu suscripción, la app envía a nuestro servidor el **token de compra** y el identificador del producto. El servidor consulta a Google y guarda un **hash SHA-256 del token**, el producto, el estado y las fechas de vigencia. No recibe tu nombre, correo, ubicación, viajes ni capturas. Conservación: [[plazo y criterio definidos por el titular]].

Google trata los datos del pago según su propia política de privacidad.

## 5. Servicios de terceros incluidos en la app

- **Google Play Billing** (compras).
- **Clerk** (cuenta obligatoria e inicio de sesión): recibe los datos de identidad y autenticación que proporciones y los datos técnicos tratados por sus SDK. Conservamos una identidad local cifrada para el uso sin conexión después del primer ingreso. [[Revisar ubicación de tratamiento, subencargados, retención, telemetría y transferencias internacionales de la instancia y SDK concretos antes de publicar.]]
- **Google ML Kit, reconocimiento de texto local**: el análisis ocurre en el teléfono; Google indica que ML Kit puede enviar métricas de uso y diagnóstico del SDK. [[Revisar la divulgación de datos de ML Kit vigente antes de publicar.]]

No usamos publicidad. La contribución estadística opcional se describe a continuación y no se habilita por iniciar sesión o aceptar la lectura de pantalla.

## 6. Permisos

Accesibilidad, mostrar sobre otras apps, servicio en primer plano (radar y captura), notificaciones y ubicación mientras se usa la app. Cada uno se solicita para la función descrita y puede revocarse desde Android.

## 7. Tus derechos y contacto

Para consultas o solicitudes sobre el registro de suscripción del servidor, escribe a [[correo de soporte]]. [[Agregar derechos según la legislación aplicable en México y Chile.]]

## 8. Inventario técnico (para Data safety, no publicar tal cual)

| Dato | Dónde | Sale del teléfono | Origen en el código |
| --- | --- | --- | --- |
| Texto/capturas de otras apps | Memoria temporal | No | `OfferAccessibilityService`, `CaptureService`, `ScreenOcr` |
| Ofertas evaluadas (números, sin pasajero) | Room local; estadísticas opcionales en servidor | Solo con consentimiento separado | `LedgerRepository` → `MarketOutbox` → `MarketSyncWorker` |
| Viajes, gastos, extras, jornadas | Room local | No | `LedgerRepository` |
| Configuración y consentimiento de lectura | DataStore local | No | `Preferences` |
| Ubicación de estacionamiento | DataStore local | No | `ParkingPage` → `Preferences.saveParking` |
| Token de compra + producto | Servidor propio (hash) | Sí, HTTPS | `Subscriptions.verify` → `/v1/purchases/verify` |
| Datos de compra | Google Play | Sí (Google) | Play Billing |
| Métricas del SDK ML Kit | Google | Posible, según Google | `com.google.mlkit:text-recognition` |
| Cuenta y autenticación | Clerk; marcador cifrado local | Sí, Clerk | `AccountSession`, SDK Clerk |
| Consentimiento y contribuyente seudónimo | Servidor propio | Sí, HTTPS | `/v1/market/consent`, HMAC de sujeto Clerk |

## 9. Contribución estadística voluntaria

Está desactivada inicialmente. En **Ajustes → Cuenta y estadísticas** puedes elegir manualmente tu ciudad y aceptar compartir país, región, plataforma, tipo de servicio, moneda, fecha/franja horaria, tarifa ofrecida, distancias y tiempos disponibles, completitud y estado de confirmación de la oferta. No se comparten nombres, direcciones, GPS, capturas, OCR, gastos, metas, jornadas personales ni tokens de compra con el mercado. Las ofertas simuladas no se envían. El consentimiento de lectura de pantalla sigue siendo independiente.

La cuenta se transforma mediante HMAC en un identificador seudónimo del servidor para deduplicación, control de contribuciones y retiro. No se afirma que las aportaciones sean anónimas. El servidor conserva originales inicialmente 30 días, agregados por hora 90 días, diarios 12 meses y mensuales 5 años. Las particiones pueden añadir hasta un intervalo al plazo; los periodos son configurables y deben coincidir con la política publicada. [[Confirmar estos plazos, base jurídica, límites legales y mecanismo de actualización de consentimiento antes de activar producción.]]

Desactivar detiene inmediatamente la recolección local y borra la cola. Si no hay conexión, la app informa que la revocación aún debe confirmarse en el servidor; se reintenta al recuperar conexión y una sesión válida. Cerrar sesión detiene radar y sincronización, conservando los datos locales para la cuenta.

**Eliminar mis aportaciones del servidor** solicita borrar los originales aún conservados y reconstruir sus resúmenes recientes. Los resúmenes históricos que ya no conservan originales no permiten restar una cuenta individual y pueden permanecer. Los bitmaps son indicadores de diversidad y no una garantía de anonimización. [[El responsable debe determinar si esta conservación cumple la solicitud y la legislación aplicable; establecer un canal alternativo de atención y un procedimiento para eliminar agregados cuando corresponda.]] La eliminación de contribuciones no elimina la cuenta Clerk, compras ni finanzas locales. Para eliminar tu cuenta y otros datos escribe a [[correo de privacidad]] y usa [[URL web de eliminación de cuenta y datos requerida para publicación]].

La auditoría administrativa conserva identificadores seudónimos y acciones 90 días; métricas técnicas de ingestión 30 días. No contiene pasajeros ni contenido de pantallas. Los accesos administrativos se restringen mediante roles del servidor.

## 10. Revisión legal pendiente

La integración de notificaciones registra identificador de instalación, token de Firebase Cloud Messaging, cuenta y fecha de actualización en el servidor cuando se permiten los avisos. El token se solicita expresamente con ese permiso; la inicialización automática de mensajería está desactivada. Google transmite los mensajes y puede tratar los identificadores técnicos necesarios según sus condiciones. El panel conserva contenido y estado de los envíos para el seguimiento del equipo autorizado. Revocar el permiso elimina el registro al volver al primer plano; cambiar o cerrar la cuenta limpia avisos y filtra mensajes de la cuenta anterior. Las notificaciones no requieren Premium y son independientes del radar y las estadísticas. Esta comunicación y los datos de instalación deben reflejarse en las declaraciones publicadas de la app, junto con la política actualizada en `landing/src/pages/privacidad-app.astro`.

Este borrador no certifica cumplimiento. Revisar el régimen mexicano aplicable en el [Diario Oficial de la Federación](https://www.dof.gob.mx/) y la normativa chilena vigente en [BCN, Ley 21.719](https://www.bcn.cl/leychile/Navegar?idNorma=1209272), incluidas disposiciones transitorias y modificaciones. Confirmar responsable, avisos, bases jurídicas, derechos, transferencias, plazos y eliminación de cuenta con asesoría legal antes de publicar; no inferir fechas de vigencia a partir de resúmenes de buscadores.

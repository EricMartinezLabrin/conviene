# Diagnóstico de publicación — Conviene

Revisión: 30 de noviembre de 2026. Base examinada: `9237707f4ed8d87c0fac5ad659343dfde1b17f4a`.
El propietario confirmó que Conviene todavía no está creada en ninguna tienda.

## Decisión recomendada

Preparar primero la publicación Android conservando Kotlin, Compose y el comportamiento del motor.
La primera versión iPhone necesita un alcance propio: el repositorio no contiene cliente iOS
y la lectura por AccessibilityService más el overlay de WindowManager no tiene una conversión directa.
No iniciar una reescritura general ni vender paridad del radar antes de un prototipo iOS comprobado.

## Lo que existe

| Área | Estado comprobado en código |
| --- | --- |
| Android | Kotlin/Compose, paquete `com.fadetechs.conviene`, minSdk 26, targetSdk/compileSdk 36. |
| Función principal | Lectura de ofertas Uber/DiDi/inDrive, accesibilidad y OCR local, panel sobre otras apps. No acepta ni rechaza viajes. |
| Finanzas | Viajes, gastos, jornadas, reportes y configuración local con Room/DataStore; aritmética BigDecimal. |
| Monetización | Google Play Billing 8.0.0, mensual/anual, verificación Ktor y notificaciones RTDN. |
| Producción | La documentación declara servidor, credenciales y productos pendientes. No se comprobó un servicio externo real. |
| iPhone | No hay proyecto Xcode, SwiftUI, destinos Kotlin/Native ni integración StoreKit. `core` es JVM y utiliza `java.math.BigDecimal`. |
| Cuentas, publicidad y contenido compartido | No se encontraron cuentas propias, SDK publicitario ni publicación de contenido de usuarios en el código revisado. |

## Cambios pequeños de esta propuesta

- Avisos separados de accesibilidad y captura, con aceptación afirmativa y opción de rechazar.
  Consentimiento de lectura versionado y persistido; la lectura real se bloquea si falta,
  incluso cuando el permiso de Android se habilitó por fuera de la app. La simulación no lo exige.
- Bloqueo de apertura de compra cuando la URL del servidor no es una base HTTPS válida; la verificación utiliza la misma validación.
- Pruebas del consentimiento y de la configuración de facturación.
- Flujo de GitHub Actions para pruebas JVM, Android Lint, compilación debug y compilación de pruebas instrumentadas.

Estos cambios no despliegan el servidor, no firman una publicación y no acreditan aprobación de las tiendas.

## Pendientes Android, en orden

1. **Identidad de publicación.** Confirmar titular de Play Console, países iniciales, soporte y política pública de privacidad.
   No cambiar el paquete sin una decisión explícita; una publicación futura quedará ligada a esa identidad.
2. **Privacidad dentro de la app.** Publicar una política con titular, contacto, uso de accesibilidad/capturas,
   ubicación de estacionamiento, finanzas locales y datos de compras/servidor; enlazarla desde Ajustes y Premium.
   Revisar también los datos enviados por dependencias. Procesamiento local no permite deducir automáticamente
   que todos los apartados de Data Safety sean «sin recolección».
3. **Accesibilidad y primer plano.** Completar declaración y video en Play Console, incluyendo aviso,
   rechazo, aceptación, activación, radar y detención. Conviene no se presenta como herramienta para discapacidad.
   Justificar `specialUse` y declarar `mediaProjection`; mantener el control humano de aceptar/rechazar viajes.
4. **Compras reales.** Crear `conviene_premium`, planes `monthly`/`annual` y ofertas elegibles;
   desplegar API HTTPS/PostgreSQL con credenciales externas y configurar RTDN. Probar compra, restauración,
   cancelación, vencimiento, revocación, pago pendiente y fallo temporal del servidor desde una instalación de Play.
   La validación de URL evita una configuración inválida, pero no demuestra que el servidor esté disponible.
5. **Servidor operativo.** Dimensionar el límite interno de 30 verificaciones/minuto por conexión directa si hay proxy;
   los clientes pueden compartir IP local. Definir retención y respaldos. No borrar volúmenes para resolver migraciones.
6. **Binario.** Compilar AAB firmado con clave externa y Play App Signing. Inspeccionar las bibliotecas `.so`
   incorporadas por dependencias y verificar páginas de 16 KB en el binario real; no inferir incompatibilidad o compatibilidad por usar Kotlin.
7. **Prueba funcional corta.** Ofertas reales en un dispositivo de pruebas, sin conducir mientras se opera:
   plataformas/países efectivamente anunciados, consentimiento/rechazo, revocación, captura, rotación,
   proceso terminado y detención. No usar pruebas sintéticas como evidencia de compatibilidad comercial total.
8. **Ficha y revisión.** Icono de tienda, capturas reales sin pasajeros, descripción exacta, clasificación,
   Data Safety, instrucciones del revisor y disponibilidad de backend durante revisión.
   Si la cuenta es personal y fue creada después del 13-11-2023, comprobar el requisito de 12 testers/14 días.

El target 36 actual satisface el requisito general vigente al revisar; no hace falta migrar el proyecto solo por ese punto.
Ni compilar ni completar el aviso garantizan que Google apruebe el uso de accesibilidad.

## Alcance iPhone para decidir con el propietario

| Opción | Trabajo y límite |
| --- | --- |
| Cliente SwiftUI específico | Calculadora, viajes/gastos, reportes, ajustes, estacionamiento e importación voluntaria de capturas con PhotosPicker + Vision OCR. Reutilizar reglas y casos numéricos del motor Android. |
| Radar continuo experimental | Prototipo aparte con APIs públicas de captura consentida; no acredita overlay global ni lectura equivalente de otras apps. Decidir solo tras evidencia en un iPhone real. |

Para una versión iOS con Premium se necesita StoreKit y verificación de transacciones Apple;
Google Play Billing no cubre compras de App Store. Apple exige actualmente Xcode 26+ y SDK iOS 26+ para subir builds.

No afirmar que iOS jamás permite capturar pantalla: ReplayKit admite flujos iniciados por el usuario.
La documentación actual también describe ScreenCaptureKit en iOS 27+, cuya disponibilidad y soporte
en los teléfonos objetivo deben verificarse antes de adoptarlo. Ninguna de estas fuentes demuestra
un panel interactivo general sobre Uber/DiDi/inDrive. La ventana UIKit de una app pertenece a su propia escena.

## Evidencia y límites de esta revisión

- Se inspeccionaron fuentes Android, motor, facturación, servidor, pruebas y documentación del commit base.
- `docs/VALIDACION.md` contiene resultados previos del desarrollador. No se presentan como pruebas repetidas en esta revisión.
- Intento local: `bash ./gradlew -PserverOnly :core:test :server:test :server:installDist`.
  Falló antes de compilar al descargar Gradle 8.11.1: `java.net.SocketException: Network is unreachable`.
  El entorno local tampoco contiene Android SDK ni JDK 17.
- El workflow compila pruebas instrumentadas, pero no las ejecuta. Requieren emulador aislado o dispositivo elegido para pruebas.
- No se accedió a Play Console/App Store Connect, no hay AAB de producción comprobado y no se ejecutó Claude Code en este entorno.
  La coordinación pendiente está en [CLAUDE_CODE_PUBLICACION.md](CLAUDE_CODE_PUBLICACION.md).

## Fuentes oficiales consultadas

- [Google Play: API objetivo](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en-en).
- [Google Play: AccessibilityService y consentimiento](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en).
- [Android: MediaProjection](https://developer.android.com/media/grow/media-projection).
- [Android: páginas de 16 KB](https://developer.android.com/guide/practices/page-sizes).
- [Google Play: datos y privacidad](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en).
- [Google Play: pruebas para nuevas cuentas personales](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en).
- [Apple: requisitos de SDK](https://developer.apple.com/news/upcoming-requirements/?id=04282026a).
- [Apple: App Review Guidelines](https://developer.apple.com/app-store/review/guidelines/).
- [Apple: ventanas de la propia app](https://developer.apple.com/documentation/UIKit/UIWindowScene).
- [Apple: captura ReplayKit y consentimiento](https://support.apple.com/en-gb/guide/security/seca5fc039dd/web).
- [Apple: captura ScreenCaptureKit en iOS](https://developer.apple.com/documentation/screencapturekit/capturing-screen-content-on-ios).

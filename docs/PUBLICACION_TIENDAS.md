# Diagnóstico de publicación — Conviene

La revisión histórica siguiente no certifica la nueva integración Clerk. Ver [PENDIENTES_EXTERNOS.md](PENDIENTES_EXTERNOS.md): actualizar divulgaciones de datos/SDK, eliminación de cuenta, credenciales de revisión y volver a validar el artefacto release antes de publicar. La compilación debug no acredita aprobación de Google Play.

Revisión: 30 de noviembre de 2026, sobre la propuesta `codex/store-readiness` (`7f5e99e`) y la rama
`claude/android-play-readiness`. Conviene todavía no está creada en ninguna tienda. Evidencia de pruebas en
[VALIDACION.md](VALIDACION.md#revisión-para-publicación--30-de-noviembre-de-2026).

## Estado comprobado en código

| Área | Estado |
| --- | --- |
| Android | Kotlin/Compose, `com.fadetechs.conviene`, minSdk 26, target/compile 36, AGP 8.10.1, versión 1 (1.0.0). |
| Radar | AccessibilityService (texto + `takeScreenshot` en Android 11+), MediaProjection como alternativa, ML Kit OCR local, overlay `TYPE_APPLICATION_OVERLAY`. No acepta ni rechaza viajes. |
| Compatibilidad real | Parsers con regresiones de capturas aportadas (DiDi MX, UberX MX). Ninguna plataforma validada en vivo. |
| Finanzas | Viajes, gastos, extras, jornadas y reportes locales (Room/DataStore, `BigDecimal`). |
| Suscripciones | Billing 8.0.0, `conviene_premium` mensual/anual, restauración, enlace de cancelación, verificación en servidor Ktor + RTDN. Servidor no desplegado; productos no creados. |
| iPhone | No hay cliente iOS. `core` es JVM (`java.math.BigDecimal`). |

## Revisión de la propuesta del PR #1

| Cambio | Decisión | Evidencia |
| --- | --- | --- |
| Avisos de accesibilidad y captura con aceptación afirmativa | Conservado | Instrumentadas: rechazar no abre ajustes ni captura; aceptar sí. |
| Consentimiento versionado que bloquea toda lectura | Conservado | Instrumentadas nuevas: sin consentimiento o retirado no se analiza. |
| Filtro de plataformas deshabilitadas en servicios | Conservado | Instrumentada nueva con control positivo. |
| Bloqueo de compra con URL de servidor inválida | Conservado | 4 pruebas JVM. |
| Workflow de GitHub Actions | Conservado | Compila, JVM y Lint en verde; **no** ejecuta instrumentadas. |
| `CLAUDE_CODE_PUBLICACION.md` | Retirado | Era un encargo para un agente, ya ejecutado. |
| Faltaba retirar el consentimiento dentro de la app | Corregido | Botón en Inicio → Permisos y lectura. |

## Cambios de esta rama

- Retirada del consentimiento de lectura desde Inicio: detiene radar y captura.
- Enlace a la política de privacidad en Ajustes y Premium, desde `-PprivacyPolicyUrl`.
- Las tareas release fallan sin `billingApiUrl` y `privacyPolicyUrl` HTTPS públicas.
- Precios con periodos legibles («Gratis durante 7 días, luego … cada mes») en lugar de `P7D`/`P1M`.
- `gradlew` ejecutable en Unix; pruebas nuevas descritas en VALIDACION.md.
- Borrador de política e inventario de datos: [PRIVACIDAD_BORRADOR.md](PRIVACIDAD_BORRADOR.md).

## Requisitos Google Play verificados (30-11-2026)

| Requisito | Estado de Conviene | Fuente |
| --- | --- | --- |
| Apps nuevas: target API 36 desde 31-08-2026 | Cumple | [Target API](https://support.google.com/googleplay/android-developer/answer/11926878) |
| Páginas de 16 KB (target 35+, código nativo) | `.so` y APK verificados; AAB en VALIDACION.md | [Page sizes](https://developer.android.com/guide/practices/page-sizes) |
| Billing 8+ (8 vale hasta 31-08-2027) | 8.0.0 cumple; 9.1.0 disponible, opcional | [Deprecation FAQ](https://developer.android.com/google/play/billing/deprecation-faq) |
| Accesibilidad: declaración, divulgación destacada, consentimiento afirmativo, vídeo | Divulgación y rechazo implementados; declaración y vídeo pendientes | [Accessibility API](https://support.google.com/googleplay/android-developer/answer/10964491) |
| FGS: declaración por tipo con vídeo | `specialUse` con subtipo declarado; pendiente en Console | [FGS](https://support.google.com/googleplay/android-developer/answer/13392821) |
| Política de privacidad en Console **y** dentro de la app | Enlace listo; falta URL pública | [User Data](https://support.google.com/googleplay/android-developer/answer/10144311) |
| Suscripciones: precio, frecuencia, renovación, prueba y cancelación visibles | Cumple en UI; validar con productos reales | [Subscriptions](https://support.google.com/googleplay/android-developer/answer/9900533) |
| Cuenta personal nueva: 12 testers × 14 días | Depende del tipo de cuenta | [Testing](https://support.google.com/googleplay/android-developer/answer/14151465) |
| Verificación de desarrolladores Android (desde 30-09-2026) | Revisar en Console | [Verificación](https://support.google.com/googleplay/android-developer/answer/16984799) |

## Riesgos de revisión que no resuelve el código

1. **Términos de las plataformas.** Device and Network Abuse prohíbe usar un servicio de forma que viole sus términos.
   No se han revisado los términos de Uber, DiDi e inDrive para conductores. Decisión y responsabilidad del titular.
2. **`mediaProjection` para OCR.** Decisión: se mantiene con la compatibilidad actual (Android 8+). La lista de casos
   de uso de Play no es exhaustiva; se declara como caso no listado con descripción, consentimiento por sesión,
   notificación, detención y vídeo: [JUSTIFICACION_FGS.md](JUSTIFICACION_FGS.md). La aprobación no está garantizada.
3. **Ubicación precisa.** Desde 27-01-2027 Play pide justificar `ACCESS_FINE_LOCATION` (alcance por confirmar).
   Hoy solo se usa al guardar el estacionamiento.
4. **Aprobación de accesibilidad.** Ni el aviso ni la compilación garantizan que Google acepte el uso declarado.

## Pendientes Android que requieren al titular

1. Titular de la cuenta de Play Console, tipo de cuenta (personal/organización) y verificación de desarrollador.
2. Correo de soporte, URL pública de la política (completar [el borrador](PRIVACIDAD_BORRADOR.md)) y plazo de conservación.
3. Dominio HTTPS y despliegue del servidor con PostgreSQL, credenciales de Play fuera del repo y Pub/Sub (PRODUCCION.md).
4. Producto `conviene_premium`, planes `monthly`/`annual`, precios MX/CL y prueba de 7 días.
5. Clave de subida (fuera del repo) y Play App Signing; primer AAB firmado a prueba interna.
6. Compra, prueba, restauración, cancelación, vencimiento y RTDN con cuentas tester instalando desde Play.
7. Vídeos: aviso → rechazar → volver a mostrar → aceptar → activar accesibilidad → radar → detener;
   y uso del overlay (`specialUse`). Usar un dispositivo de pruebas con ofertas reales, sin conducir.
8. Ficha: icono 512 px, gráfico 1024×500, capturas sin datos de pasajeros, descripción que documente la accesibilidad,
   Data safety coherente con la política, clasificación de contenido e instrucciones para el revisor.

## iPhone — decisión de alcance pendiente

No se ha iniciado un cliente iOS. Fuentes oficiales de Apple consultadas el 30-11-2026.

| Función Android | En iOS | Vía pública |
| --- | --- | --- |
| Leer texto o interfaz de otra app (lectura por accesibilidad) | **No** | No hay API pública equivalente a AccessibilityService ([seguridad](https://support.apple.com/guide/security/security-of-runtime-process-sec15bfe098e/web)) |
| Captura consentida de la pantalla completa, incluidas otras apps | **Sí, con indicador del sistema** | ReplayKit: extensión de broadcast iniciada por el usuario ([RPBroadcastSampleHandler](https://developer.apple.com/documentation/replaykit/rpbroadcastsamplehandler), marcada como reemplazada en el SDK de iOS 27); [ScreenCaptureKit en iOS 27+](https://developer.apple.com/documentation/screencapturekit/capturing-screen-content-on-ios) |
| OCR local de esas capturas | Sí; viabilidad continua por prototipar | Vision; límites de memoria de extensiones y ejecución en segundo plano por medir en iPhone real |
| OCR de captura que el conductor toma e importa | Sí | PhotosPicker o Share Extension + Vision |
| Panel flotante interactivo sobre otra app | **No** | Sustitutos parciales: notificación, Live Activity, PiP (riesgo de revisión) |
| Calculadora, finanzas, reportes, estacionamiento | Sí | SwiftUI + almacenamiento local + Core Location |
| Premium | Sí, con StoreKit 2 | App Store Server API / Notifications V2; Google Play no desbloquea iOS salvo que también se venda en iOS (3.1.3(b)) |

Opciones:

- **A. Cliente SwiftUI sin radar (recomendada).** Calculadora de oferta, finanzas, reportes, estacionamiento e importación
  voluntaria de capturas con Vision. Las reglas de `core` (~400 líneas) se portan a Swift con `Decimal` y se comparan
  contra los mismos casos numéricos de las pruebas JVM. Es la de menor trabajo con utilidad real y bajo riesgo de revisión.
- **B. A + prototipo de radar por captura consentida.** Captura de pantalla completa iniciada por el usuario
  (ReplayKit; ScreenCaptureKit en iOS 27+) con OCR de Vision y aviso por notificación o Live Activity en lugar de panel.
  Hay que medir en iPhone real la memoria, la ejecución en segundo plano y la latencia. Riesgos 2.5.14, 2.5.4, 5.1.1 y
  5.2.2 (términos de terceros); conviene consultar a App Review antes de invertir.

Ninguna opción está aprobada. No se descarta una función solo porque falte un ejemplo oficial; se descarta cuando no
existe API pública que la permita.
- **Descartado sin evidencia nueva:** Flutter, React Native o Kotlin Multiplatform. El radar, que es lo difícil, no depende
  del framework; `core` es pequeño y portarlo cuesta menos que migrar el proyecto.

Decisiones necesarias del titular: opción A o B; Premium en iOS desde la primera versión o versión gratuita inicial;
titular de Apple Developer Program (99 USD/año).

### macOS y Xcode por alternativa (verificado 30-11-2026)

La Mac de revisión tiene macOS Sequoia 15.3.1 y solo Command Line Tools; ningún Xcode 26 funciona en ella.
Requisitos de Apple: subidas con SDK iOS 26 desde 28-04-2026 y, ya anunciado, **SDK iOS 27 desde abril de 2027**
([upcoming requirements](https://developer.apple.com/news/upcoming-requirements/), [anuncio](https://developer.apple.com/news/?id=k1mtkt1k),
[Xcode](https://developer.apple.com/xcode/system-requirements/)).

| Alternativa | Xcode | macOS mínimo | Notas |
| --- | --- | --- | --- |
| Prototipo local de A, sin subir | 16.4 (SDK iOS 18.5) | Sequoia 15.3 (sirve la actual) | Simulador y dispositivo; no se acepta para subir |
| A, publicada antes de abril de 2027 | 26.0–26.3 (SDK iOS 26.2) | Sequoia 15.6 (actualización menor; última 15.8.3) | Destino iOS 15+; sin ScreenCaptureKit |
| B con ReplayKit | 26.0–26.3 | Sequoia 15.6 | API marcada obsoleta en iOS 27; comportamiento en iOS 27 sin confirmar |
| B con ScreenCaptureKit (iOS 27+) | 27.x | Tahoe 26.6 (actualización mayor; última 26.7.3) | Requiere iPhone con iOS 27 |
| Cualquier subida desde abril de 2027 | 27.x | Tahoe 26.6 | Aplica a A y a B |

Actualizar macOS afecta a los demás servicios de la Mac de compilación (reinicio y, en una actualización mayor,
revalidación de herramientas). Esa evaluación se entrega aparte. No se actualiza el sistema sin decisión del propietario.

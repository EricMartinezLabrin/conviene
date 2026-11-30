# Diagnóstico de publicación — Conviene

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
2. **`mediaProjection` para OCR.** El caso listado por Play es proyectar a otra pantalla; OCR local sería un caso
   personalizado sin aceptación garantizada. En Android 11+ el radar ya captura por accesibilidad sin este servicio.
   Opciones: declararlo y justificarlo, o retirar la alternativa MediaProjection y subir minSdk a 30 (pierde Android 8–10).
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
| Leer texto de Uber/DiDi/inDrive (AccessibilityService) | **No** | No existe API para leer otra app ([seguridad](https://support.apple.com/guide/security/security-of-runtime-process-sec15bfe098e/web)) |
| Panel flotante interactivo sobre otra app | **No** | Sustitutos parciales: PiP (riesgo de revisión), Live Activity, notificación |
| Captura continua + OCR de otras apps | **Parcial, solo iOS 27+** | [ScreenCaptureKit iOS](https://developer.apple.com/documentation/screencapturekit/capturing-screen-content-on-ios): pantalla completa con selector del sistema; segundo plano por prototipar |
| OCR de captura que el conductor importa | Sí | PhotosPicker o Share Extension + Vision |
| Calculadora, finanzas, reportes, estacionamiento | Sí | SwiftUI + almacenamiento local + Core Location |
| Premium | Sí, con StoreKit 2 | App Store Server API / Notifications V2; Google Play no desbloquea iOS salvo que también se venda en iOS (3.1.3(b)) |

Opciones:

- **A. Cliente SwiftUI sin radar (recomendada).** Calculadora de oferta, finanzas, reportes, estacionamiento e importación
  voluntaria de capturas con Vision. Las reglas de `core` (~400 líneas) se portan a Swift con `Decimal` y se comparan
  contra los mismos casos numéricos de las pruebas JVM. Es la de menor trabajo con utilidad real y bajo riesgo de revisión.
- **B. A + prototipo de radar con ScreenCaptureKit.** Solo iOS 27+, captura de pantalla completa con indicador,
  aviso por notificación o Live Activity en lugar de panel. Riesgos 2.5.14, 2.5.4, 5.1.1 y 5.2.2 (términos de terceros);
  conviene consultar a App Review antes de invertir.
- **Descartado sin evidencia nueva:** Flutter, React Native o Kotlin Multiplatform. El radar, que es lo difícil, no depende
  del framework; `core` es pequeño y portarlo cuesta menos que migrar el proyecto.

Decisiones necesarias del titular: opción A o B; Premium en iOS desde la primera versión o versión gratuita inicial;
titular de Apple Developer Program (99 USD/año).

Bloqueo técnico en esta Mac: tiene macOS 15.3.1 y solo Command Line Tools. Xcode 26 (obligatorio para subir desde
28-04-2026) requiere macOS 15.6 o posterior; Xcode 27 (SDK iOS 27) requiere macOS Tahoe 26.6
([requisitos](https://developer.apple.com/xcode/system-requirements/), [subidas](https://developer.apple.com/news/upcoming-requirements/)).
Actualizar macOS e instalar Xcode es una decisión del propietario del equipo.

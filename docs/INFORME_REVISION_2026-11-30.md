# Informe de revisión para tiendas — 30-11-2026

Ejecutado con Claude Code en una Mac (macOS 15.3.1, arm64, sin Xcode) para la revisión independiente de los cambios.
Se omitieron rutas locales, identificadores de dispositivos y datos de otros proyectos del equipo.
Evidencia detallada en [VALIDACION.md](VALIDACION.md#revisión-para-publicación--30-de-noviembre-de-2026) y diagnóstico en
[PUBLICACION_TIENDAS.md](PUBLICACION_TIENDAS.md).

## 1. Estado y accesos

- **Rama:** `claude/android-play-readiness`, sobre la propuesta `codex/store-readiness` (`7f5e99e`). Sin integrar en `main`.
- **Herramientas:** JDK 17.0.20, Android SDK 36, build-tools 35 y 36, Gradle 8.11.1, AGP 8.10.1.
- **Emulador:** dedicado a Conviene: Pixel 7, Android 16 / API 36, Google APIs, sin Play Store.
  - No se usaron teléfonos físicos ni emuladores de otros proyectos.
- **Sin acceso:** Play Console, App Store Connect, Google Cloud, dominio y servidor desplegado. Conviene no existe en ninguna tienda.

## 2. Revisión de la propuesta `codex/store-readiness`

**CI de GitHub (run 46464228590):** verde. Ejecuta JVM, Lint, compilación debug y compila las pruebas instrumentadas, pero **no las ejecuta**.

| Cambio | Decisión | Evidencia |
| --- | --- | --- |
| Aviso de accesibilidad o captura con «Aceptar» / «No aceptar» | Conservado | Instrumentada: rechazar no abre ajustes ni la autorización de captura |
| Consentimiento versionado que bloquea servicios, OCR y radar | Conservado | 2 instrumentadas nuevas |
| Filtro de plataformas deshabilitadas en servicios | Conservado | Instrumentada nueva con control positivo |
| Bloqueo de compra si la URL del servidor no es HTTPS válida | Conservado | 4 JVM |
| Workflow de GitHub Actions | Conservado | Limitación anotada |
| Encargo para agentes en `docs/` | Retirado | No era documentación del proyecto |

**Defecto encontrado:** el consentimiento no podía retirarse dentro de la app. Corregido.

## 3. Cambios adicionales

- **Inicio → Permisos y lectura:** muestra el estado del aviso y permite «Retirar consentimiento de lectura». Al pulsarlo se borra primero el consentimiento y después se detienen el radar y la captura.
- **Política de privacidad:**
  - `-PprivacyPolicyUrl` genera `BuildConfig.PRIVACY_POLICY_URL`.
  - Enlace en Ajustes y en Premium.
  - Sin URL, la app indica que está pendiente.
- **`checkReleaseConfiguration`:** las tareas release fallan si `billingApiUrl` o `privacyPolicyUrl` no son HTTPS públicas.
  - `-PskipReleaseChecks=true` sirve solo para inspección local y no se debe subir.
- **Precios:** periodos legibles («Gratis durante 7 días, luego MXN 99.00 cada mes») en lugar de `P7D`/`P1M`. 4 pruebas JVM; los importes son ficticios.
- **Pruebas instrumentadas:**
  - Una plataforma deshabilitada no se analiza ni se guarda.
  - Con el consentimiento ausente o retirado no se lee.
  - La retirada desde la interfaz detiene el radar.
  - El enlace de privacidad aparece en Ajustes y en Premium.
  - La simulación funciona con el consentimiento rechazado.
- **`gradlew`:** ahora es ejecutable en Unix.
- **Documentación:**
  - Diagnóstico, validación y borrador de privacidad con campos `[[ ]]` para el titular.
  - Justificación del servicio en primer plano de captura en [JUSTIFICACION_FGS.md](JUSTIFICACION_FGS.md).

## 4. Pruebas ejecutadas

| Comprobación | Propuesta `7f5e99e` | Esta rama |
| --- | --- | --- |
| `:core:test` / `:server:test` / `:app:testDebugUnitTest` | 36/36 · 4/4 · 8/8 | 36/36 · 4/4 · 12/12 |
| `:app:lintDebug` | 0 errores · 34 avisos | 0 errores · 37 avisos |
| Instrumentadas en el emulador dedicado | **11/11** | **15/15** |
| `:app:bundleRelease` sin URL o con política `http://` | — | Falla, como se esperaba |
| AAB de inspección (`-PskipReleaseChecks=true`) | — | Generado (31,9 MB) |

**16 KB:**
- El AAB declara `PAGE_ALIGNMENT_16K`.
- bundletool 1.18.0 generó 4 APK por ABI y todos pasan `zipalign -c -P 16`.
- Las `.so` de 64 bits (ML Kit OCR, graphics-path y DataStore) tienen segmentos `LOAD 0x4000`.

**Acceso de desarrollo en release:**
1. En debug se activó «Premium de desarrollo».
2. Se instaló encima la release, firmada solo para la prueba local con la clave debug estándar y conservando los datos.
3. La release no mostró el panel, el estado quedó en «Pendiente de verificar» e Inicio pidió activar la prueba.

**No probado:**
- Ofertas reales ni compatibilidad con Uber, DiDi o inDrive. Todo usa datos sintéticos.
- Compras, restauración ni RTDN con Google real: no hay productos, servidor ni app en Play Console.
- La validación en Play Console.
- Un dispositivo físico.

## 5. Google Play, verificado el 30-11-2026

**Se cumplen:**
- Target 36, obligatorio para apps nuevas desde el 31-08-2026.
- Billing 8, válido hasta el 31-08-2027. La 9.1.0 está disponible y su adopción es opcional.
- 16 KB.

**Pendientes en Play Console:**
- Declaración y vídeo de accesibilidad. El vídeo debe mostrar el aviso, el rechazo, cómo volver a mostrarlo, la aceptación, la activación y el uso.
- Declaraciones de servicios en primer plano con vídeo.
- URL de la política de privacidad.
- Data safety.
- 12 testers durante 14 días, si la cuenta es personal.
- Verificación de desarrollador.

**Riesgos que el código no resuelve:**
- **Términos de Uber, DiDi e inDrive:** la política Device and Network Abuse prohíbe usar un servicio violando sus términos. No se han revisado.
- **Aprobación no garantizada:** el uso de accesibilidad y del servicio de captura queda a criterio de la revisión.
- **`ACCESS_FINE_LOCATION`:** Play pedirá justificarlo desde el 27-01-2027.

La captura con MediaProjection **se mantiene**. Su declaración como caso no listado está preparada en [JUSTIFICACION_FGS.md](JUSTIFICACION_FGS.md).

## 6. iPhone: hay que distinguir cuatro capacidades

| Capacidad | En iOS |
| --- | --- |
| Leer el texto o la interfaz de otra app (equivalente a AccessibilityService) | No hay API pública |
| Capturar con consentimiento la pantalla completa, incluidas otras apps | Sí: ReplayKit (extensión de broadcast iniciada por el usuario) y, desde iOS 27, ScreenCaptureKit. Con indicador visible del sistema |
| OCR local de esas capturas o de capturas importadas | Sí, con Vision. Rendimiento y memoria en segundo plano por prototipar |
| Panel flotante interactivo sobre Uber, DiDi o inDrive | No; sustitutos parciales: notificación, Live Activity y PiP (este último con riesgo de revisión) |

Opciones en estudio, **sin decisión tomada**:
- **A.** Cliente SwiftUI sin radar: calculadora, finanzas y OCR de capturas importadas.
- **B.** A más un prototipo de radar por captura consentida, con avisos fuera de la app en lugar de panel.

Combinación de macOS y Xcode por opción: [PUBLICACION_TIENDAS.md](PUBLICACION_TIENDAS.md#iphone--decisión-de-alcance-pendiente).
Resumen: Xcode 26 (Sequoia 15.6+) sirve para subir hasta abril de 2027; desde entonces Apple exige el SDK iOS 27
(Xcode 27, macOS Tahoe 26.6+), que también es el necesario para ScreenCaptureKit.
No se descarta ninguna función solo por falta de un ejemplo oficial; se descartan las que carecen de API pública.

## 7. Datos y decisiones que faltan

1. Titular y tipo de cuenta en Play Console, y verificación de desarrollador.
2. Correo de soporte, URL pública de la política de privacidad y plazo de retención del servidor.
3. Dominio HTTPS y despliegue del servidor (PostgreSQL, credenciales de Play fuera del repositorio y Pub/Sub).
4. Precios para México y Chile, prueba de 7 días y clave de subida.
5. iPhone: opción A o B, Premium en iOS desde la primera versión o no, titular de Apple Developer y cuándo actualizar macOS en la Mac de compilación.

Inventario de configuración externa y pasos de preparación: [PREPARACION_EXTERNA.md](PREPARACION_EXTERNA.md).

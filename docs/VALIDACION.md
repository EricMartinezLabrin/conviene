# Validación y evidencia pendiente

## Integración selectiva con main · 30 de noviembre de 2026

Se combinaron los cambios de publicación de `origin/main` (`1fe189b`) con las funcionalidades locales, sin reemplazar el árbol de trabajo por la versión remota ni crear un commit. Se conservaron el tema de DESIGN.md, el panel plegable de permisos y los botones propios. Se incorporaron consentimiento versionado y revocable, controles de lectura, privacidad, condiciones de suscripción, validación de configuración release y CI. Las pruebas nuevas abren «Revisar» cuando corresponde; la prueba OCR de inDrive concede y restaura su consentimiento.

Los hashes de parsers, modelos, cálculos, seguimiento de ofertas, reconocimiento del efectivo inDrive, tema y `OverlayController` coinciden con la copia local anterior a integrar. Radar conserva el descarte del mapa Uber conectado y la simulación inDrive sin inventar minutos. El consentimiento se añade a las puertas de entrada existentes, sin modificar los adaptadores de plataforma.

Resultados de esta combinación:

- **50 pruebas core, 4 server y 19 app JVM aprobadas**. Servidor probado con Google simulado; sin operaciones persistentes de base de datos.
- **17 pruebas Android aprobadas**, Android 16 en el emulador aislado `emulator-5560`: navegación/diseño, simulación, notificación del radar, contabilidad, OCR DiDi/Uber/inDrive, preferencias, colores, arrastre, doble toque, aceptación/rechazo/retirada del consentimiento y descarte de plataformas deshabilitadas. Registro: `integration-device-tests.log`, `OK (17 tests)`.
- APK debug y APK de pruebas generados; Lint: **0 errores, 22 avisos**. Registro: `integration-sandbox-build.log`, `BUILD SUCCESSFUL`. Se utilizó Gradle offline con las dependencias ya almacenadas.

Al actualizar, se requiere aceptar una vez el aviso desde **Inicio → Permisos y lectura → Revisar → Accesibilidad**; un permiso del sistema previo no equivale a ese consentimiento. La simulación no lo requiere. Siguen pendientes la publicación de la política, configuración y declaraciones reales en Play Console, compras reales y verificación en el teléfono físico. La evidencia histórica de otras ramas que aparece debajo no sustituye estos resultados.

## Evidencia previa de la rama remota

Los resultados siguientes pertenecen a la revisión independiente antes de combinarla con las funciones locales; no son resultados de la integración actual.

## Revisión para publicación — 30 de noviembre de 2026

Mac mini (macOS 15.3.1, arm64), JDK 17.0.20, AGP 8.10.1, SDK 36. Instrumentadas en un emulador **dedicado** `conviene_test`
(Pixel 7, Android 16 / API 36, Google APIs, sin Play Store), seleccionado con `ANDROID_SERIAL=emulator-5580`.
No se usó ningún teléfono físico ni el emulador de otro proyecto. Registros fuera del repositorio.

| Comprobación | Rama del PR #1 (`7f5e99e`) | Esta rama |
| --- | --- | --- |
| Motor (`:core:test`) | 36/36 | 36/36 |
| Servidor (`:server:test`, Google simulado) | 4/4 | 4/4 |
| App JVM (`:app:testDebugUnitTest`) | 8/8 | 12/12 (+4 precios legibles) |
| Android Lint | 0 errores, 34 avisos | 0 errores, 37 avisos |
| Instrumentadas en `conviene_test` | 11/11 | 15/15 |

Las instrumentadas nuevas cubren: plataforma deshabilitada no se analiza ni se guarda (con control positivo al habilitarla),
consentimiento ausente o retirado bloquea la lectura, retirada del consentimiento desde Inicio detiene el radar,
enlace o aviso de política de privacidad en Ajustes y Premium, y simulación funcionando con el consentimiento rechazado.
Todas usan datos sintéticos: **no validan ofertas reales ni compatibilidad con Uber, DiDi o inDrive**.

Páginas de 16 KB: las `.so` de 64 bits incluidas (ML Kit OCR 17.0.0 común, androidx graphics-path, DataStore) tienen
segmentos `LOAD` alineados a `0x4000`; el APK debug pasa `zipalign -c -P 16`. El AAB release declara `PAGE_ALIGNMENT_16K`; los cuatro APK por ABI generados con bundletool 1.18.0 pasan `zipalign -c -P 16` y sus `.so` de 64 bits mantienen `0x4000`. Falta la comprobación en Play Console con el AAB firmado.

Servidor: `docker build -f server/Dockerfile .` correcto (imagen local arm64 de 493 MB, usuario no root uid 10001). Sin variables de entorno se detiene con «Missing environment variable: JDBC_URL». No se ejecutó con base de datos ni credenciales de Google; el despliegue real debe construir para la arquitectura del servidor.

Compras: **no probadas**. No existe app en Play Console, productos, servidor desplegado ni URL de privacidad.
Acceso dev: además de `AccessPolicyTest`, se activó Premium de desarrollo en el APK debug y se instaló encima el APK release (firmado solo para prueba local con la clave debug estándar, conservando datos). Release no mostró el panel de desarrollo y el estado quedó «Pendiente de verificar»; Inicio pidió activar la prueba. Release sin `-PbillingApiUrl` o `-PprivacyPolicyUrl` HTTPS falla en `checkReleaseConfiguration`; el binario de inspección se generó con `-PskipReleaseChecks=true` y no es subible.

### Correcciones tras la revisión independiente — 30 de noviembre de 2026

- **Retirada del consentimiento:** el radar, la captura y el servicio se detienen antes de cualquier operación suspendible;
  después se guarda la retirada. Si el guardado falla, se informa y nada se reinicia. `ScreenReadingWithdrawalTest`
  (4 JVM): orden detener → guardar, fallo de escritura `IOException` informado, operación cancelada que igualmente
  detiene y escritura que no se interrumpe una vez iniciada.
- **Condiciones de suscripción:** se conservan `billingCycleCount` y `recurrenceMode`. Fases finitas («MXN 49.00 cada mes
  durante 3 meses, luego MXN 99.00 cada mes»), indefinidas y de cobro único («Pago único de … por 1 año»), y texto de
  renovación del diálogo derivado de las mismas fases. `PricingTextTest`: 7 JVM, incluidas las anteriores de prueba
  gratuita y plan anual. Los importes son ficticios; no se consultaron productos reales de Play.
- **Validación release:** puerto ausente o entre 1 y 65535, igual que `billingVerificationEndpoint`.
  `checkReleaseConfiguration` rechaza `:0` y `:65536` (también en la URL de privacidad) y acepta `:8443`.
- Resultados: app JVM 19/19, Lint 0 errores (37 avisos), instrumentadas de consentimiento y lectura 6/6 en el emulador
  dedicado. No se repitieron Docker ni 16 KB: estos cambios no afectan a esas comprobaciones.



## Doble toque para cerrar · 30 de noviembre de 2026

El controlador compartido reconoce el doble toque mediante `GestureDetector` en cuadros compactos y en el cuerpo del detalle. Espera la confirmación del toque sencillo antes de abrir el detalle; el arrastre cancela el reconocimiento de toques. Los botones conservan sus acciones. Cerrar descarta la oferta en Radar y retira inmediatamente solo su ventana, manteniendo las otras ofertas y sus límites de captura.

Verificación: APK debug y Android Lint aprobados (`double-tap-build.log`). La prueba instrumentada `DidiOverlayTest` pasó en el emulador aislado Android 16 (`double-tap-device-tests.log`, `OK (1 test)`): apertura por toque sencillo, arrastre y conservación de posición, cierre del detalle por doble toque, cierre de una tarjeta sin abrir detalle, descarte en Radar y conservación de la segunda tarjeta. El gesto usa el controlador común a Uber, DiDi, inDrive y simulación; no se probó en teléfono físico.

## Comprobación realizada el 29 de noviembre de 2026

- Motor: 10 pruebas JVM aprobadas.
- Servidor: 4 pruebas aprobadas con Google simulado, sin base PostgreSQL persistente.
- Android 16, emulador aislado: 3 pruebas aprobadas (navegación, Room y overlay nativo de simulación con expansión/cierre sin compra).
- APK de depuración y distribución ejecutable del servidor generados; Android Lint sin errores.
- Inicio revisado visualmente en el emulador. No se han probado ofertas reales, compras reales ni un despliegue de producción.

Las credenciales y productos externos no están configurados en esta entrega. La URL de facturación del APK queda vacía por defecto. Para pruebas locales, el APK debug ofrece **Premium → Premium de desarrollo**, válido durante 24 horas, sin compra ni servidor. Release ignora ese permiso y exige una suscripción verificada.

## Pruebas automatizadas

### inDrive México: pagos, servicios y evaluación sin duración

Se reproduce la lista de solicitudes de las capturas aportadas. Cada tarjeta se delimita por su etiqueta y tarifa `MXN`; la primera distancia es recogida y la segunda trayecto. Se excluyen las barras de navegación y se evita mezclar métodos, tipos y distancias entre tarjetas. Una cabecera recortada no se completa con el tipo de la siguiente tarjeta. Las filas de moneda/número separadas y los padres accesibles agrupados tienen regresiones específicas. Cartera o un saldo con la pestaña de solicitudes en la navegación no bastan para reconocer una oferta.

| Tarifa | Tipo | Recogida km | Trayecto km | Total km | Pago/km |
| --- | --- | --- | --- | --- | --- |
| $50 | Repartidor | 0.7 | 6.0 | 6.7 | $7.46 |
| $90 | Viaje | 1.9 | 12.3 | 14.2 | $6.34 |
| $78 | Viaje+ | 4.0 | 7.7 | 11.7 | $6.67 |
| $50 | Viaje / SPEI | 4.4 | 4.3 | 8.7 | $5.75 |
| $80 | Viaje / SPEI | 4.8 | 9.8 | 14.6 | $5.48 |

Las preferencias son exclusivas de inDrive y se guardan en la configuración local: pagos efectivo/tarjeta/SPEI y servicios Viaje/Viaje+/Repartidor, inicialmente todos permitidos. No se permiten selecciones vacías con inDrive habilitado. Un pago o tipo identificado fuera de la selección fuerza rojo aunque el pago/km sea alto; se muestran los motivos. Un campo desconocido con filtro activo produce gris, salvo que otro campo ya confirme un rechazo. No se cambia la clasificación de Uber/DiDi por estas preferencias.

El texto de pago se busca en la parte superior de cada tarjeta, sin interpretar direcciones o comentarios como métodos de pago. Para efectivo visual, `InDrivePaymentReader` busca junto a la tarifa el patrón local de billete amarillo con centro y contorno verdes. Exige forma, proporción y colores compatibles; un círculo verde solo o un logo SPEI no se convierte en efectivo. Las etiquetas de evidencia derivadas de píxeles no son nodos de accesibilidad reales ni identificadores verificados de la plataforma. Los cambios del icono pueden producir estado desconocido; no se afirma reconocimiento universal.

Las ofertas de estas capturas conservan tiempos `null`. La evaluación considera el pago/km y la recogida; no inventa velocidades ni calcula pago por hora sin tiempo. Conserva ingreso efectivo, energía, mantenimiento y utilidad estimada. Al confirmar registros se preservan pago/tipo y se permiten tiempos desconocidos para inDrive. El resumen financiero no divide ingresos de viajes sin duración entre los minutos de otros viajes. Las configuraciones y registros antiguos cargan con valores compatibles y sin migración destructiva.

Las 12 pruebas JVM nuevas cubren números, segmentación, ambigüedades, filtros, falta de tiempo, compatibilidad de JSON, seguimiento de tarjetas y contabilidad. Las dos pruebas Android comprueban OCR real sobre tarjetas anónimas con billetes y SPEI, cuadros separados con motivos y sin `/h`, reconocimiento fallido tratado como desconocido y persistencia de los selectores mediante la interfaz. [Captura sintética inspeccionada](images/indrive-preferences.png).

Verificación final: **50 pruebas del motor + 4 de acceso dev + 4 del servidor con Google simulado + 11 instrumentadas aprobadas**. Compilación y Android Lint sin errores (`indrive-final-verified-build.log`); `indrive-all-device-tests.log`: `OK (11 tests)`. No se ejecutaron operaciones de una base de datos persistente.

Queda pendiente comprobar las capturas en vivo y los iconos de la versión instalada en el teléfono físico. No se ha modificado ni desplegado el servidor para esta funcionalidad.

### Mapa sin oferta, fondos del semáforo y diseño nativo

Verificación: **38 pruebas del motor + 4 de acceso dev + 9 instrumentadas aprobadas**. Compilación debug y Android Lint sin errores (`design-refresh-final-build.log`). Android: `design-refresh-device-tests.log`, `OK (9 tests)`. Las funciones de extracción de DiDi no se modificaron; sus regresiones siguen aprobadas.

- La lectura genérica de Uber requiere una acción real y los datos de los tramos. No usa “solicitud” o “exclusivo” por sí solos como prueba de una oferta. Se reproducen incentivos de $6.00, saldo $0.00 y burbujas de ETA del mapa: no generan evaluación ni ventana, incluso con etiquetas de preferencias que contienen “solicitudes”.
- La confirmación de “Estás conectado” sin tarjeta ni acción de oferta invalida la lectura anterior y retira el cuadro, incluso durante su intervalo de estabilidad. No se borra el historial financiero.
- Se añaden los ejemplos de $60.23 (10.9 km / 31 min, $5.53/km y $116.57/h) y $59.38 con Aceptar/Exclusivo (7 km / 20 min, $8.48/km y $178.14/h). La prueba Android reproduce también esos casos mediante ML Kit.
- El fondo completo del overlay es verde, rojo o amarillo, con alfa 230/255 (aproximadamente 90% opaco). El amarillo utiliza texto oscuro; el verde y rojo, crema. Se muestrean píxeles del interior del panel en pruebas instrumentadas, fuera del borde y del texto, para comprobar que el color no está limitado al contorno. Continúan pasando las pruebas de arrastre, conservación de posición y acceso al botón Aceptar.
- La app adapta `DESIGN.md` en un tema compartido de Compose: canvas `#0e100f`, texto `#fffce1`, paneles `#191919`, botones delineados, iconos de navegación y acentos por sección. El gris secundario se eleva para mejorar contraste en tamaños pequeños. La fuente DM Sans es la alternativa indicada en el documento: se incluye su archivo oficial y la licencia SIL OFL, sin consultas de fuentes en tiempo de ejecución.
- Se comprueban navegación, apertura del apartado de permisos y acceso al guardado de configuración. Capturas inspeccionadas: [Inicio](images/design-home.png), [Finanzas](images/design-finances.png), [Auto](images/design-parking.png), [Ajustes](images/design-settings.png), [Premium](images/design-premium.png) y [semáforo amarillo/verde](images/didi-multiple-markers.png).

Los datos de pruebas son ficticios y no contienen direcciones de pasajeros. Falta comprobar la actualización con solicitudes y condiciones de brillo reales en el teléfono físico. No se modificó ni desplegó el servidor.

### UberX México: Radar y solicitud normal — 30 de noviembre de 2026

Las tres capturas aportadas tienen encabezado UberX, tarifa total, un precio informativo por km, dos tramos y el botón “Me interesa”. El adaptador genérico anterior no reconocía ese botón y trataba ambos importes como tarifas alternativas. La nueva rama se ejecuta **solo para Uber / México / UberX**; el parser genérico, las funciones de DiDi y los servicios compartidos se compararon con sus versiones anteriores y permanecen iguales.

| Tarifa | Recogida | Trayecto | Total | Pago/km | Pago/hora |
| --- | --- | --- | --- | --- | --- |
| $53.73 | 5.4 km / 15 min | 4.3 km / 12 min | 9.7 km / 27 min | $5.54 | $119.40 |
| $58.70 | 5.7 km / 14 min | 4.8 km / 14 min | 10.5 km / 28 min | $5.59 | $125.79 |
| $45.50 | 1.6 km / 6 min | 3.4 km / 10 min | 5.0 km / 16 min | $9.10 | $170.63 |

Se verifica la separación de tarifa y ratio incluso en una misma línea, fragmentos accesibles con coordenadas, metros y horas, tarjetas independientes, padres accesibles agrupados, importes ambiguos, pantallas sin acción, datos incompletos y aislamiento respecto a otras plataformas. “Ya lo he visto” por encima de la tarjeta no descarta una oferta todavía accionable. Una sola fila de tramo no se completa usando el ratio informativo de Uber: produce estado desconocido.

La prueba Android adicional dibuja versiones anónimas de las tres tarjetas con fondo blanco y texto negro, pasa las imágenes por ML Kit y Radar, y comprueba que el overlay real muestra veredicto, tarifa, pesos/km, pesos/hora y totales correctos. No contiene direcciones de las capturas del usuario. Las pruebas sintéticas no sustituyen una comprobación en vivo de la captura de Uber en el teléfono físico.

Verificación: **36 pruebas del motor, 4 de acceso dev y 9 instrumentadas aprobadas**; APK debug y Lint sin errores. Incluye regresiones existentes de DiDi y de estabilidad/arrastre. Registro de Android: `uber-native-tests.log`, `OK (9 tests)`. [Captura de Uber con datos ficticios](images/uber-request-overlay.png), inspeccionada visualmente.

### Estabilidad, movimiento y transparencia — 30 de noviembre de 2026

El controlador conserva las ventanas de cada oferta en lugar de retirarlas y crearlas en cada lectura. Una pequeña variación del OCR no desplaza el panel. El arrastre del cuadro compacto conserva la posición para esa oferta, incluso al actualizar la tarifa; tocarlo abre el detalle, que también se arrastra por su título y conserva su posición entre lecturas iguales.

El fondo usa alfa 217/255 (aproximadamente 85% opaco), mientras texto y borde permanecen opacos. Las capturas respetan el intervalo de **Duración del overlay** (12 s por defecto). Un gesto de arrastre bloquea las capturas hasta soltar el cuadro y reinicia el intervalo. Las lecturas accesibles incompletas no borran una evaluación visual durante esa espera; una indicación explícita de viaje no disponible sí la retira, y los cambios de pantalla siguen invalidando las posiciones. La captura de refresco puede ocultarlo brevemente al terminar el intervalo; no se oculta cada segundo.

La prueba instrumentada de overlays verifica: bloqueo de capturas durante el intervalo, conservación del objeto de ventana con lecturas repetidas, tolerancia al pequeño ruido de coordenadas, ocultación/restauración al refrescar, movimiento con gesto real, conservación de la posición al actualizar tarifa, apertura y arrastre del detalle y acceso al botón Aceptar. Captura revisada: [panel semitransparente](images/didi-multiple-markers.png). La prueba de OCR comprueba también que las lecturas vacías transitorias respetan la espera y que el aviso de oferta vencida la interrumpe. Se permite hasta 60 s de inicialización del modelo local en un emulador limpio; los valores reconocidos siguen comprobándose exactamente.

Verificación final: **29 pruebas del motor + 4 de acceso dev + 8 instrumentadas aprobadas** (`overlay-stability-acceptance.log`: `OK (8 tests)`). Compilación debug y Lint sin errores. Estas pruebas utilizan datos ficticios; queda pendiente comprobar fluidez y contraste con DiDi real en el teléfono físico.

### Pago ofrecido, totales y panel ampliado

Verificación de esta actualización: **29 pruebas del motor + 4 de acceso dev + 8 instrumentadas en Android 16 aprobadas**. Compilación debug y Lint sin errores. Las pruebas instrumentadas utilizan ofertas ficticias; no prueban recepción de ofertas reales ni funcionamiento en el teléfono físico.

- Nuevas ofertas: semáforo sobre tarifa ofrecida antes de costos, usando recogida + trayecto. Comisión y costos siguen calculándose por separado como utilidad neta. Las evaluaciones serializadas conservan si el semáforo se calculó con la regla anterior; no se reescriben registros históricos.
- Regresiones numéricas de las capturas aportadas, sin información de pasajeros:

| Tarifa | km totales | min totales | Pago/km | Pago/hora |
| --- | --- | --- | --- | --- |
| $38.69 | 5.9 | 17 | $6.56 | $136.55 |
| $164.04 | 22.0 | 40 | $7.46 | $246.06 |
| $37.89 | 6.0 | 15 | $6.32 | $151.56 |
| $37.89 | 5.9 | 16 | $6.42 | $142.09 |
| $54.19 | 7.9 | 21 | $6.86 | $154.83 |

- Segmentación independiente de Express / Tomar viaje y Pon Tu Precio / Aceptar; el componente de $16.00 de Express no se suma a la tarifa principal. Una tarjeta previa recortada no presta sus tramos a la siguiente. Se descartan tarjetas que indican que otro conductor aceptó el viaje.
- OCR real de ML Kit sobre una imagen sintética con Express y negociación verifica tarifa, ambos tramos, totales y pago por km/hora. Los casos incompletos conservan estado desconocido.
- Panel de hasta 300 dp, métricas en 22 sp y totales en 18 sp, fondo oscuro y borde de color. La prueba visual verifica paneles separados, importes, totales, anchura y acceso al botón Aceptar. Captura inspeccionada: [paneles de prueba](images/didi-multiple-markers.png).
- Las capturas nativas y manuales ocultan brevemente los paneles de Conviene para no perder los datos que quedan debajo. La prueba de overlay verifica ocultación y restauración; la fiabilidad de composición y captura con DiDi real sigue pendiente en hardware. Puede observarse un breve parpadeo durante esa captura.

Para validar en el teléfono: actualizar el APK, revisar mínimos por km/hora en Ajustes (ahora comparan pago ofrecido), iniciar radar y comprobar una oferta contra sus dos tramos. Un servicio activo o una prueba sintética aprobada no sustituye esa comprobación.

### Captura visual desde accesibilidad

Tras inspeccionar la versión instalada de Ruta Rentable y verificar su llamada a la API pública de Android, Conviene incorpora `AccessibilityService.takeScreenshot` en Android 11 o superior, con la capacidad de capturas declarada y consentimiento de accesibilidad. Se mantiene MediaProjection como alternativa. El lector considera ventanas enfocadas de sistema además de ventanas de aplicación, porque DiDi muestra ofertas en ventanas emergentes.

Ambos orígenes usan `ScreenOcr`: reconocimiento local de ML Kit, exclusión de nuestros overlays y descarte de imágenes si cambia la pantalla antes de terminar. Inicio muestra el estado de lectura y el número de líneas reconocidas, sin registrar el texto de pasajeros en logs.

Verificación final: **24 pruebas del motor + 4 de acceso dev + 7 instrumentadas en Android 16 aprobadas**. Las dos nuevas pruebas comprueban que Android reconoce la capacidad del servicio instalado y que ML Kit lee una imagen anónima con dos tarjetas, pasando por OCR, parser y evaluación. La prueba de arranque espera ahora a que el botón esté habilitado en la interfaz después de guardar la configuración. Compilación debug y Lint correctos.

No se ha confirmado aún una captura nativa de una nueva oferta en el teléfono físico con este APK. Después de actualizar hay que desactivar y reactivar **Conviene: lectura de ofertas** para cargar la nueva capacidad, comprobar **Captura por accesibilidad habilitada** y arrancar el radar. El indicador de servicio creado por sí solo no prueba que se estén leyendo imágenes: debe comprobarse el campo **Lectura** y una evaluación real.

### DiDi México: capturas de ofertas aportadas por el usuario

Se añadieron también las vistas **Pon Tu Precio** y **Centro de viajes**:

- Se evalúa el importe asociado a `Aceptar $…`, aunque el encabezado muestre otro importe. Los botones de contraoferta no se toman como tarifa.
- En el Centro de viajes se segmenta por tarjeta y se evalúa cada oferta por separado. Si el botón de una tarjeta inferior queda fuera de pantalla, solo se usa la tarifa principal visible de esa misma tarjeta, antes de sus tramos. Si Aceptar es visible pero su importe no puede leerse, no se sustituye por una contraoferta.
- Se conservan las coordenadas reales de accesibilidad/OCR para colocar un marcador por tarjeta, con su tarifa y resultado. Sin coordenadas fiables no se inventa una posición para una lista.
- Los marcadores se retiran al cambiar o desplazar la pantalla; los resultados OCR de una pantalla anterior se descartan. Las coordenadas son temporales, no forman parte de los registros financieros.
- Los clics de aceptación se relacionan con una sola tarjeta mediante posición y tarifa. No se registra como pendiente la última oferta arbitrariamente.
- El control de Inicio ahora usa un botón circular **▶ Iniciar radar / ■ Detener radar**, con etiquetas de accesibilidad.

Las transcripciones nuevas verifican la oferta de $76.90 con alternativas $82.90/$85.90/$88.90, y las dos tarjetas de $72.55 y $76.90 del Centro de viajes. No se guardan direcciones de pasajeros en las pruebas. La prueba visual de Android usa una reproducción anónima de tarjetas, no acciones en la cuenta real del conductor.

Resultado de esta revisión: **24 pruebas del motor + 4 del acceso dev + 5 instrumentadas en Android 16 aprobadas**, compilación debug y Lint sin errores. Las pruebas cubren selección de tarifa, separación de tarjetas, coordenadas, conservación de identidades al reordenar, aceptación de la tarjeta correcta, botón Play/Stop y retirada de marcadores. La última prueba visual se verificó también por separado tras corregir su pantalla de reproducción. Sigue pendiente repetir la lectura de una solicitud real en DiDi después de actualizar el APK y autorizar OCR.

![Marcadores independientes en una reproducción de prueba](images/didi-multiple-markers.png)

La imagen utiliza costos fijos de pruebas; sus veredictos no representan necesariamente la configuración del conductor.

Se agregaron 7 pruebas de regresión con transcripciones numéricas y etiquetas de dos capturas reales, sin guardar direcciones de pasajeros:

- Tarifa $51.50; desglose $10.30 de tarifa Más Rápido; recogida 1.7 km/7 min y trayecto 4.4 km/13 min. Total 6.1 km/20 min.
- Tarifa $36.02; desglose $13.52 de tarifa base dinámica; recogida 3.6 km/12 min y trayecto 3 km/9 min. Total 6.6 km/21 min.

En este formato reconocido de DiDi México, el importe secundario es un desglose de la tarifa principal, no un ingreso adicional. La asignación por orden de los dos tramos solo se utiliza para esta tarjeta identificada. Otras plataformas conservan sus reglas. Con un solo tramo no se inventa el otro; con importes adicionales ambiguos no se elige el mayor.

Se prueban además campos OCR separados, texto agrupado, metros/horas, ofertas incompletas y pantallas sin Aceptar. Las actualizaciones continuas del mapa ya no reinician el temporizador de lectura en cada evento. Inicio indica si se leyó por accesibilidad, por OCR o no se encontró una oferta legible, sin almacenar texto de pantalla.

No se ha repetido una solicitud en vivo después de esta corrección ni se dispone del árbol de accesibilidad de estas capturas. Para usar OCR hay que autorizar explícitamente una sesión desde Inicio; que el radar esté activo no significa que la captura esté autorizada.

### Regresión: radar y notificación

La activación se confirma ahora dentro del servicio, después de validar configuración, acceso y permisos. La notificación sigue el estado del radar y se retira al detenerse. El cierre conserva el motivo de parada; una simulación no apaga un detector que ya estaba activo.

Verificado en emulador aislado Android 16: **4 pruebas instrumentadas aprobadas**, incluida activación → simulación manteniendo el radar → parada por accesibilidad → retirada de notificación y servicio → conservación del motivo → nuevo inicio. También pasaron las 4 pruebas JVM del acceso dev, la compilación debug y Android Lint. Esta comprobación no equivale a una prueba en BlueStacks ni con ofertas reales.

```powershell
.\gradlew.bat :core:test :server:test :app:assembleDebug :app:lintDebug
```

Con un emulador o teléfono de pruebas conectado:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

La prueba de overlay concede ese permiso mediante las herramientas del emulador y guarda una configuración sintética. Ejecútala en un dispositivo de pruebas, no en un teléfono con datos de trabajo.

Core verifica cálculo, mínimos AND, comisión, energía eléctrica, recogida larga, valores ausentes, configuración inválida, semáforo, separación de caja y utilidad, sesiones de ofertas, formatos MXN/CLP y expiración local. Las muestras son **sintéticas**, no capturas comprobadas de las plataformas.

Servidor verifica estados de Google (incluido cancelado aún vigente), expiración, producto incorrecto, autenticación de notificaciones, límite de solicitudes y contrato de compra con Google simulado. Las pruebas no necesitan credenciales ni ejecutan migraciones PostgreSQL.

## Recorrido manual de Android

Prueba al menos Android 8, 14 y 16; agrega un teléfono Xiaomi/HyperOS o equivalente antes de declarar estabilidad de jornadas largas.

1. Instala el APK, abre Ajustes y verifica errores para rendimiento cero, costos negativos, verdes inferiores a amarillos y comisión fuera de 0–100%.
2. Configura MXN, luego CLP. Verifica unidades y que DiDi no se ofrece para Chile. Los reportes deben filtrar la moneda del país activo.
3. Niega overlay: simular debe explicar el permiso faltante. Concédelo, simula y comprueba arrastre, detalle, cierre, posición restaurada y autoocultamiento.
4. Comprueba que simular no crea ofertas financieras, viajes o gastos.
5. Inicia sin suscripción: el radar debe permanecer detenido y explicar el acceso requerido.
6. Con licencia tester, activa prueba y luego radar. Revoca accesibilidad y overlay por separado; la detección debe detenerse, sin ventanas abandonadas.
7. Inicia OCR, acepta el diálogo del sistema y detén desde la notificación. Otra sesión debe pedir autorización nueva. No debe reiniciarse tras reiniciar el teléfono.
8. Gira el teléfono y vuelve a iniciar captura si la sesión dejó de ser válida. Prueba teclado, pantalla bloqueada, cambiar de app y cerrar el proceso. Solo se analizan paquetes habilitados.
9. Registra un viaje completado con ingreso 100 y costos estimados 30, y un gasto de combustible 20: utilidad estimada 70; caja 80. No 50.
10. Cambia costos y verifica que el viaje anterior conserva su instantánea. Edita ingreso y estado, elimina con confirmación y consulta rangos personalizados, incluido un turno que cruza medianoche.
11. Guarda estacionamiento con ubicación aproximada y precisa; niega permiso y apaga ubicación. Verifica mensajes y que el mapa externo abra el punto guardado.
12. Sin red, conserva acceso solo dentro de 24 h y vigencia confirmada. Después, consulta sigue disponible y nuevos registros/análisis quedan bloqueados. Comprueba compra pendiente, cancelación, restauración y expiración usando herramientas de prueba de Google Play.

## Muestras necesarias para compatibilidad real

| País | Plataforma | Estado inicial |
|---|---|---|
| México | Uber | Pendiente de muestras y dispositivo |
| México | DiDi | Dos capturas y regresión del parser; pendiente confirmar lectura en vivo y nodos reales |
| México | inDrive | Pendiente de muestras y dispositivo |
| Chile | Uber | Pendiente de muestras y dispositivo |
| Chile | inDrive | Pendiente de muestras y dispositivo |

Para cada combinación registra versión de la plataforma, versión Android, país e idioma. Aporta capturas anonimizadas y, si es posible, nodos de accesibilidad con texto, descripción, viewId y posiciones. No incluyas datos de pasajeros.

Cubre dos segmentos, datos de recogida ausentes, metros, horas, importes con separadores, bonos, varios importes, oferta cambiada, oferta idéntica nueva, rechazo/expiración y pantallas de saldo/chat que no sean ofertas. Debe quedar claro cuál es la tarifa, qué distancia es recogida y qué tiempo corresponde al trayecto.

Los adaptadores solo atribuyen segmentos cuando las etiquetas permiten hacerlo; un formato no reconocido no debe producir una recomendación falsa. Tras obtener muestras se ajustan las reglas del adaptador responsable y se agregan fixtures anonimizados de regresión. No se valida una plataforma solo porque el paquete esté incluido.

## Criterio de cierre externo

### Registro automático del turno y cierre en efectivo de DiDi

**Iniciar turno** conserva el inicio del radar existente. Con sesión, acceso y consentimiento de lectura vigentes, un toque explícito en aceptar guarda una sola copia del viaje, vinculada al turno. Un clic tardío exige volver a verificar la misma oferta en el árbol actual. Si Android omite el evento del toque, una pantalla de recogida, espera o PIN de DiDi puede confirmar una única oferta observada en los últimos 30 segundos. La desaparición de una oferta por sí sola nunca crea un viaje.

Los controles de rechazo retiran el aviso correspondiente. Una oferta retirada, la salida de su pantalla, la aceptación de otro viaje y el vencimiento retiran los avisos del teléfono y del auto mediante el observador existente. Releer una oferta rechazada no debe restaurar el aviso ni guardarla como aceptada.

El cierre automático reconoce el flujo de efectivo: **Recibir efectivo → Recibir del pasajero / Tus ganancias → Confirmar el monto recibido → Calificación**. La secuencia y el importe de efectivo sirven para verificar el cierre, pero el importe de la cuenta es siempre la oferta aceptada. Por ejemplo, una oferta de $76.90 se guarda y se contabiliza por $76.90 aunque el cobro indique $84.00 y «Tus ganancias» muestre $55.80. La lectura de «Tus ganancias» no es requisito para registrar ese importe. Los kilómetros permanecen como datos de la oferta y no se inventa una hora real de inicio al ver una ruta a mitad del viaje.

Para tarjeta se reconoce **Pago con tarjeta / Finalizar viaje → Calificación**, conservando el mismo flujo inicial de recogida, espera y PIN. El botón visible no termina el registro por sí solo; la calificación posterior confirma el cierre. El viaje automático único se guarda como completado, con `finishedAt` y el importe ofrecido antes de aceptar. No queda pendiente de ingresar otro monto. Un mensaje de navegación como «OK, viaje cancelado», sin la secuencia anterior, no confirma ni cancela automáticamente un viaje.

El repositorio guarda el importe ofrecido desde la aceptación automática y lo conserva durante los cambios de estado. Los viajes pendientes/en curso no suman al ingreso de Finanzas hasta completarse. La lista, el editor y los reportes usan `recordedIncome`: para viajes automáticos, siempre es la oferta original, incluso al leer registros de versiones anteriores con otro importe final o sin importe. El editor conserva la procedencia automática y muestra el importe ofrecido como dato fijo. Los registros manuales conservan su tratamiento previo.

La evidencia mínima de cobro/cierre se conserva en el JSON local del viaje para tolerar un reinicio; no requiere migrar tablas ni guarda nombres, PIN, direcciones o imágenes de pasajeros. Los pendientes guardados manualmente no se incorporan automáticamente al cierre. Si hay varios candidatos, la cuenta o los permisos cambian, el importe de confirmación de efectivo es distinto o la prueba de cierre vence, queda pendiente de revisión manual. Completar un registro sigue requiriendo un importe positivo; no hay excepción de importe desconocido para tarjeta.

Las pruebas `DidiTripLifecycleTest`, `OfferAcceptanceTrackerTest` y `AutomaticTripRecordingTest` usan textos y pantallas sintéticas anónimas, Room aislado y OCR local. Debe distinguirse esa evidencia de detectar y cerrar un viaje real en la versión instalada de DiDi.

Solo marcar una combinación compatible tras: fixtures reales que pasan, ofertas repetidas y pantallas negativas sin falsos positivos, overlay que no bloquea botones de la plataforma y prueba en un teléfono con la versión indicada. Documenta por separado resultados de compilación, simulación, Google Play y dispositivo real.

## Avisos del teléfono y Android Auto (1.0.5)

Los avisos de ofertas usan siempre el canal `offer_phone_quiet_v2` con importancia baja y prioridad baja en el teléfono, incluso durante una simulación y sin Android Auto conectado. El canal es nuevo para no reutilizar la configuración de los canales anteriores. Los resultados de las acciones también usan este canal. Los sonidos del semáforo pertenecen al servicio del radar y conservan su ajuste independiente.

La importancia alta para el auto permanece en `CarAppExtender`, junto con el mensaje, las cuatro métricas principales y las acciones de leer/responder. La política del teléfono no depende de la detección asíncrona de conexión al auto. `OfferPresentationTest` cubre ofertas reales y simuladas, canal/prioridad del teléfono, importancia del auto, acciones, actualizaciones sin duplicados y retirada del aviso. Son ofertas sintéticas; la presentación final en el teléfono del conductor y en el equipo Android Auto requiere validación física.

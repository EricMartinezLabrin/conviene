# Conviene

APK de venta directa y avisos de actualización: [compilación, firma y publicación](docs/APK_DISTRIBUCION_DIRECTA.md). La variante `direct` no es depurable, no habilita acceso de desarrollo y verifica los días concedidos desde el administrador.

## Landing pública

La landing comercial en Astro está en [`landing/`](landing/README.md), separada del panel administrativo. Incluye descarga configurable de Google Play/APK, planes que conducen a la compra dentro de la app, imágenes propias, capturas de producto y Google Analytics/Meta Pixel con consentimiento independiente. Consulta su README para ejecutar, configurar las rutas finales y desplegar en Dokploy. Sin URLs configuradas muestra el lanzamiento pendiente.

## Evolución: planificación y mercado

Para el backend local, copia `.env.example` como `.env` en la raíz y configura PostgreSQL/Clerk; `:server:run` lo carga automáticamente. `BILLING_ENABLED=false` permite probar estadísticas sin Google Play y devuelve 503 en las rutas de compras. Instrucciones paso a paso en [DESPLIEGUE_MERCADO.md](docs/DESPLIEGUE_MERCADO.md#3-backend).

La app incorpora cuenta Clerk, configuración financiera guiada de cuatro pasos, mínimos manuales, recomendaciones opcionales y temas claro/oscuro. El mercado recopila únicamente datos numéricos con consentimiento separado, inicialmente desactivado. Backend Ktor/PostgreSQL con Flyway, agregaciones y retención; panel React/Vite en `admin/` para estadísticas, tendencias, referencias, regiones, calidad y auditoría.

Consulta [arquitectura, fórmulas y diccionario](docs/MERCADO.md), [configuración y pruebas](docs/DESPLIEGUE_MERCADO.md), [OpenAPI](docs/openapi-market.json) e [informe de validación](docs/EVOLUCION_IMPLEMENTACION.md). Las claves Clerk y el despliegue deben configurarse por entorno; un APK sin clave muestra configuración pendiente. El panel también registra cobros externos, regalos de días y equipos comerciales con superadmin, líderes de país y vendedores: [contrato y puesta en marcha comercial](docs/CONTRATO_ADMIN.md). Google Play conserva su verificación independiente.

Al actualizar desde una versión sin consentimiento de lectura, abre **Inicio → Permisos y lectura → Revisar → Accesibilidad**, lee el aviso y acepta para habilitar el análisis. El permiso de Android existente no sustituye esta aceptación. Puedes retirarla desde Inicio; se detienen el radar y la captura. La simulación sigue disponible sin aceptar la lectura.

Doble toque sobre una tarjeta flotante para cerrarla (Uber, DiDi, inDrive y simulación). Solo se descarta esa oferta hasta que cambie o desaparezca. Un toque sencillo en el cuadro compacto abre el detalle; arrastrar el cuadro o el cuerpo del detalle permite moverlo. Los botones del detalle conservan sus acciones.

Aplicación Android nativa en Kotlin para evaluar ofertas de movilidad, registrar viajes y gastos y consultar dos perspectivas financieras: utilidad estimada y resultado de caja. Marca propia, sin afiliación a Uber, DiDi, inDrive ni Ruta Rentable.

El semáforo de nuevas ofertas compara el **pago ofrecido antes de costos** con los mínimos por km y por hora. Ambos cálculos incluyen recogida y trayecto: tarifa / km totales y tarifa × 60 / minutos totales. La utilidad neta se muestra aparte y conserva comisiones, energía y mantenimiento. Los semáforos históricos no se recalculan; los anteriores sobre utilidad se identifican en el historial.

El panel ampliado muestra veredicto, tarifa, pesos/km, pesos/hora, km y minutos totales. Cada oferta visible tiene su propio panel. Durante la captura se ocultan brevemente los paneles para leer los datos que cubren. DiDi México reconoce también las tarjetas Express con “Tomar viaje” y descarta tarjetas que indican que otro conductor aceptó. La compatibilidad con nuevas versiones de DiDi requiere validación real.

Los paneles conservan la misma ventana al actualizarse y toleran pequeñas variaciones de coordenadas del OCR. Se pueden arrastrar desde cualquier parte del cuadro compacto, o desde el título del detalle; una actualización de la misma oferta conserva la posición elegida. El fondo completo indica el resultado: verde, amarillo o rojo, con 10% de transparencia; el amarillo usa texto oscuro. Para evitar el parpadeo continuo, las capturas que necesitan ocultar el panel esperan la **Duración del overlay** configurada (12 segundos por defecto, de 3 a 60). Moverlo reinicia esa espera. Esto espacia la actualización visual; los cambios de pantalla y los avisos accesibles de oferta no disponible siguen retirando la evaluación. Al refrescar puede verse una ocultación breve, pero no se repite cada segundo.

Uber no trata los incentivos y tiempos estimados del mapa conectado como ofertas. La lectura genérica exige una acción de oferta y datos identificables de recogida y trayecto; las tarjetas UberX conservan su adaptador específico. Una confirmación del mapa “Estás conectado”, sin tarjeta ni acción de oferta, retira una evaluación anterior incluso durante el intervalo de estabilidad.

La interfaz nativa adapta [DESIGN.md](DESIGN.md): fondo casi negro, texto crema, controles delineados, acentos por sección y fuente DM Sans incluida en el APK (licencia SIL OFL en `app/src/main/res/raw/dm_sans_license.txt`). No descarga fuentes durante el uso. [Inicio](docs/images/design-home.png), [Finanzas](docs/images/design-finances.png), [Auto](docs/images/design-parking.png), [Ajustes](docs/images/design-settings.png) y [Premium](docs/images/design-premium.png) tienen capturas de validación en el emulador.

## Estado y límites

Contrato propuesto para usuarios, suscripciones y activaciones manuales: [CONTRATO_ADMIN.md](docs/CONTRATO_ADMIN.md). Las rutas nuevas de mercado y su panel sí están implementadas y se describen en [MERCADO.md](docs/MERCADO.md).

- Mercado configurado: México (Uber, DiDi, inDrive) y Chile (Uber, inDrive).
- Los adaptadores son conservadores y **experimentales**. DiDi México, UberX México e inDrive México tienen regresiones basadas en capturas aportadas, pero aún falta confirmar la lectura en vivo con el APK actualizado y obtener sus nodos de accesibilidad. Para las demás combinaciones faltan muestras reales. Datos no identificados se muestran como incompletos; no se inventan distancias ni ingresos.
- UberX México: lectura específica del Radar de solicitud de viaje y las tarjetas normales con **Me interesa** o **Aceptar**. Se usa la tarifa total; el importe informativo `$/km est.` no es otro ingreso. Los dos tramos en pantalla se interpretan como recogida y trayecto, en ese orden. La implementación y los servicios de DiDi se conservan sin cambios.
- inDrive México: tarjetas independientes con tarifa `MXN`, dos distancias y etiquetas **Viaje**, **Viaje+** o **Repartidor**. En **Ajustes → inDrive · Tus preferencias** se eligen pagos aceptados (efectivo, tarjeta, SPEI) y servicios. Un incumplimiento confirmado produce **No conviene** con su motivo; un dato desconocido requerido por un filtro produce estado gris. Todas las opciones están permitidas inicialmente; Viaje y Viaje+ se seleccionan por separado. El icono de efectivo se reconoce localmente por su forma y colores junto a la tarifa; no se asume efectivo por ausencia de SPEI. Si está tapado o cambia, puede quedar desconocido.
- Como inDrive no muestra tiempo en estas tarjetas, se evalúa por **pago ofrecido / km totales**, incluyendo recogida y trayecto y conservando la regla de recogida máxima para verde. No se inventan minutos ni pesos/hora, ni se aplican mínimos por hora a una oferta sin duración. Los costos estimados siguen calculándose. Si solo está habilitado inDrive, los mínimos por hora pueden quedar en cero. En Finanzas no se calcula un promedio por hora si faltan duraciones; al confirmar un viaje inDrive pueden dejarse sus tiempos sin completar.
- La simulación permite probar el overlay sin suscripción y no guarda movimientos financieros.
- Los análisis reales y nuevos registros requieren acceso verificado. En APK **debug**, **Premium → Premium de desarrollo** permite activar acceso local durante 24 horas para probar sin servidor ni Google Play. Se puede desactivar y renovar; release ignora ese permiso aunque quede almacenado.
- El servidor no está desplegado y los productos de Google Play deben configurarse. Sin ello no hay prueba ni compras reales.
- Las pantallas capturadas se procesan en memoria. No se almacenan imágenes, texto de pantalla, tokens de compra ni ubicaciones en logs.

## Compilar en Windows

Instala Android Studio, SDK Android 36, Build Tools y JDK 17. Android Studio también puede usar su JBR 21 para ejecutar Gradle; los módulos JVM necesitan un JDK 17 instalado y detectable por Gradle.

1. Abre esta carpeta en Android Studio y permite la sincronización.
2. En `local.properties`, configura tu SDK; por ejemplo:

   ```properties
   sdk.dir=C\:/Users/USER/AppData/Local/Android/Sdk
   ```

3. Desde PowerShell, con `JAVA_HOME` apuntando al JDK correspondiente:

   ```powershell
   .\gradlew.bat :core:test :server:test :app:assembleDebug
   ```

4. APK: `app/build/outputs/apk/debug/app-debug.apk`.
5. Para conectar un servidor real:

   ```powershell
   .\gradlew.bat :app:assembleDebug -PbillingApiUrl=https://tu-api.example.com
   ```

La URL vacía por defecto mantiene la app cerrada a compras no verificadas. Nunca pongas credenciales de Google en Gradle, el APK o el repositorio. No hay firma de publicación incluida.

## Uso inicial

1. En **Ajustes**, elige país, vehículo y energía; introduce precio, rendimiento, mantenimiento, meta y umbrales. Los valores económicos no tienen predeterminados inventados.
2. Configura comisión por plataforma; deja 0 si el importe mostrado ya es lo que recibe el conductor.
3. En **Inicio**, concede overlay y prueba **Simular oferta**. Arrastra la cabecera de la tarjeta para guardar su posición; abre Detalle para ver costos.
4. Para ofertas reales, activa accesibilidad y una prueba o suscripción desde **Premium** (o acceso de desarrollo en debug). Pulsa **▶ Iniciar radar**; el botón cambia a **■ Detener radar** cuando el servicio confirma el arranque. En Android 11 o superior, el servicio autorizado puede tomar capturas automáticamente cuando una plataforma habilitada está en primer plano y analizarlas localmente. Tras actualizar desde una versión anterior, desactiva y reactiva la accesibilidad de Conviene para conceder esa capacidad y comprueba **Captura por accesibilidad habilitada**. En Android 8–10, o si esa vía falla, pulsa **Autorizar sesión OCR** y acepta la captura manual de pantalla completa. La alternativa manual requiere autorización del sistema en cada sesión.
5. Guarda una oferta como pendiente y confirma estado e ingreso final desde **Finanzas → Viajes**. El importe final es el recibido después de comisiones, excluyendo reembolsos de peajes.
6. Registra combustible y otros pagos en Gastos. Las propinas o bonos que ya estén incluidos en un viaje no deben registrarse otra vez como adicionales.
7. En **Auto**, concede ubicación solo durante el uso y guarda manualmente dónde estacionaste. La navegación se abre en una app de mapas instalada.

Accesibilidad no pulsa botones ni acepta/rechaza viajes. Un clic detectado solo puede sugerir un registro pendiente. Su desaparición no prueba rechazo ni finalización. El radar no se reinicia automáticamente al arrancar el teléfono. La sincronización estadística consentida puede reanudarse con WorkManager.

En las tarjetas **Pon Tu Precio** de DiDi México se utiliza el precio de **Aceptar**, no los importes de contraoferta. En **Centro de viajes**, cada tarjeta visible tiene su evaluación y un marcador a su altura. Al tocar un marcador se abre el detalle de esa oferta. Al desplazar la lista se retiran los marcadores anteriores y se colocan de nuevo con las coordenadas actualizadas; no se guarda el contenido de pantalla ni sus posiciones.

## Reglas

- Distancia y tiempo de evaluación incluyen recogida más trayecto; ausencia no significa cero.
- Ingreso efectivo = oferta × (1 − comisión configurada).
- Energía = kilómetros / rendimiento × precio de litro o kWh.
- Mantenimiento estimado = kilómetros × costo por km.
- Utilidad estimada de oferta = ingreso efectivo − energía − mantenimiento.
- Verde exige ambos mínimos verdes y recogida dentro del máximo. Amarillo exige ambos mínimos amarillos. Rojo no cumple ambos; datos incompletos producen estado desconocido.
- Las ofertas y viajes conservan una instantánea de configuración. Los cambios de costos no recalculan el pasado.
- Solo viajes completados y confirmados producen ingresos en reportes.
- **Utilidad estimada:** ingresos finales + adicionales − costos estimados.
- **Resultado de caja:** ingresos finales + adicionales − gastos registrados. Nunca se descuentan además los costos estimados en esta cifra.
- Los promedios se calculan dividiendo totales, no promediando ratios. Los reportes no mezclan monedas y usan la fecha local del teléfono.
- MXN se presenta con dos decimales, CLP sin decimales; cálculos monetarios con `BigDecimal`, redondeo `HALF_UP` al mostrar.

## Arquitectura

- `core`: modelos serializables, reglas financieras, política local de acceso, parsers y seguimiento de sesiones de oferta. Sin Android, para probar sus invariantes en JVM.
- `app`: Compose y navegación, Hilt, Room para registros versionados en JSON, DataStore para preferencias, servicio de accesibilidad, overlay nativo de WindowManager, MediaProjection + ML Kit local y Google Play Billing.
- `server`: Ktor, PostgreSQL y validación oficial de compras. Solo guarda hash SHA-256 del token, producto, estado y vigencias. Google es la autoridad; las notificaciones solo disparan una nueva consulta.

El esquema Room se exporta a `app/schemas`. No se usa migración destructiva. Para cambiar el esquema en futuras versiones debe agregarse una migración; para modificar el formato JSON deben mantenerse campos compatibles o migrarse explícitamente.

Sin sincronización de finanzas, cuentas propias, cámara o GPS continuo. El respaldo automático Android está desactivado para no copiar información local sin un flujo de respaldo explícito.

## Documentación operativa

- [Diagnóstico y pendientes para Google Play y App Store](docs/PUBLICACION_TIENDAS.md).
- [Borrador de política de privacidad e inventario de datos](docs/PRIVACIDAD_BORRADOR.md).
- [Justificación de servicios en primer plano para Play Console](docs/JUSTIFICACION_FGS.md).
- [Informe de revisión del 30-11-2026](docs/INFORME_REVISION_2026-11-30.md).
- [Inventario y preparación de Play Console, servidor y dominio](docs/PREPARACION_EXTERNA.md).
- [Google Play y despliegue](docs/PRODUCCION.md).
- [Pruebas en dispositivos y muestras pendientes](docs/VALIDACION.md).
- [Inspección de Ruta Rentable y captura por accesibilidad](docs/ANALISIS_RUTA_RENTABLE.md).

Las pruebas de JVM y una compilación no acreditan compatibilidad real con plataformas, compras, fabricantes o revisión de Google Play.

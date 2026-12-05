# Mercado, cuentas y planificación financiera

## Recepción y muestras insuficientes

En el administrador, **Mercado → Ofertas recibidas en el servidor** muestra conteos de ofertas conservadas de los últimos siete días UTC, incluido el día actual. Es independiente de los filtros de referencias y conserva las categorías `UNKNOWN`; no publica tarifas ni identifica cuentas. `GET /v1/admin/market/receipts` usa la misma autorización que la salud operativa: administradores y lectores globales existentes; el personal comercial con alcance por país no obtiene acceso global por esta ruta. Devuelve `from`, `until`, `groups` y `truncated`; cada grupo contiene `country`, `platform`, `regionId`, `serviceType`, `fareBasis`, `offers` y `latestAt`. Se limita a los 500 grupos con más ofertas, indicando si el total es parcial.

Las ofertas con base de tarifa desconocida no se mezclan con pagos confirmados. Configurar la base de tarifa en Android afecta próximos envíos, sin reclasificar el historial del servidor. La tendencia incluye hoy (parcial) y los seis días UTC anteriores. Las respuestas sin muestra suficiente conservan los conteos comparables y las exclusiones, sin publicar medianas ni reducir los requisitos de diversidad. Los conteos de recepción y de una consulta pueden diferir por plataforma, servicio, base de tarifa, periodo, muestreo y disponibilidad de distancia/tiempo.

Este cambio requiere desplegar servidor y administrador; no requiere migraciones ni modificar datos existentes. Desplegar primero el servidor mantiene compatibilidad con el administrador anterior. Para revertir, restaurar primero el administrador anterior y luego el servidor anterior.

## Arquitectura y límites de confianza

```mermaid
flowchart LR
  Clerk[Clerk: cuenta y sesión] --> Android[Android / identidad local cifrada]
  Radar[Radar existente / OCR local] --> Ledger[Room: historial privado por cuenta]
  Ledger --> Consent{Consentimiento estadístico}
  Consent --> Queue[Room: cola numérica acotada]
  Queue --> Worker[WorkManager / HTTPS / JWT vigente]
  Worker --> API[Ktor / validación / cuotas]
  API --> Raw[PostgreSQL / ofertas particionadas]
  Raw --> Jobs[Tareas coordinadas / advisory locks]
  Jobs --> Aggregate[Hora / día / mes]
  Aggregate --> Semantic[Consultas analíticas tipadas]
  Semantic --> Android
  Semantic --> Admin[React / Clerk / roles del servidor]
```

El radar, los adaptadores de plataformas y los gestos existentes se reutilizan. La cola no inicia otro OCR. Un error de sincronización no impide analizar ofertas. Las compras conservan su verificación independiente con Google Play; una cuenta Clerk no concede Premium.

El primer ingreso requiere conexión. Después, la identidad local protegida con Android Keystore permite funciones locales sin conexión. El acceso a la API siempre requiere un token nuevo de Clerk. Cerrar sesión o detectar revocación detiene radar/captura y cancela sincronización; los registros se conservan para su propietario. La ausencia temporal de red no revoca la identidad. Se confirma expresamente la importación de registros anteriores; las cuentas posteriores quedan aisladas. Una reinstalación pierde los datos locales: no hay respaldo financiero en el servidor.

## Cálculos y control del conductor

Actualización de configuración: la app ya no pregunta ni estima kilómetros de jornada. La guía muestra costo de energía/km, costo variable/km y meta neta diaria dividida entre las horas elegidas. No convierte esa meta en una tarifa de oferta ni calcula mínimos automáticos, costos totales o alternativas de jornada a partir de una distancia supuesta. Los cuatro mínimos del semáforo se mantienen bajo control del conductor; los kilómetros guardados por versiones anteriores no intervienen en esta guía. Las fórmulas con `K` y los métodos de proyección siguientes se conservan como referencia del modelo anterior, no como comportamiento del asistente actual.

`C = precio / rendimiento + mantenimientoKm + otrosKm`.
`CD = K*C + fijosDiarios`.
`FV = (metaNeta + CD)/(1-comisión)`.
`FA = (metaNeta*0.80 + CD)/(1-comisión)`.
Verde: `FV/K`, `FV/H`. Amarillo: `FA/K`, `FA/H`.

Con 10 km/l, $24/l, 120 km, 6 h y meta $800: combustible $2.40/km, costos $288, facturación verde $1,088 y amarilla $928; umbrales $9.07/km, $181.33/h, $7.73/km y $154.67/h. Se usa `BigDecimal`; redondeo monetario al mostrar. Si la oferta ya es pago al conductor no se descuenta nuevamente comisión. Base desconocida conserva la regla anterior para evaluar, pero no se mezcla con bases verificadas en el mercado.

La configuración guiada separa vehículo, gastos, metas y semáforos. Guarda borrador y permite retroceder. Los mínimos manuales funcionan sin recomendaciones; se puede rechazar, aplicar cada valor, aplicar todos, restaurar valores guardados o recuperar la configuración previa. Guardar exige confirmación. Los veredictos históricos no se recalculan. Los ajustes avanzados conservan las demás opciones.

Las advertencias comparan indicadores equivalentes, mostrando fuente, confianza y diferencia. Un valor provisional no respalda advertencias. Un objetivo superior al mercado sigue siendo válido. Para alternativas de jornada se exige una referencia de **jornada completa**, o una simulación explícita del conductor: $150/h, 20 km/h y $2.40/km producen $102 netos/h, $612 en 6 h y aproximadamente 7 h 51 min para $800. Un margen no positivo no produce horas ficticias.

## Diccionario de datos y semántica

| Campo / indicador | Significado |
|---|---|
| `eventId`, `revision` | UUID efímero de oferta y revisión monotónica; clave por contribuyente. No identifica pasajeros. |
| `observedAt` | Milisegundos UTC; tolerancia futura 5 min y recepción tardía hasta 7 días. |
| `regionId`, `country` | Ciudad manual de catálogo, país y moneda implícita: MX/MXN, CL/CLP. Zona IANA por región. |
| `platform`, `serviceType`, `fareBasis` | Plataforma, servicio y base del pago. Desconocido permanece desconocido. |
| `fare`, distancias, minutos | Decimal monetario y segmentos disponibles; ausente es `null`, nunca cero. |
| `state` | RECEIVED, ACCEPTED_CONFIRMED, COMPLETED_CONFIRMED. Desaparición no confirma nada. La confirmación es manual en viajes. |
| `OFFER_PER_KM` | Pago ofrecido / (km recogida + km viaje). |
| `OFFER_PER_HOUR` | Pago ofrecido * 60 / (min recogida + min viaje). No es ingreso de jornada. |
| `SHIFT_REVENUE_PER_HOUR` | Solo referencia externa verificada de jornada; no se calcula a partir de ofertas. |
| `meanOfRatios` | Suma de cocientes individuales / número válido. |
| `ratioOfTotals` | Suma de tarifas / suma de km o de horas; pondera recorridos/duraciones. |
| `median`, `percentileValue` | Cuantiles de distribución ponderada por cuenta/día, distintos de las medias descriptivas. |
| `sampleSize`, `excluded` | Observaciones válidas y excluidas para la métrica, después del muestreo. |
| `contributors` | Cota inferior de cuentas distintas mediante bitmap; no personas verificadas. |
| `minimum`, `maximum` | Extremos exactos disponibles desde migración V4; históricos previos pueden tener `null`. |
| `updatedAt`, `confidence`, `availability` | Antigüedad de cálculo, confianza metodológica y estado de disponibilidad. |

Los objetos de subida solo contienen números y categorías estadísticas. No incluyen configuración financiera personal, GPS, imágenes, OCR, nombres, teléfonos, direcciones ni tokens de compra. Tampoco se inventa versión de parser o fuente OCR cuando el historial no la conserva. La completitud se evalúa por métrica y se expone mediante exclusiones.

## Estadística progresiva y precisión

Muestra mínima inicial: 100 ofertas y al menos 10 cuentas. Prioridad local: 1,000 ofertas, 30 cuentas y 7 días representados. Un dato nacional requiere al menos 3 regiones que alcancen el mínimo; no se presenta una ciudad como todo el país. Son criterios configurables, no una afirmación de representatividad poblacional. La muestra voluntaria sigue teniendo sesgos de selección.

Con datos locales parciales se combinan distribuciones local y nacional excluyendo previamente la ciudad del componente nacional. Peso local: mínimo de las proporciones de ofertas, cuentas y días respecto al umbral local, acotado a [0,1]. Se escala cada histograma a una masa conjunta de 100,000 unidades mediante reparto de mayores restos: error de redondeo menor a una unidad por intervalo. Nunca se promedian medianas. El tamaño publicado sigue siendo el observado, no esa masa artificial.

Histogramas logarítmicos combinables: razón entre límites del intervalo 1.01. Los cuantiles informan límites; la incertidumbre de muestreo puede ser mucho mayor que ese 1% de resolución. Se preservan sumas, denominadores, extremos y bitmaps. El bitmap de 4,096 casillas solo garantiza una cota inferior; las colisiones reducen diversidad declarada. Cada cuenta aporta como máximo 200 ofertas muestreadas por plataforma/día local, elegidas de forma estable por hash, y su masa diaria se normaliza. Revisiones conservan identidad y estados monotónicos. Ratios no representables fuera de [1e-20,1e20] se excluyen; medianas robustas y límites de contribución reducen valores atípicos, sin prometer detectar fraude multicuenta.

Las ventanas de consulta se eligen explícitamente; Android usa la ventana configurada (28 días inicialmente). Hora/día de semana siempre pertenecen a la ciudad. Los intervalos consultados seleccionan agregados por su **inicio** dentro de `[from, until)`; no prorratean un día o mes cortado. Para comparar periodos exactos, alinear límites con medianoche local y elegir la granularidad adecuada. Un agregado diario del día en curso puede estar incompleto. Respuestas antiguas se identifican como STALE y no generan advertencias.

## Retención, migraciones y operaciones

Flyway mantiene exclusivamente `market`: V1 esquema; V2 días cubiertos; V3 índice de muestreo; V4 extremos; V5 métricas de ingestión; V6 distribución de escrituras de telemetría en 64 grupos. No modifica tablas de compras. Room migra 1→2 agregando propietarios, cola y tabla de revisiones vistas, sin borrado destructivo. DataStore conserva configuración y Premium por cuenta; confirma antes de copiar datos antiguos.

| Nivel | Particionado | Retención inicial |
|---|---|---|
| Ofertas | RANGE diario UTC | 30 días |
| Hora | LIST de granularidad + RANGE diario | 90 días |
| Día | LIST + RANGE mensual | 12 meses |
| Mes | LIST + RANGE mensual | 5 años |

Las particiones futuras se crean al iniciar y cada hora. Cada minuto se procesan hasta 24 horas pendientes, consolidando día y mes mediante estructuras combinables, y se limpia. Los locks de transacción impiden trabajos incompatibles entre instancias. Escrituras y marcado de horas pendientes son atómicos. Si falla la agregación, permanece pendiente; se registra fallo y se bloquea eliminar originales pendientes. Se pausa ingestión si el atraso alcanza la frontera de retención. La eliminación por partición usa límites conservadores: puede conservar hasta un intervalo adicional. La retención por particiones no es un plazo legal exacto; debe acordarse y monitorearse antes de producción.

La cola local admite hasta 10,000 ofertas y 7 días; la tabla de revisiones admite hasta 20,000 entradas y 7 días; la tabla de revisiones evita duplicar tras confirmar recepción. WorkManager usa lotes de hasta 100, conexión disponible, backoff y recuperación periódica de 15 min. La recuperación desde Room solo considera ofertas posteriores a activar el consentimiento. Una revisión remota de consentimiento pausa la contribución local y descarta la cola anterior, evitando asociarla a una ciudad o autorización distinta. Para reanudar se requiere aceptación explícita. Desactivar borra la cola inmediatamente y persiste una solicitud de revocación; sin red se informa que falta confirmación del servidor. El borrado elimina los originales aún conservados y reconstruye resúmenes recientes. Los históricos sin originales no pueden desagregarse por cuenta: su permanencia requiere evaluación de privacidad, sin calificarlos automáticamente como anónimos.

Salud: pendientes, hora más antigua, particiones, bytes totales/índices, conexiones, ingestión y duplicados recientes, éxitos/fallos de tareas. Auditoría paginada por cursor `before`, 50 registros por defecto, máximo 100. Auditoría conserva 90 días, métricas técnicas 30. Alertar sobre fallo de tarea, atraso >5 min, cercanía a frontera de retención y crecimiento inesperado. Revisar autovacuum y espacio libre con el DBA; no se desactiva el mantenimiento nativo.

Pool estadístico de 8 conexiones; lectura analítica acotada a 100,000 agregados, presupuesto de procesamiento de 10 s comprobado por fila y lecturas SQL hasta 5 s por sentencia, ingestión 15 s, agregación 120 s. Comparaciones/series tienen presupuesto de coroutine de 20 s, comprobado entre consultas; JDBC puede terminar su sentencia en curso hasta su timeout antes de cancelar. Caché de hasta 256 consultas por instancia durante 30 s, invalidada localmente al agregar o cambiar referencias/política. En múltiples instancias puede haber hasta 30 s de diferencia. No se aceptan SQL ni consultas arbitrarias.

## API y preparación para IA

Contrato completo: [openapi-market.json](openapi-market.json). `/v1/market/*` y `/v1/analytics/*` requieren JWT Clerk vigente. `/v1/admin/market/*` exige sujeto incluido en allowlist de servidor; viewer solo lee, admin modifica. Los roles nunca se toman de campos editables del cliente. JWT RS256 valida emisor, caducidad y audiencia cuando está configurada; `azp`, si está presente, debe estar autorizado. CORS usa orígenes exactos. Se requiere HTTPS público y un límite adicional en el proxy. Hay 30 solicitudes/minuto por sujeto para cada grupo de lecturas/escrituras; cuerpo hasta 256 KiB, lote 100 y cuota 5,000 nuevas ofertas/cuenta/día UTC. Límites locales por instancia, no sustituyen un límite distribuido en el proxy.

Herramientas futuras permitidas: `query_market_statistics(filter)`, `compare_markets(filters)` (2–5) y `get_market_series(filters)` (1–31). Todas reciben contratos tipados y devuelven disponibilidad, fuente, moneda, método y limitaciones. Un puente MCP/function calling futuro traduciría esas herramientas a POST `/v1/analytics/query`, `/compare`, `/series` con el token del usuario; no debe proporcionar herramientas SQL, tokens administrativos ni historial financiero. No hay proveedor IA, chatbot, servidor MCP ni base vectorial implementados.

Después de borrar originales permanecen medianas/percentiles aproximados, medias reconstruibles y patrones por ciudad, plataforma, servicio, estado, hora y día de semana a la granularidad retenida. No se pueden recuperar ofertas individuales, recalcular nuevas dimensiones que nunca se guardaron ni reconstruir aportaciones individuales eliminadas.

## Inventario de ofertas del dashboard

`GET /v1/admin/market/offers?limit=50` devuelve las ofertas individuales todavía conservadas, más recientes primero. No exige país, app, servicio, base de tarifa ni mínimos de muestra. Incluye clasificaciones `UNKNOWN`; esto no cambia los requisitos de calidad para publicar referencias estadísticas.

- `limit`: entero de 1 a 5000, predeterminado 50. La interfaz ofrece 10, 20, 50, 100, 500, 1000 y 5000.
- `country` y `platform`: filtros opcionales. Sin ellos se incluyen todos los países y plataformas disponibles.
- `cursor`: valor opaco de `nextCursor` de la página anterior, manteniendo filtros. `null` indica última página. Cambiar filtros, límite o actualizar vuelve al inicio.
- Respuesta: `total`, `unclassified`, `platforms`, `latestAt`, `items` y `nextCursor`. Cada registro contiene una clave por evento, `offer`, `offeredPerKm` y `offeredPerHour`. No expone identificadores de cuentas o contribuyentes.
- Los cocientes usan pago ofrecido y segmentos completos; si faltan datos se devuelve `null`. No son utilidad, ingreso neto verificado ni veredictos del semáforo personal.

Requiere el mismo permiso de lectura global que salud y recepción; los rangos comerciales de líder y vendedor no adquieren acceso global. Conserva las validaciones, límites de lectura y retención existentes. Paginación por fecha y clave de evento evita perder registros con la misma fecha. No es una instantánea congelada: nuevas ofertas, revisiones y limpieza pueden cambiar los totales entre consultas.

Desplegar **servidor primero y admin después**. No requiere migración y conserva las rutas anteriores. Si el servidor anterior responde 404, el admin indica que falta actualizarlo. Ver contrato en [openapi-market.json](openapi-market.json).

## Referencias nacionales

No se sembraron cifras nacionales. Fuentes investigadas: [INEGI ENOE](https://www.inegi.org.mx/programas/enoe/), [OIT: plataformas digitales](https://www.ilo.org/sites/default/files/wcmsp5/groups/public/%40dgreports/%40dcomm/%40publ/documents/publication/wcms_823118.pdf), [Dirección del Trabajo de Chile](https://dt.gob.cl/portal/1629/articles-123451_recurso_1_.pdf). Sus poblaciones y metodologías no justifican convertir ingresos laborales o estudios cualitativos en tarifas nacionales comparables por km/h de oferta. Un administrador puede registrar una estimación provisional para simulación, o publicar una referencia documentada y verificada con moneda, plataforma, servicio, base, metodología, fuente HTTPS y vigencia. Sin evidencia suficiente se muestra el cálculo y la falta de referencia; nunca una cifra inventada.

## Puesta en marcha y recuperación

Ver [DESPLIEGUE_MERCADO.md](DESPLIEGUE_MERCADO.md). Pruebas y capacidad observada se registran en [EVOLUCION_IMPLEMENTACION.md](EVOLUCION_IMPLEMENTACION.md). No se ha ejecutado despliegue ni migración de producción, y no hay validación legal de cumplimiento ni referencias externas aprobadas.

# Dashboard del administrador

Rediseño de `admin/` basado en `DESIGN.md`: fondo `#0e100f`, texto crema `#fffce1`, superficies oscuras, bordes finos, botones delineados y acentos por sección. DM Sans se distribuye localmente, con su licencia OFL, sin pedir fuentes a terceros desde el navegador. Se usa Material UI existente y animación CSS breve que respeta movimiento reducido; no se añade una biblioteca de interfaz o gráficos.

## Organización funcional

- Navegación lateral en escritorio y menú desplegable en móvil. Las rutas hash admiten atrás/adelante del navegador y se limitan a las secciones del rango actual.
- Resumen con cobros separados por moneda, ventas, días concedidos y regalos. Los totales proceden del backend. La gráfica cuenta registros cargados de los últimos siete días y advierte que puede ser parcial si hay paginación; no representa ingresos globales.
- Ventas y regalos con filtros por fechas, país y medio; tabla, detalle, paginación, revisión y anulación con motivo. Crear clientes y gestionar equipo conserva las rutas y cuerpos de petición existentes.
- Dashboard inicial de ofertas: carga automática de todos los registros conservados, con total, plataformas, última recepción y tabla de detalle. Límite por página de 10, 20, 50, 100, 500, 1000 o 5000, navegación anterior/siguiente y dos filtros opcionales plegados. El análisis de tarifas permanece cerrado en una sección avanzada.
- Referencias, operación, retención, regiones y auditorías conservan sus funciones. El inventario incluye servicio/base desconocidos sin reclasificarlos ni convertirlos en muestras comparables.
- Acceso y componentes predefinidos de Clerk conservados, con apariencia personalizada según la guía `clerk-custom-ui`. Un fallo de conexión ya no se presenta como prueba de que falta un rango.

Las autorizaciones continúan en el servidor. El vendedor no ve secciones globales ni equipo. El líder conserva estadísticas de su país y ventas de su estructura. El vendedor directo del superadmin no puede anular las ventas de su superior. Se agregó una ruta de lectura global para el inventario individual; no cambia esquema, credenciales ni lógica Android. Ver [MERCADO.md](MERCADO.md#inventario-de-ofertas-del-dashboard).

## Verificación local

- `npm.cmd test`: **8 pruebas aprobadas**, incluyendo navegación por rangos, actividad sin anulados, consulta temporal, inventario sin filtros, tamaños de página y totales con segmentos faltantes.
- `:server:test` con PostgreSQL 17 local aislado: **24 aprobadas y 1 omitida**. Incluye inventario con categorías desconocidas, paginación con fechas empatadas e identificadores de evento repetidos entre cuentas, cocientes incompletos, privacidad, autenticación y validación de límite/cursor.
- `npm.cmd run build`: TypeScript y Vite aprobados. Permanece la advertencia de tamaño del paquete JavaScript, aproximadamente 183 KB comprimido.
- Navegador Edge con Playwright: recorridos con respuestas API y sesión **simuladas** para superadmin, líder y vendedor. Inventario con 94 ofertas: carga inicial de 50, cambio a 10, anterior/siguiente, 5000 y 20 resultados, filtros plegados y visualización móvil. También regalo con confirmación previa, alta de cliente, consulta de vigencia, desactivación de miembro, consulta y tendencia de mercado, publicación revisada de referencia, cambio revisado de política, auditorías y anulación con motivo. Se comprobó que un vendedor directo no pueda anular la venta de su superadmin.
- Capturas de escritorio a 1480 px y móvil a 390 px. Sin desbordamiento horizontal de la página; las tablas se desplazan dentro de su sección.

Las pruebas de navegador interceptaron todas las peticiones: **no escribieron datos reales**. No validan inicio de sesión real de Clerk, disponibilidad del VPS ni despliegue en Dokploy. El script y resultados de esta ejecución local se conservan en `.bootstrap/check-admin-dashboard.cjs` y `.bootstrap/admin-dashboard-browser-results.json` (ignorados por Git).

## Capturas con datos ficticios

- [Dashboard simplificado de escritorio](images/admin-dashboard-simple.png)
- [Dashboard simplificado móvil](images/admin-dashboard-simple-mobile.png)
- [Resumen de escritorio](images/admin-dashboard-desktop.png)
- [Resumen móvil](images/admin-dashboard-mobile.png)
- [Clientes](images/admin-dashboard-customers.png)
- [Ofertas recibidas](images/admin-dashboard-receipts.png)
- [Operación](images/admin-dashboard-operations.png)

## Despliegue

El Dockerfile conserva contexto raíz `.`, ruta `admin/Dockerfile`, argumentos públicos de compilación y puerto interno **8080**. Copia también `admin/public/` para distribuir la fuente y su licencia. Desplegar primero el servidor con `/v1/admin/market/offers` y después el admin; no requiere migraciones nuevas. No se ejecutó Docker ni se desplegó esta versión en Dokploy desde esta tarea. La comprobación remota de esta ruta devolvió 404 antes del despliegue.

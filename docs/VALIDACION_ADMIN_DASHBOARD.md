# Dashboard del administrador

Rediseño de `admin/` basado en `DESIGN.md`: fondo `#0e100f`, texto crema `#fffce1`, superficies oscuras, bordes finos, botones delineados y acentos por sección. DM Sans se distribuye localmente, con su licencia OFL, sin pedir fuentes a terceros desde el navegador. Se usa Material UI existente y animación CSS breve que respeta movimiento reducido; no se añade una biblioteca de interfaz o gráficos.

## Organización funcional

- Navegación lateral en escritorio y menú desplegable en móvil. Las rutas hash admiten atrás/adelante del navegador y se limitan a las secciones del rango actual.
- Resumen con cobros separados por moneda, ventas, días concedidos y regalos. Los totales proceden del backend. La gráfica cuenta registros cargados de los últimos siete días y advierte que puede ser parcial si hay paginación; no representa ingresos globales.
- Ventas y regalos con filtros por fechas, país y medio; tabla, detalle, paginación, revisión y anulación con motivo. Crear clientes y gestionar equipo conserva las rutas y cuerpos de petición existentes.
- Mercado, recepción, referencias, operación, retención, regiones y auditorías dentro del mismo dashboard. Recepción distingue ofertas conservadas de muestras comparables; los filtros locales no reclasifican datos.
- Acceso y componentes predefinidos de Clerk conservados, con apariencia personalizada según la guía `clerk-custom-ui`. Un fallo de conexión ya no se presenta como prueba de que falta un rango.

Las autorizaciones continúan en el servidor. El vendedor no ve secciones globales ni equipo. El líder conserva estadísticas de su país y ventas de su estructura. El vendedor directo del superadmin no puede anular las ventas de su superior. No se modificaron backend, esquema, credenciales ni lógica Android durante este rediseño.

## Verificación local

- `npm.cmd test`: **7 pruebas aprobadas**, incluyendo navegación por rangos, actividad sin anulados, consulta temporal y contrato del cliente API.
- `npm.cmd run build`: TypeScript y Vite aprobados. Permanece la advertencia de tamaño del paquete JavaScript, aproximadamente 183 KB comprimido.
- Navegador Edge con Playwright: recorridos con respuestas API y sesión **simuladas** para superadmin, líder y vendedor. Se verificaron regalo con confirmación previa, alta de cliente, consulta de vigencia, desactivación de miembro, consulta y tendencia de mercado, publicación revisada de referencia, cambio revisado de política, auditorías y anulación con motivo. Se comprobó que un vendedor directo no pueda anular la venta de su superadmin.
- Capturas de escritorio a 1480 px y móvil a 390 px. Sin desbordamiento horizontal de la página; las tablas se desplazan dentro de su sección.

Las pruebas de navegador interceptaron todas las peticiones: **no escribieron datos reales**. No validan inicio de sesión real de Clerk, disponibilidad del VPS ni despliegue en Dokploy. El script y resultados de esta ejecución local se conservan en `.bootstrap/check-admin-dashboard.cjs` y `.bootstrap/admin-dashboard-browser-results.json` (ignorados por Git).

## Capturas con datos ficticios

- [Resumen de escritorio](images/admin-dashboard-desktop.png)
- [Resumen móvil](images/admin-dashboard-mobile.png)
- [Clientes](images/admin-dashboard-customers.png)
- [Ofertas recibidas](images/admin-dashboard-receipts.png)
- [Operación](images/admin-dashboard-operations.png)

## Despliegue

El Dockerfile conserva contexto raíz `.`, ruta `admin/Dockerfile`, argumentos públicos de compilación y puerto interno **8080**. Ahora copia también `admin/public/` para distribuir la fuente y su licencia. No se ejecutó Docker ni se desplegó esta versión en Dokploy desde esta tarea. El servidor debe incluir las rutas de administración actuales, incluida `/v1/admin/market/receipts`.

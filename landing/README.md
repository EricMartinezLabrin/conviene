# Landing Conviene · Astro

Sitio estático independiente del panel `admin/` y del servidor Ktor. Sigue `../DESIGN.md`: fondo cálido oscuro, tipografía DM Sans local, titulares grandes, botones de contorno y acentos de la paleta. No necesita PostgreSQL ni secretos del backend.

## Abrir y compilar

Usa Node **24 LTS actualizado** (el mínimo de Astro es 22.23.4). La PC tenía Node 22.13.1 como predeterminado; esa versión no basta. La validación local utilizó el Node 25.2.1 ya instalado, sin cambiar la versión global.

Desde PowerShell:

```powershell
cd C:\Users\USER\Documents\Proyectos\Luin\conviene\landing
npm.cmd ci --cache ../.npm-cache
Copy-Item .env.example .env.local # Solo la primera vez; no sobrescribir valores existentes.
npm.cmd run dev
```

Abre `http://127.0.0.1:4321`. Para generar el sitio: `npm.cmd run build`; los archivos quedan en `landing/dist/`. `npm.cmd run preview` permite inspeccionar esa compilación. Las variables se incorporan al construir: cambiar un valor requiere volver a compilar y desplegar.

## Configurar lanzamiento

Editar **`landing/.env.local`**, que no se versiona:

| Variable | Uso |
| --- | --- |
| `PUBLIC_SITE_URL` | Origen definitivo HTTPS, sin subruta. Canonical, Open Graph, robots y sitemap. |
| `PUBLIC_PLAY_STORE_URL` | Ficha publicada de `com.fadetechs.conviene`, por ejemplo `https://play.google.com/store/apps/details?id=com.fadetechs.conviene`. |
| `PUBLIC_APK_URL` | Opcional: HTTPS al APK **release firmado** que alojes. No usar un APK debug. |
| `PUBLIC_APP_PRIVACY_URL` | Opcional: reemplaza la ruta integrada `/privacidad-app/`. Vacío usa esa ruta en el dominio final. |
| `PUBLIC_ACCOUNT_DELETION_URL` | Opcional: reemplaza la ruta integrada `/eliminar-cuenta/`. Vacío usa esa ruta en el dominio final. |
| `PUBLIC_SUPPORT_EMAIL` | Correo real que atiendes. |
| `PUBLIC_LEGAL_OWNER` | Nombre legal del responsable. |
| `PUBLIC_LEGAL_COUNTRY` | País del responsable. |
| `PUBLIC_GA_MEASUREMENT_ID` | Opcional: ID público `G-…` de un flujo web GA4. |
| `PUBLIC_META_PIXEL_ID` | Opcional: ID público numérico del píxel de Meta. |

No poner claves secretas, tarjetas, tokens Clerk ni credenciales Google en variables `PUBLIC_`.

Sin URL de descarga se muestra «Estamos preparando el lanzamiento». No se genera un enlace que finja disponibilidad. Sin dominio, el sitio se marca `noindex` y `robots.txt` bloquea indexación. Esto no sustituye proteger un staging privado. No configurar el dominio público hasta tener revisados los textos y destinos.

Ejecutar `npm.cmd run check:launch` antes de publicar. Requiere dominio, ficha Play, contacto, responsable, país y los textos operativos de `src/legal-policy.mjs`; valida configuración, **no comprueba disponibilidad remota ni cumplimiento legal**. Un despliegue de prelanzamiento puede compilar con valores vacíos, manteniendo el estado pendiente.

## Páginas legales incluidas en el mismo despliegue

- `/privacidad/`: privacidad de la web y cookies.
- `/privacidad-app/`: política de la app Android, cuentas Clerk, accesibilidad/captura, ubicación, estadísticas, compras, registros comerciales, conservación y derechos.
- `/eliminar-cuenta/`: instrucciones y correo editable para solicitar eliminación sin tener instalada la app. El usuario debe enviar el correo; no hay confirmación falsa de recepción ni borrado automático.
- `/terminos/`: uso, estimaciones, planes, renovación, cancelación y accesos manuales.

Los enlaces aparecen en el pie y entre las páginas. Al definir `PUBLIC_SITE_URL`, las dos URLs necesarias para Play se calculan automáticamente; no necesitas alojarlas por separado. Configura en Android `privacyPolicyUrl=https://TU_DOMINIO/privacidad-app/`. En Play Console usa esa misma URL para privacidad y `https://TU_DOMINIO/eliminar-cuenta/` para eliminación.

Completa `src/legal-policy.mjs` con las condiciones aprobadas de alojamiento y logs, bases jurídicas, transferencias internacionales, conservación de cuenta, verificaciones, ventas, estadísticas, respaldos y atención de solicitudes. No pegar secretos. Antes de aprobar estadísticas, verifica los periodos reales del servidor: los valores iniciales en `MarketPolicy` son originales 30 días, horas 90 días, días 12 meses y meses 5 años, y pueden haber cambiado en el panel. Las verificaciones/compras y registros comerciales no tienen una limpieza equivalente automática.

Mientras falte la identificación del responsable o algún texto operativo, los documentos muestran «Documento en preparación», tienen `noindex` y se excluyen del sitemap. Al completarlos, desaparece el aviso y se incluyen en el sitemap. Esto no impide que alguien abra un borrador si publicas su URL: revisa antes de abrir el sitio al público.

Procedimiento de atención y límites del borrado actual: [`../docs/ELIMINACION_CUENTAS.md`](../docs/ELIMINACION_CUENTAS.md). El correo debe existir y atenderse realmente. Todavía hace falta un acceso visible desde Android a la eliminación integral y verificar la operación coordinada de Clerk y servidor; crear estas páginas no cambia Android ni borra datos.

## Descarga y compra

La compra usa el flujo existente del producto: botón web → ficha Google Play → instalación/abrir Conviene → elegir plan mensual o anual → Google Play Billing. La web no pasa un plan a Billing ni cobra directamente. Por eso los botones indican elegir el plan **en la app** y los precios se muestran en Google Play; no hay precios, descuentos, testimonios ni resultados de ingresos inventados.

Una descarga APK, si se configura, es una alternativa a instalar desde la tienda. No sustituye verificar elegibilidad y compras desde Play. Antes de ofrecerla, probar el instalador firmado y su acceso a compras.

Para cobrar en la web haría falta una implementación distinta: checkout autenticado, proveedor de pago, verificación de webhook, asignación de acceso en backend y reglas comerciales. El panel actual registra cobros manuales; no es un procesador de pagos. No apuntar los botones a una URL arbitraria ni considerar un clic una compra.

## Google Analytics y Meta Pixel

1. Crear/seleccionar propiedad GA4 → flujo de datos web → copiar el ID de medición. Para Meta, seleccionar el origen web/píxel en el Administrador de eventos y copiar su ID.
2. Guardar los IDs en `.env.local` o argumentos de construcción en Dokploy; recompilar.
3. Antes de consentir, **no se carga ningún SDK ni píxel de imagen**. Analítica y publicidad son opciones independientes, inicialmente desactivadas. «Solo esenciales», «Personalizar» y «Aceptar todas» están disponibles.
4. Abrir una ventana privada; comprobar Red sin dominios de rastreo antes de consentir. Aceptar solo analítica: debe cargar Google, no Meta. Aceptar publicidad: puede cargar Meta. Comprobar tiempo real en GA4 y el navegador con Meta Pixel Helper.
5. En GA4 desactivar medición mejorada de clics salientes/formularios si no es necesaria, para evitar duplicados. En Meta desactivar eventos automáticos y coincidencias avanzadas si no han sido revisados. La configuración remota del proveedor también determina lo que recoge su SDK.
6. Marcar como evento clave `subscribe_click` solo si quieres medir **intención**. No equivale a una venta. Los eventos reales de pago deben proceder de verificación de compra, no de un clic web.

| Evento | Significado |
| --- | --- |
| `page_view` / Meta `PageView` | Visita después del consentimiento correspondiente. |
| `download_click` | Clic hacia Play o APK. No prueba instalación. |
| `subscribe_click` | Clic desde un plan hacia Play. No prueba compra ni checkout iniciado. |
| `support_click` | Clic al correo de soporte. No envía el correo a los rastreadores como parámetro. |

Parámetros propios: `placement` y `destination`; no incluyen correos, datos de viajes ni contenido de formularios. Google recibe URL sin query/fragmento en el evento propio y no se habilitan Google Signals ni personalización de anuncios. Meta puede recoger URL y datos técnicos mediante su SDK según su política. No poner datos personales en las URLs de campañas.

La elección se conserva hasta 180 días. «Configurar cookies» en el pie permite retirarla: se revocan permisos, se eliminan cookies de medición accesibles del dominio y se recarga la página para descargar los SDK. No borra registros ya recibidos por Google/Meta. Si el navegador bloquea almacenamiento, la elección funciona durante esa visita y se vuelve a pedir después.

**Antes de publicar `/privacidad/`:** revisar el texto, completar responsable y contacto, documentar el alojamiento real, conservación, bases jurídicas y transferencias. El borrador técnico no afirma cumplimiento ni inventa plazos de los proveedores.

## Dokploy

Crear una aplicación separada para la landing. Contexto de construcción **`landing/`**, Dockerfile **`Dockerfile`** dentro de ese contexto. Si el formulario muestra rutas desde la raíz del repo: build path `landing`, Dockerfile `Dockerfile` relativo a ese contexto; verificar la vista previa de la orden.

El Dockerfile construye con Node 24 y sirve `dist` con Nginx en el puerto **80**. Asignar dominio y HTTPS desde Dokploy. Las variables `PUBLIC_` deben llegar como **build arguments**, no únicamente como variables al arrancar Nginx. El Dockerfile declara sus diez argumentos. No subir `.env.local` al repositorio ni al contexto Docker. Si tu configuración de Dokploy solo ofrece variables de ejecución, añadir los argumentos en su configuración de construcción.

El servidor estático conserva rutas inexistentes como 404, permite únicamente los orígenes de medición necesarios mediante CSP y no incluye backend de pagos. Probar bajo el proxy real: HTTPS, `/`, las cuatro páginas legales, `/robots.txt`, `/sitemap.xml`, imágenes y fuentes. Servir sobre la raíz del dominio, no bajo `/landing`.

## Validación

```powershell
npm.cmd test
npm.cmd run build
$env:CHROME_PATH='C:/Program Files/Google/Chrome/Application/chrome.exe'
npm.cmd run test:e2e
npm.cmd audit --cache ../.npm-cache
```

Si no tienes Chrome local, instalar el navegador de Playwright (`npx.cmd playwright install chromium`) y omitir `CHROME_PATH`. Las pruebas usan IDs sintéticos y SDK interceptados: no envían eventos a cuentas reales ni acreditan GA/Meta en producción. Cubren consentimiento, rechazo persistente, categorías independientes, retirada, almacenamiento bloqueado, intención de compra, selectores, FAQ, accesibilidad y anchos 360/390/768/1440.

Las capturas de inspección quedan en `test-results/landing-desktop.png` y `test-results/landing-mobile.png`. No se ejecutan pruebas Android ni se modifican datos persistentes por este cambio.

Validación local del 5 de diciembre de 2026: seis pruebas de configuración y siete pruebas de navegador aprobadas; `astro check` sin errores/advertencias, compilación estática correcta y `npm audit` con cero vulnerabilidades. Se inspeccionaron las capturas de escritorio y móvil. No se desplegó el sitio, no se comprobó el contenedor Nginx en ejecución y no se verificaron compras ni recepción de eventos en cuentas reales.

## Imágenes

- `src/assets/conductor.png`: fotografía editorial generada con la herramienta integrada `image_gen`; prompt completo en `image-prompt.txt`. No es un testimonio ni un conductor cliente real.
- `public/social-cover.jpg`: derivado optimizado de esa imagen para compartir enlaces.
- `src/assets/{radar,finanzas,reglas}.png`: copias de capturas reales anónimas de `../docs/images/clean-ui-*.png`, identificadas como versión de desarrollo y datos de ejemplo. No se presenta el Premium debug como prueba de una compra real.

Astro genera WebP responsivo, dimensiones explícitas y carga diferida de capturas. Las fuentes se sirven localmente; no se conecta a Google Fonts.

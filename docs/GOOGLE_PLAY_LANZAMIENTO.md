# Publicar Conviene con pagos de Google Play: guía paso a paso

Revisada el **6 de diciembre de 2026** para Windows/PowerShell y Dokploy. La navegación se ajustó a las capturas de la interfaz actual de Play Console del titular y a la ayuda oficial. Cada apartado indica dónde entrar, qué configurar y cómo comprobarlo. Los submenús no visibles en las capturas se identifican mediante la documentación oficial; pueden variar con el idioma o despliegue de la consola.

La guía no ejecuta configuraciones externas ni demuestra que las compras ya funcionan. No requiere volver a crear el keystore, la app de Clerk ni los servicios que ya tengas preparados.

## 0. Datos que debes utilizar

| Dato | Valor |
| --- | --- |
| Paquete Android | `com.fadetechs.conviene` |
| API pública | `https://conviene-server.fadetechs.com` |
| Admin | `https://conviene-admin.fadetechs.com` |
| Landing | `https://conviene.fadetechs.com` |
| ID de suscripción | `conviene_premium` |
| Planes base | `monthly` (mensual) y `annual` (anual) |
| Keystore existente | `C:\Users\USER\conviene-release.jks` |
| Alias | `conviene-release` |

`TU_PROYECTO`, `NUMERO_PROYECTO` y `TU_CORREO` son marcadores que debes reemplazar. El ID del proyecto de Google Cloud y su número son datos distintos. Los importes de ejemplo no son precios comerciales recomendados.

**Orden:** cuenta y pagos → primera versión interna firmada → productos → credenciales y RTDN → despliegue → documentos/declaraciones → pruebas completas → producción. Puedes preparar documentos en paralelo. Si ya completaste un apartado, realiza su comprobación y continúa.

## 1. Play Console: titular, app y perfil de pagos

### Cómo orientarte en la interfaz actual

Hay dos ámbitos de navegación. Cambia al indicado antes de buscar una opción:

| Ámbito | Cómo reconocerlo | Para qué se utiliza |
| --- | --- | --- |
| Cuenta | Pulsa **Administra la cuenta** en la barra izquierda. El encabezado muestra **Administra Fade Technologies** | Perfil de pagos, usuarios/permisos, grupos de verificadores, pedidos y configuración general |
| App | Pulsa **Conviene** en la barra izquierda, o vuelve a **Página principal** y selecciona Conviene | Versiones, pruebas, suscripciones, RTDN y ficha de la app |

En la vista **Administra Fade Technologies**, las tarjetas visibles incluyen **Detalles de la cuenta**, **Usuarios y permisos**, **Grupos de verificadores**, **Administración de pedidos de apps de Play** y, más abajo, **Configuración de las apps de Play**. Esta última es la entrada para llegar al perfil de pagos. **Finanzas**, dentro de Informes de apps de Play, sirve para informes; no es el paso para crear el perfil.

Si la barra izquierda solo muestra iconos, usa el icono de cuenta que abrió esta vista; las tarjetas del área central mantienen sus nombres. En la vista de Conviene los grupos visibles se llaman **Probar y lanzar**, **Supervisar y mejorar**, **Aumenta la cantidad de usuarios** y **Monetiza con Play**. La ayuda en otros idiomas puede llamarlos de otra forma.

### 1.1 Titular y ficha de Conviene

1. Abre [Play Console](https://play.google.com/console/) con la cuenta propietaria y completa las tareas de verificación pendientes del panel.
2. Abre Conviene si ya existe. Si no, pulsa **Crear app / Create app**.
3. Escribe `Conviene`, selecciona idioma y tipo **App**. Si la descarga será gratuita y cobrarás Premium dentro, elige **Gratis** para la descarga; las suscripciones se configuran aparte.
4. Revisa los acuerdos y declaraciones antes de aceptarlos. Termina la creación.

El paquete se vincula al primer AAB: Console debe detectar `com.fadetechs.conviene`. No crees otra ficha para resolver un error de subida sin revisar la identidad.

**Comprueba:** puedes abrir Conviene y no hay verificaciones del titular que bloqueen su publicación.

### 1.2 Recibir los pagos

1. Pulsa **Administra la cuenta** en la barra izquierda. Debes estar en la pantalla **Administra Fade Technologies** de tu captura.
2. En el área central, debajo de **Informes de apps de Play**, pulsa la tarjeta **Configuración de las apps de Play**. Si la encuesta tapa el área, ciérrala con su **X** o **No, gracias**.
3. Dentro de esa configuración abre **Configuración de monetización → Perfil de pagos**. Esta parte de la ruta está documentada por Google; aún no aparece expandida en la captura. No busques una opción independiente llamada «Configuración» en el menú lateral de Conviene.
4. Si aparece un asistente de creación, utiliza su opción para crear/vincular el perfil comercial y completa país, titular, nombre legal y dirección reales. Si aparece un perfil existente, comprueba sus datos y continúa con su configuración, sin crear otro innecesariamente.
5. En la sección de cómo recibes pagos, registra la cuenta bancaria y completa la verificación solicitada. Completa también los datos fiscales y las alertas pendientes. Revisa las condiciones antes de aceptarlas.

**Ruta completa:** **Administra la cuenta → Configuración de las apps de Play → Configuración de monetización → Perfil de pagos**. En cuentas participantes del programa de múltiples entidades Google puede mostrar **Facturación Google Play** en lugar de Perfil de pagos; no es un cambio que debas activar para seguir esta guía. [Ayuda oficial del perfil de pagos](https://support.google.com/paymentscenter/answer/7161426?hl=es-419).

El aviso superior **«Declara tu condición de comerciante»** es otra tarea de la cuenta. Pulsa **Ver detalles**, lee el formulario y responde según tu actividad real; no sustituye la configuración del perfil de pagos ni debe contestarse con datos de ejemplo.

**Comprueba:** el perfil está vinculado y no tiene bloqueos de venta/cobro. Solo el propietario puede gestionar ciertos datos del perfil. Tener banco configurado no activa las suscripciones automáticamente.

## 2. Compilar, firmar y subir una versión interna

Google requiere una versión con Billing para habilitar sus funciones de monetización. Prepara una pista interna antes de intentar vender públicamente. Si Console bloquea productos, completa la distribución interna que te solicite; no es necesario abrir producción para todos.

### 2.1 Generar el AAB release

1. Abre PowerShell y entra en el proyecto:

```powershell
Set-Location 'C:\Users\USER\Documents\Proyectos\Luin\conviene'
```

2. Revisa `local.properties`: conserva `sdk.dir` y confirma `billingApiUrl` del servidor, `privacyPolicyUrl` de la política pública y `clerkPublishableKey` con prefijo `pk_live_`. No introduzcas claves privadas.
3. Usa JDK 17. Esta es la instalación utilizada en esta computadora; si ya no existe, selecciona otra instalación de JDK 17:

```powershell
$env:JAVA_HOME = 'C:\Users\USER\.gradle\jdks\eclipse_adoptium-17-amd64-windows.2'
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
& "$env:JAVA_HOME\bin\java.exe" -version
```

4. Para generar una versión y comprobarla:

```powershell
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:bundleRelease --no-daemon --max-workers=1
```

Salida: `app\build\outputs\bundle\release\app-release.aab`. Con la configuración actual todavía debe firmarse.

La configuración actual genera **1.0.5, código 6**. Si ese código ya se utilizó en Console, necesitas uno mayor. Ejemplo, **solo si el código 7 está disponible**:

```powershell
.\gradlew.bat :app:bundleRelease -PappVersionCode=7 -PappVersionName=1.0.6 --no-daemon --max-workers=1
```

Usa **`release`**. La variante `direct` no incluye compras de Google Play. No publiques una compilación hecha con `-PskipReleaseChecks=true`.

### 2.1.1 Optimización DEX y ofuscación

`release` activa R8 (`isMinifyEnabled`), reducción de recursos (`isShrinkResources`) y las reglas estándar `proguard-android-optimize.txt`. `direct` hereda esa optimización; debug conserva nombres y recursos para depurar. AGP 8.13.2 / Gradle 8.13 permiten optimizar las dependencias Kotlin actuales. El BOM de OkHttp alinea cliente, logging y SSE en 5.3.2; no se oculta el error de incompatibilidad del SSE 4.x con reglas `-dontwarn`.

El mapa se genera en `app/build/outputs/mapping/release/mapping.txt` y se incorpora al AAB como `BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`. Conserva el mapa de cada versión para interpretar fallos. No añadas reglas globales `-keep class ** { *; }`, `-dontobfuscate` o `-dontoptimize`: anulan parte del resultado. WorkManager ya aporta reglas para mantener los nombres y constructores de los trabajadores persistidos.

El aviso de Play asociado a 1.0.2 corresponde al artefacto ya subido; cambiar el proyecto no modifica esa versión. Publica una versión optimizada con un código nuevo y comprueba la nueva evaluación en Console. El número de clases renombradas en el mapa local no es el mismo indicador que calcula Play y no garantiza por sí solo superar su umbral.

Además de compilar y ejecutar lint, verifica una actualización del APK optimizado sobre datos existentes en un emulador. Después de sembrar la muestra de `CleanNavigationTest` en debug e instalar encima el APK optimizado, `powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts/check-optimized-release.ps1 -Serial emulator-5580` usa UI Automator externo para comprobar inicio, variante no depurable y lectura del viaje de MXN 84.00. La política se limita a ese proceso de validación. No depende de clases internas que R8 puede cambiar ni de las dependencias de pruebas que el APK release elimina. Una copia release firmada con la clave debug del mismo emulador sirve exclusivamente para esa prueba aislada; nunca se sube a Play. El inicio de sesión real, las compras y la evaluación de Play requieren pruebas externas adicionales.

### 2.2 Firmar desde PowerShell, sin Android Studio

Usarás el keystore que ya creaste. Conserva una copia privada del archivo y su contraseña. La contraseña se introduce en tu terminal, no en el comando ni en el chat.

Desde la raíz del proyecto y con `JAVA_HOME` configurado:

```powershell
$taskAab = Join-Path (Get-Location) 'app\build\outputs\bundle\release\app-release.aab'
$taskSignedAab = Join-Path (Get-Location) 'app\build\outputs\bundle\release\conviene-1.0.5-upload.aab'
if (!(Test-Path -LiteralPath $taskAab)) { throw 'Primero genera el AAB release.' }
if (Test-Path -LiteralPath $taskSignedAab) { throw 'Ya existe el AAB firmado. Respalda o renombra ese archivo antes de continuar.' }
& "$env:JAVA_HOME\bin\jarsigner.exe" -keystore 'C:\Users\USER\conviene-release.jks' -signedjar $taskSignedAab $taskAab conviene-release
if ($LASTEXITCODE -ne 0) { throw 'No se completó la firma.' }
& "$env:JAVA_HOME\bin\jarsigner.exe" -verify -verbose -certs $taskSignedAab
if ($LASTEXITCODE -ne 0) { throw 'No se completó la verificación.' }
```

Introduce la contraseña cuando se solicite. La verificación debe mostrar `jar verified` o su equivalente. Un certificado autofirmado es habitual para una clave de subida; un error de integridad/firma debe resolverse.

**Sube `conviene-1.0.5-upload.aab`, no el original sin firmar ni un AAB archivado de otra versión.** Ajusta el nombre si generaste otra versión. `scripts/firmar-apk.ps1` es para el APK directo, no para el AAB. Los AAB se firman con `jarsigner`, no `apksigner`.

**Alternativa en Android Studio:** **Build → Generate Signed App Bundle or APK → Android App Bundle** → selecciona el keystore existente y alias `conviene-release` → introduce contraseñas → variante **release** → termina. No crees una clave nueva. Usa la ubicación del archivo firmado que indique el asistente.

### 2.3 Subir a pruebas internas y configurar firma de Google

1. Vuelve al ámbito de la app seleccionando **Conviene**. Abre **Probar y lanzar / Test and release → Pruebas / Testing → Pruebas internas / Internal testing → Crear versión**. Algunas traducciones de la ayuda lo llaman «Probar y publicar» y «Prueba interna».
2. Completa el asistente de **Play App Signing** si aparece. Tu `.jks` es la clave de subida; Google puede usar otra clave para firmar lo que reciben los usuarios.
3. Sube el AAB firmado y comprueba paquete y código de versión. Añade notas, guarda y revisa errores.
4. En **Testers**, crea/selecciona una lista de correos de pruebas y guarda. Completa las declaraciones que Console exija para distribuir la versión interna.
5. Inicia la distribución interna cuando se habilite y copia el enlace para que los testers se inscriban.

**Comprueba:** aparece como disponible para testers, no únicamente como archivo cargado.

### 2.4 Registrar las huellas de Play en Google y Clerk

1. Busca en Conviene **Integridad de la app / App integrity → Firma de aplicaciones / App signing**, en ocasiones dentro de **Configuración / Setup**.
2. Copia SHA-1 y SHA-256 del certificado **de firma de la app**, no solo del certificado de subida.
3. En Google Cloud selecciona el proyecto de los clientes OAuth → **Google Auth Platform → Clientes / Clients**, o **APIs y servicios → Credenciales**.
4. Crea un cliente **Android** con paquete `com.fadetechs.conviene` y SHA-1 de Play. Conserva el del APK directo si lo sigues distribuyendo; huellas distintas requieren clientes Android separados.
5. En Clerk selecciona Conviene → **Production** → configuración de aplicaciones nativas Android. Busca el paquete y registra también SHA-256 de Play con los controles disponibles, conservando la huella del APK directo.
6. Mantén el cliente **Web** del mismo proyecto en la conexión Google de Clerk. No lo reemplaces por el ID Android. Para retorno web copia exactamente la URI que muestra Clerk a las URI autorizadas del cliente Web.
7. Instala desde la pista interna y comprueba ingreso con Google y correo.

**Comprueba:** la instalación firmada por Play entra a la cuenta. Un error del conector ChatGPT–Clerk no demuestra un problema del ingreso de Conviene: identifica la pantalla donde ocurre.

## 3. Crear suscripción, planes y prueba gratuita

**Registro de clientes en el admin:** consultar [Registro automático y despliegue](CONTRATO_ADMIN.md#registro-automático-de-cuentas). Requiere desplegar server/admin y configurar `CLERK_SECRET_KEY` solo en server. La importación incluye cuentas existentes; la nueva app permite confirmar el país para mostrarlas al equipo correspondiente.

### 3.1 Producto y planes

1. Selecciona **Conviene** y abre **Monetiza con Play → Productos / Products → Suscripciones / Subscriptions**.
2. Pulsa **Crear suscripción**, ID `conviene_premium`, nombre `Conviene Premium`. Completa beneficios/descripción y guarda. Si ya existe, ábrela.
3. Dentro pulsa **Añadir plan base / Add base plan** y usa:

| Campo | Mensual | Anual |
| --- | --- | --- |
| ID | `monthly` | `annual` |
| Tipo | Renovación automática | Renovación automática |
| Periodo | Mensual | Anual |
| Países/monedas | México/MXN y Chile/CLP | México/MXN y Chile/CLP |

4. En precios/disponibilidad selecciona esos países e introduce tus importes comerciales. Guarda y pulsa **Activar** en cada plan. Revisa también que la app se distribuya en esos países.

**Comprueba:** ambos están activos y disponibles para nuevas contrataciones. No sustituyas estos planes por prepago, cuotas o una compra de pago único.

### 3.2 Prueba de 7 días, si la ofrecerás

1. Abre un plan → **Añadir oferta / Add offer**, con ID propio como `trial-7d`.
2. Selecciona elegibilidad de adquisición de nuevos clientes; evita elegibilidad determinada por el desarrollador sin lógica específica implementada.
3. Añade una fase gratuita de 7 días, revisa el precio recurrente posterior, guarda y activa. Repite en el otro plan si procede.

**Comprueba:** una cuenta elegible ve la prueba y el precio posterior; una no elegible ve sus condiciones normales. La landing no debe prometer prueba universal.

## 4. Crear la cuenta de servicio para compras y catálogo

### 4.1 Google Cloud

1. Abre [Google Cloud Console](https://console.cloud.google.com/), selecciona el proyecto de Conviene y anota ID y número.
2. En **APIs y servicios → Biblioteca**, busca **Google Play Android Developer API → Habilitar**.
3. En **IAM y administración → Cuentas de servicio → Crear**, usa nombre `conviene-play-server` y guarda su correo, similar a `conviene-play-server@TU_PROYECTO.iam.gserviceaccount.com`.
4. No necesitas darle Propietario/Editor de todo Google Cloud para acceder a Play. Los permisos se asignan a continuación en Play Console.

### 4.2 Play Console: permisos por app

1. Pulsa **Administra la cuenta → Usuarios y permisos → Invitar nuevos usuarios**. La tarjeta Usuarios y permisos aparece en la parte superior derecha de la vista de cuenta de tu captura.
2. Introduce el correo de la cuenta de servicio y en acceso a aplicaciones selecciona **solo Conviene**.
3. Habilita los permisos equivalentes a estos nombres; algunas etiquetas varían por idioma/alcance:

| Permiso | Para qué |
| --- | --- |
| Ver información de la app, si se solicita | Consultar su configuración |
| `View financial data, orders, and cancellation survey responses` o su equivalente por app | Consultar compras |
| `Manage orders and subscriptions` | Operaciones de suscripción/reconocimiento |
| `Manage store presence` | Editar productos y precios |

4. Guarda/envía la invitación. No debes abrir un buzón de la cuenta de servicio para aceptarla.

**Comprueba:** el correo tiene esos permisos sobre Conviene. Poder consultar compras no implica poder editar precios. No concedas Administrador global para resolver un permiso faltante.

### 4.3 Descargar la credencial JSON

En Cloud → **Cuentas de servicio → conviene-play-server → Claves / Keys → Añadir clave → Crear clave nueva → JSON**, descarga y guarda el archivo fuera del repositorio. Si la organización impide claves descargables, configura identidad de carga de trabajo en tu infraestructura en lugar de desactivar la política.

No es una clave de Clerk ni un ID OAuth. Contiene una clave privada: no va en Git, APK, admin, landing ni build arguments.

## 5. Configurar RTDN con Pub/Sub

### 5.1 Tema y permiso de publicación

1. En Cloud abre **Pub/Sub → Temas / Topics → Crear tema**, habilitando Pub/Sub si se solicita. ID sugerido: `conviene-play-rtdn`.
2. Puedes desmarcar crear una suscripción predeterminada: crearás una push autenticada. Copia el nombre completo `projects/TU_PROYECTO/topics/conviene-play-rtdn`.
3. En los permisos **del tema** añade `google-play-developer-notifications@system.gserviceaccount.com` con rol **Publicador de Pub/Sub / Pub/Sub Publisher** (`roles/pubsub.publisher`).

### 5.2 Identidad y suscripción push

1. En **Cuentas de servicio** crea `conviene-pubsub-push`. Guarda su correo; **no crees una clave JSON para ella**.
2. En **Pub/Sub → Suscripciones → Crear suscripción** usa ID `conviene-play-push`, selecciona el tema y tipo **Push**.
3. Endpoint: `https://conviene-server.fadetechs.com/v1/google/rtdn`.
4. Activa **Habilitar autenticación / Enable authentication**, elige la cuenta `conviene-pubsub-push` y en **Audience** pega exactamente el mismo endpoint, sin barra final adicional.
5. Mantén **Payload unwrapping / Desencapsulado de carga útil desactivado**. El servidor espera el sobre JSON de Pub/Sub. Conserva reintentos y guarda.

Si no puedes seleccionar la cuenta, tu usuario necesita permiso para usarla (`iam.serviceAccounts.actAs`, por ejemplo mediante **Service Account User** sobre esa cuenta). Para emitir tokens, el agente `service-NUMERO_PROYECTO@gcp-sa-pubsub.iam.gserviceaccount.com` necesita **Service Account Token Creator** sobre la cuenta push. Revisa **Cuentas de servicio → conviene-pubsub-push → Permisos** y concede ese acceso al agente si falta. No confundas el número del proyecto con su ID textual.

Si el proyecto usa VPC Service Controls, revisa sus restricciones para endpoints externos antes de usar el dominio de Dokploy; no desactives esos controles como solución rápida.

### 5.3 Conectar el tema en Play

Selecciona **Conviene → Monetiza con Play → Configuración de la monetización / Monetization setup** y habilita **Notificaciones para desarrolladores en tiempo real**. Esta es la configuración de la app; no el perfil de pagos de la cuenta. En nombre de tema pega `projects/TU_PROYECTO/topics/conviene-play-rtdn` y guarda. Aquí va el tema, **no la URL del servidor**. Enviarás el mensaje de prueba después de desplegar.

## 6. Desplegar el servidor con credenciales

### 6.1 Respaldo y montaje en Dokploy

1. En el servicio PostgreSQL usa el respaldo ya configurado o **Backups**, ejecútalo y verifica que terminó antes de actualizar. Conserva el volumen.
2. Abre la aplicación **server**: Dockerfile `server/Dockerfile`, contexto raíz y puerto interno `8080`.
3. En **Advanced → Volumes/Mounts** busca **Add mount → File mount**; su ubicación cambia según la versión. Guarda el contenido del JSON privado con **Mount Path** `/run/secrets/google-play.json`.
4. Protege el montaje como solo lectura cuando la configuración lo permita. Si usas bind mount, su origen es un archivo privado **del VPS**, no una ruta `C:\Users\...`. El destino sigue siendo el anterior.
5. El contenedor usa UID `10001`: debe poder leer el archivo sin permisos de escritura innecesarios. Después del despliegue, en su consola compruébalo sin imprimir el secreto:

```sh
id
test -f /run/secrets/google-play.json && test -r /run/secrets/google-play.json && echo 'Credencial legible'
```

Si falla, revisa montaje/permisos. No lo copies al Dockerfile ni cambies toda la app a root para ocultar el problema.

### 6.2 Variables y actualización

En **server → Environment**, conserva PostgreSQL/Clerk y modifica o añade:

```dotenv
BILLING_ENABLED=true
GOOGLE_APPLICATION_CREDENTIALS=/run/secrets/google-play.json
PUBSUB_AUDIENCE=https://conviene-server.fadetechs.com/v1/google/rtdn
PUBSUB_SERVICE_ACCOUNT=conviene-pubsub-push@TU_PROYECTO.iam.gserviceaccount.com
ADMIN_ORIGINS=https://conviene-admin.fadetechs.com,https://conviene.fadetechs.com
```

Usa el correo real del apartado 5. La credencial es una **ruta dentro del contenedor**, no el contenido del archivo. PostgreSQL permanece en `JDBC_URL`, `DB_USER`, `DB_PASSWORD` del servidor, no en el APK.

Para editar precios conserva tu User ID `user_...` en `CLERK_ADMIN_SUBJECTS`. Se obtiene en **Clerk Production → Users → tu usuario**. Varios IDs van separados por comas; no sustituyas por un correo ni borres otros admins.

Guarda y pulsa **Deploy/Redeploy** con la revisión que contiene el catálogo. Mantén una única instancia escritora de precios y evita editar a la vez desde Console y el admin. Activar Billing inicializa las tablas de suscripciones existentes en el código; el editor de precios no añade una tabla de importes. No borres volúmenes para corregir errores.

### 6.3 Comprobar API, CORS y notificaciones

En PowerShell de tu PC:

```powershell
Invoke-RestMethod 'https://conviene-server.fadetechs.com/health'
Invoke-RestMethod 'https://conviene-server.fadetechs.com/v1/catalog/prices' | ConvertTo-Json -Depth 6
$taskResponse = Invoke-WebRequest 'https://conviene-server.fadetechs.com/v1/catalog/prices' -Headers @{ Origin = 'https://conviene.fadetechs.com' } -UseBasicParsing
$taskResponse.Headers['Access-Control-Allow-Origin']
```

**Espera:** salud `ok`; catálogo con `productId: conviene_premium`, planes y países correctos, importes de Console y `available: true` donde se pueda contratar. El origen de la landing debe estar autorizado por CORS. Si funciona en PowerShell pero no en navegador, revisa `ADMIN_ORIGINS` y redeploy.

Ahora pulsa **Enviar mensaje de prueba** en la sección RTDN de Play. Revisa entregas/errores en Cloud → Pub/Sub → tu suscripción y solicitudes/registros del servidor. La entrega debe recibir **204**. Un POST manual sin autenticación debe recibir **401**: no desactives OIDC para conseguir un 204.

El mensaje de prueba acredita el transporte, no la verificación de una compra. También debes comprobar una notificación real y la reconsulta a Google.

## 7. Admin, landing y sincronización de precios

### 7.1 Desplegar y utilizar el admin

1. En Dokploy **admin**: Dockerfile `admin/Dockerfile`, contexto raíz, puerto interno `8080`.
2. En argumentos/variables **de compilación**, configura:

```dotenv
VITE_API_BASE_URL=https://conviene-server.fadetechs.com
VITE_CLERK_PUBLISHABLE_KEY=pk_live_TU_CLAVE_PUBLICA_EXISTENTE
```

3. Conserva tu clave pública de producción actual. Guarda y recompila/despliega: reiniciar nginx no cambia los valores que Vite incorporó al construir.
4. Entra al admin como superadmin → **Precios y suscripciones → Actualizar catálogo**.
5. En la tarjeta de país/plan pulsa **Editar precio**. Ejemplo: si decidiste cobrar 99 pesos mensuales en México, escribe `99.00`, sin `$` ni separadores de miles. CLP admite enteros.
6. Revisa país, moneda, periodo e importe y confirma **Guardar en Google Play** solo cuando sea el precio que quieras vender: modifica el catálogo real.

**Comprueba:** aparece el precio aceptado por Google. Ante conflicto cierra la edición y actualiza. Ante timeout consulta antes de reintentar: el cambio pudo aplicarse aunque se perdiera la respuesta. Líderes, vendedores y lectores no deben poder editarlo.

Esto afecta nuevas contrataciones, no las ventas manuales registradas ni la renovación de suscriptores antiguos. Migrar cohortes de suscriptores se hace por separado en Console, con sus reglas de aviso/aceptación.

### 7.2 Configurar y comprobar la landing

1. En Dokploy **landing**: Dockerfile `landing/Dockerfile`, contexto `landing`, puerto interno `80`.
2. En argumentos **de compilación** configura:

```dotenv
PUBLIC_SITE_URL=https://conviene.fadetechs.com
PUBLIC_API_BASE_URL=https://conviene-server.fadetechs.com
PUBLIC_PLAY_STORE_URL=https://play.google.com/store/apps/details?id=com.fadetechs.conviene
PUBLIC_APP_PRIVACY_URL=https://conviene.fadetechs.com/privacidad-app/
PUBLIC_ACCOUNT_DELETION_URL=https://conviene.fadetechs.com/eliminar-cuenta/
PUBLIC_LEGAL_OWNER=TU_NOMBRE_LEGAL_O_RAZON_SOCIAL
PUBLIC_LEGAL_COUNTRY=TU_PAIS_REAL
PUBLIC_SUPPORT_EMAIL=TU_CORREO_REAL
```

Mientras la app solo esté en pruebas internas, deja `PUBLIC_PLAY_STORE_URL` vacío en el sitio público y comparte el enlace de inscripción solo con testers. Habilita la ficha como descarga pública cuando realmente sea accesible.

3. Completa los documentos del apartado 8, guarda y reconstruye/despliega. Las variables solo en ejecución de nginx no modifican el sitio estático de Astro.
4. Abre Premium en la landing, alterna México/Chile y compara con la API. Tras cambiar un precio vuelve a la pestaña o espera la actualización visible: hay consulta cada minuto y caché del servidor de hasta un minuto, invalidada al guardar.

**Comprueba:** precios base/monedas correctos. Si falla la API, debe indicar consultar Google Play en vez de conservar un importe antiguo. La web no conoce ofertas personales ni elegibilidad de prueba.

### 7.3 Comprobar en la app

Instala desde la pista interna con la cuenta tester, inicia sesión y abre **Premium → Restaurar / verificar compras**, o vuelve a primer plano para refrescar `ProductDetails`. Abre la compra y revisa el diálogo de Google. No hace falta recompilar por cada precio; Play debe propagar el cambio y puede devolver condiciones por país/cuenta. El cobro definitivo lo confirma Play, no el precio de la landing.

## 8. Privacidad y eliminación de cuenta

### 8.1 Completar los documentos reales

1. En VS Code abre `landing/src/legal-policy.mjs` y completa sus cadenas vacías:

| Campo | Contenido que debes definir |
| --- | --- |
| `hosting` | Proveedor, ubicación y alojamiento de los datos |
| `legalBasis` | Motivos/bases del tratamiento según tu operación y países |
| `internationalTransfers` | Proveedores/países de tratamiento y medidas aplicables |
| `accountRetention` | Conservación y eliminación de identidad/perfil |
| `subscriptionRetention` | Conservación de estados/registros de compras |
| `commercialRetention` | Conservación de clientes/ventas y obligaciones aplicables |
| `statisticsRetention` | Conservación de aportes y agregados |
| `backupRetention` | Caducidad de respaldos y tratamiento de solicitudes en ellos |
| `requestHandling` | Canal, verificación del solicitante, plazo y atención |

2. Actualiza `updatedAt` al publicar. Define plazos que puedas cumplir; no inventes texto solo para pasar el validador.
3. Para validarlo localmente crea `landing/.env.local` con tus valores públicos del apartado 7.2. Con Node compatible (22.23.4 o posterior):

```powershell
Set-Location 'C:\Users\USER\Documents\Proyectos\Luin\conviene\landing'
npm.cmd run check:launch
npm.cmd run build
```

4. Resuelve los campos que reporte `check:launch` y despliega. Abre `/privacidad-app/`, `/privacidad/`, `/eliminar-cuenta/` y `/terminos/`: no deben decir documento en preparación y sus contactos deben funcionar. Si la ficha aún no es pública, ese faltante en el chequeo de lanzamiento es esperado.

El validador comprueba configuración, no cumplimiento jurídico ni ejecución de borrados.

### 8.2 Eliminación: código y operación todavía pendientes

**No se resuelve marcando una casilla en Console.** Hay que completar el recorrido real:

1. Añadir una opción visible dentro de Conviene para solicitar eliminación de cuenta/datos, además de la página externa. Cerrar sesión o borrar aportes no elimina la cuenta.
2. Asegurar que la web permite solicitarlo sin reinstalar. Si usa correo, comprobar el destinatario, enviar la solicitud y verificar recepción: abrir el borrador no la envía.
3. Definir/verificar identidad del solicitante, revocar sesiones y eliminar identidad en Clerk y datos asociados del servidor/dispositivo, conservando únicamente lo declarado y justificado. No dar un borrado parcial por eliminación completa.
4. Tramitar solicitudes de una cuenta de prueba por ambos recorridos. Comprobar que sus sesiones previas dejan de funcionar y sus datos reciben el tratamiento declarado. No borrar usuarios de producción para probar.
5. Documentar excepciones/respaldos. Explicar y ofrecer cómo cancelar desde Google Play: eliminar la cuenta no cancela automáticamente la suscripción.

No declarar el proceso completo en Seguridad de los datos hasta implementarlo y validarlo.

## 9. Formularios y ficha de Play Console

### 9.1 Contenido de la app

En **Política y programas / Policy and programs → Contenido de la app / App content**, completa cada tarea:

| Formulario | Cómo responder |
| --- | --- |
| Política de privacidad | URL `https://conviene.fadetechs.com/privacidad-app/`, ya completa/publicada |
| Seguridad de los datos / Data safety | Revisar código/SDK y declarar identidad, compras, contribución opcional, protección, conservación y borrado según funcionamiento real |
| Eliminación | URL `https://conviene.fadetechs.com/eliminar-cuenta/` y respuestas acordes al procedimiento comprobado |
| Acceso a la app / App access | Explicar cuenta/Premium y dar credenciales/instrucciones que permitan al revisor llegar a las funciones |
| Anuncios | Declarar si el APK muestra anuncios; el Pixel de la landing no es por sí mismo un SDK de anuncios en Android |
| ID de publicidad | La versión 1.0.2/código 3 excluye el SDK publicitario que Clerk UI 0.1.5 incorporaba transitivamente. Marca **No** después de subir el AAB nuevo verificado sin AD_ID y sustituir las versiones activas anteriores que lo incluían. El AAB firmado de código 2 no se corrige editando solo el formulario. |
| Público objetivo | Seleccionar edades reales; no declarar una app infantil si no lo es |
| Clasificación | Responder el cuestionario y guardar el resultado |

Prepara una cuenta de revisión accesible con métodos admitidos, asígnale Premium desde el admin si corresponde y recorre sus pasos. El ingreso del revisor no debe depender de un código que solo tú puedas recibir. Sus credenciales van en el formulario privado, no en la descripción pública.

**Para sustituir el AAB con AD_ID:** genera/firma la versión 1.0.2, código 3, y crea una nueva versión en la pista interna. Si ya existe el archivo firmado anterior, consérvalo: en el apartado 2.2 cambia únicamente la salida `$taskSignedAab` por `app\build\outputs\bundle\release\conviene-1.0.2-upload.aab`. Sube ese archivo nuevo, comprueba que Console detecta código 3 y que no se conserva el código 2 como artefacto incluido en esa versión. Revisa las demás pistas activas antes de declarar que la app no utiliza el ID de publicidad. El Pixel y Analytics de la landing son independientes del AAB.

### 9.2 Accesibilidad, servicios y vídeos

1. Abre la declaración de **AccessibilityService API** en los formularios de permisos. Conviene no está destinada principalmente a asistencia a personas con discapacidad: no marcarla como tal. Explica lectura de ofertas, OCR, tratamiento y control del usuario sin prometer aceptación automática de viajes.
2. Graba en un dispositivo de pruebas, sin conducir y sin datos de pasajeros: aviso completo → rechazar → volver → aceptar → habilitar servicio → radar → detener/retirar consentimiento.
3. Sube el vídeo al destino aceptado por el formulario con acceso para el revisor. Comprueba el enlace en una ventana privada sin tu sesión.
4. En **Foreground service permissions** declara `specialUse` y `mediaProjection` según su uso real: inicio por usuario, necesidad, notificación y detención. Usa los textos/guiones de [JUSTIFICACION_FGS.md](JUSTIFICACION_FGS.md) y vincula cada vídeo al tipo correspondiente.

**Comprueba:** formularios guardados, vídeos accesibles y comportamiento coherente con el AAB. Formularios completos no equivalen a aprobación.

### 9.3 Ficha de la tienda

En **Presencia en Google Play / Store presence → Ficha principal / Main store listing**, completa nombre, descripción breve/completa y contacto. Explica funciones Premium y uso de permisos. Sube icono **512 × 512**, gráfico **1024 × 500** y capturas reales sin datos privados; evita promesas de ingresos garantizados. Revisa idiomas y guarda.

Capturas preparadas para esta compilación: [teléfono actualizado](images/google-play-phone-v2/conviene-telefono-actualizado.zip) y [formatos para plegables](images/google-play-foldable/conviene-plegables.zip). Descomprime cada ZIP y sube los PNG en su apartado. Usa el paquete de teléfono actualizado en lugar del anterior `google-play-phone/`, que mostraba otra interfaz. Los formatos de plegables se capturaron ejecutando la app en tamaños de pantalla emulados: 1600 × 1600 (1:1), 1600 × 1200 (4:3) y 1000 × 1600 (10:16); no son fotografías ni validación de un plegable físico.

## 10. Probar pagos antes de producción

### 10.1 Preparar las cuentas de prueba

1. Pulsa **Administra la cuenta → Configuración de las apps de Play → Configuración de monetización → Prueba de licencia / License testing**, añade los correos Google de pruebas y guarda. [Ruta documentada por Google](https://support.google.com/googleplay/android-developer/answer/6062777?hl=es-419).
2. Configura también esos usuarios en **Pruebas internas → Testers**: son dos listas con propósitos distintos.
3. Abre el enlace de inscripción con la cuenta correcta, acepta participar e instala desde Play.
4. Antes de confirmar, comprueba que Google identifica la compra como de prueba y ofrece sus medios de pago de prueba. No confirmes con una tarjeta real suponiendo un reembolso automático.

### 10.2 Casos que deben pasar

| Caso | Cómo probarlo | Resultado esperado |
| --- | --- | --- |
| Mensual/anual | Premium → plan → confirmar pago de prueba | Backend verifica/reconoce y concede vigencia válida |
| Elegibilidad | Cuenta nueva elegible y otra con prueba consumida | Condiciones correctas para cada una |
| Pendiente | Medio de prueba lento/pendiente de Google | Sin acceso hasta completarse y verificarse |
| Restauración | Reabrir con cuentas correctas → Restaurar / verificar compras | Recupera suscripción sin modo dev |
| Renovación | Observar ciclo acelerado de suscripción de prueba | RTDN llega y se reconsulta Google |
| Cancelar/vencer | Play → Pagos y suscripciones → Suscripciones → Conviene → Cancelar; esperar vigencia de prueba | Acceso hasta vencimiento válido, luego sin Premium; historial conservado |
| Gracia/retención | Herramientas de prueba de Billing/Play Billing Lab para fallo de renovación | Distingue gracia y suspensión; no concede por un aviso sin verificar |
| Reembolso/revocación | Administra la cuenta → Administración de pedidos de apps de Play → pedido exclusivamente de prueba → operación correspondiente | Acceso acorde al estado confirmado por Google |
| Precio | Admin → modificar importe decidido → esperar propagación | API/landing muestran base; app cobra lo que confirma Play |
| Roles | Cuenta de líder/vendedor en admin | No puede editar catálogo global |
| Cambiar cuenta | Salir/entrar con otra cuenta de prueba | No mezcla datos ni accesos locales |
| Acceso manual | Otorgar/comprobar vencimiento desde admin, separado de Play | Respeta vigencia y verificación de compras |
| Eliminación | Completar apartado 8.2 con datos de prueba | Solicitudes atendidas, sesiones y datos tratados según política |

Los cambios de precio son del catálogo real, incluso al hacer pruebas. No experimentes con importes arbitrarios si ya hay ventas. Guarda fecha, versión, acción y resultado sin tokens ni secretos. Las pruebas automatizadas del repositorio deben usar un emulador aislado explícito, no el teléfono de trabajo del conductor.

### 10.3 Informe previo al lanzamiento

Dentro de **Conviene**, localiza **Informe previo al lanzamiento / Pre-launch report** en las herramientas de pruebas/calidad; abre **Probar y lanzar** y revisa también **Supervisar y mejorar** si tu versión de Console lo agrupa allí. Su submenú no está expandido en las capturas: no hay evidencia para fijar una ubicación más específica en esta cuenta. Revisa bloqueos, permisos, accesibilidad y compatibilidad. Comprueba las bibliotecas nativas del AAB final con páginas de 16 KB en un dispositivo/emulador compatible. Revisa los requisitos vigentes que muestre Console: el proyecto revisado usa objetivo 36 y Billing 8.0.0.

Si el rastreador no entra a las funciones, corrige las instrucciones/acceso y completa las pruebas manuales. Que no aparezca un error no prueba un recorrido que nunca se ejecutó.

## 11. Enviar a producción

1. Si tu cuenta personal fue creada después del 13 de noviembre de 2023, revisa la exigencia de prueba cerrada: al menos **12 testers inscritos continuamente durante 14 días** antes de solicitar acceso a producción. La pista interna no sustituye ese requisito.
2. Si aplica, selecciona **Conviene → Probar y lanzar → Pruebas → Pruebas cerradas / Closed testing**, distribuye, conserva la participación y recoge resultados reales. Después solicita acceso desde el panel y responde su cuestionario.
3. Con acceso a producción y los apartados anteriores completos, abre **Conviene → Probar y lanzar → Producción → Crear versión**.
4. Selecciona/promueve el AAB interno validado si Console lo permite. Si cambió el código, genera otro con `versionCode` superior, firma y vuelve a probar.
5. Revisa países, notas y errores. En **Publishing overview / Resumen de publicación**, comprueba qué cambios se enviarán y envía a revisión cuando estés listo.
6. Si deseas controlar cuándo sale después de aprobarse, revisa **Managed publishing / Publicación gestionada** antes de enviar. Aprobación y disponibilidad pública son estados distintos.
7. Al publicarse, abre la ficha con una cuenta fuera de listas de prueba. Comprueba instalación, ingreso, compra/restauración y enlaces; habilita entonces la descarga pública en la landing y reconstruye esa web.

**Lanzamiento completo:** instalación pública, ingreso, pagos/RTDN, soporte y eliminación comprobados; respaldo y monitoreo del servidor/DB activos.

## 12. Errores frecuentes

| Síntoma | Qué hacer |
| --- | --- |
| AAB sin firma | Firmar y subir `app-release-upload.aab`, no el original |
| `FileAlreadyExistsException` al generar `build/reports/problems/problems-report.html` | Con las compilaciones detenidas, renombra únicamente ese HTML para conservarlo como respaldo y repite la compilación. Ejecuta primero la configuración de `JAVA_HOME` y `GRADLE_USER_HOME` del apartado 2.1 en la misma ventana de PowerShell. No es un error de firma ni requiere borrar cachés, código o keystore. |
| Código de versión usado | Aumentar `appVersionCode`, recompilar y firmar |
| Google no inicia sesión | Revisar paquete y huellas de firma de Play, proyecto OAuth y Production de Clerk |
| Google muestra error desconocido y el registro dice `Failed to launch the selector UI` / `Activity-based context` | La integración anterior con Clerk 0.1.5 usaba el contexto de Application para el selector. Se actualizó a Clerk UI 1.0.13, que utiliza la Activity activa. Publicar una nueva versión; cambiar huellas por sí solo no corrige ese fallo del SDK. Después verificar también las huellas del APK realmente instalado: Play puede entregar una firma distinta de la del APK directo. Conservar las huellas válidas de las otras distribuciones. |
| `PLAY_CATALOG_DISABLED` | `BILLING_ENABLED=true` en server y redeploy |
| `PLAY_CATALOG_UNAVAILABLE` | API habilitada, JSON legible, permisos de Play y producto correcto; no compartir cuerpos privados de Google |
| Planes ausentes | IDs, tipo/periodo, regiones, activación y propagación |
| API funciona, web no | Comprobar CORS y `ADMIN_ORIGINS` |
| RTDN 401 | Cuenta push, audiencia exacta, OIDC y permiso para emitir tokens |
| RTDN 400 | Paquete y Payload unwrapping desactivado; un POST inventado no es un mensaje válido |
| RTDN 503 | Revisar Google/PostgreSQL y conservar reintentos |
| JSON no legible | Revisar montaje de archivo y UID 10001, sin ejecutar como root |
| Conflicto/timeout al guardar | Actualizar y comparar antes de repetir; evitar edición simultánea |
| Legal en preparación | Completar textos/variables, ejecutar check:launch y reconstruir |
| Precio antiguo en suscriptor | Revisar su cohorte/oferta; no migrar sin revisar reglas |

## Fuentes y detalles adicionales

- [Preparar Billing y RTDN](https://developer.android.com/google/play/billing/getting-ready)
- [Crear/configurar el perfil de pagos en la interfaz actual](https://support.google.com/paymentscenter/answer/7161426?hl=es-419)
- [Prueba de licencia: navegación de cuenta](https://support.google.com/googleplay/android-developer/answer/6062777?hl=es-419)
- [Crear suscripciones/planes](https://support.google.com/googleplay/android-developer/answer/140504)
- [Autorizar cuentas de servicio](https://developers.google.com/android-publisher/getting_started)
- [Permisos de Play Console](https://support.google.com/googleplay/android-developer/answer/9844686)
- [Crear push](https://docs.cloud.google.com/pubsub/docs/create-push-subscription) y [autenticarlo](https://docs.cloud.google.com/pubsub/docs/authenticate-push-subscriptions)
- [Dokploy: configuración avanzada y montajes](https://docs.dokploy.com/docs/core/applications/advanced), [construcción](https://docs.dokploy.com/docs/core/applications/build-type)
- [Catálogo/propagación](https://developer.android.com/google/play/billing/manage-catalog) y [precios/cohortes](https://developer.android.com/google/play/billing/price-changes)
- [Eliminación de cuenta](https://support.google.com/googleplay/android-developer/answer/13327111)
- [Accesibilidad](https://support.google.com/googleplay/android-developer/answer/10964491)
- [API objetivo](https://support.google.com/googleplay/android-developer/answer/11926878)
- [Pruebas de cuentas personales](https://support.google.com/googleplay/android-developer/answer/14151465)
- [Pruebas de Billing](https://developer.android.com/google/play/billing/test)
- [Servidor](PRODUCCION.md) y [textos/guiones FGS](JUSTIFICACION_FGS.md).

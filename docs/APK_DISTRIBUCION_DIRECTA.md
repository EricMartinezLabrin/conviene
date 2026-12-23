# APK para activaciones del administrador

## Versión manual

Cuando se solicite **compilar una versión manual**, se utiliza la variante existente `direct` y se entrega únicamente el **APK firmado**. Conserva las funciones del proyecto; no muestra planes, compras, restauración ni administración de pagos de Google Play. La variante `release` para Play mantiene su comportamiento.

El acceso de la versión manual depende exclusivamente de los días otorgados desde el admin a la cuenta autenticada. No acepta compras Play almacenadas por una instalación anterior ni acceso de desarrollo. Al pulsar Play sin acceso guardado vigente, se consulta primero al servidor. Solo si confirma que no hay acceso se abre Premium, donde se indica hablar con el distribuidor para comprar o renovar la mensualidad. Si la consulta falla, se muestra un error de verificación para reintentar sin pedir otro pago.

Para activar o renovar:

1. El conductor inicia sesión en la app con su cuenta habitual.
2. En el admin, el operador autorizado busca esa cuenta y registra la venta o concede los días usando el flujo comercial existente y su alcance de permisos.
3. El conductor abre la app, pulsa **Play** o usa **Actualizar acceso de mi cuenta** en Premium. Se consulta `/v1/account/access`; la conexión es necesaria para recibir días nuevos.
4. Sin conexión se conserva únicamente la vigencia ya verificada, hasta 24 horas y nunca más allá del vencimiento. Si la verificación está pendiente, primero se debe actualizar el acceso; no implica necesariamente que deba pagar otra vez.

No deshabilites `BILLING_ENABLED` en un servidor compartido con la versión de Play: la selección de compras se realiza en cada variante Android. El servidor debe mantener habilitado el módulo de administración comercial (`MARKET_ENABLED=true`).

Compilar con JDK 17 y SDK 36 mediante `:app:testDirectUnitTest :app:assembleDirect :app:lintDirect`; después firmar con `scripts/firmar-apk.ps1`. La contraseña se introduce localmente. Incrementar el código de versión respecto de la app que se actualizará y conservar su certificado. El APK generado no se publica automáticamente.

`direct` es una variante no depurable, con el mismo paquete `com.fadetechs.conviene`, sin Premium de desarrollo ni compras Google Play. Consulta el acceso de la cuenta autenticada en `/v1/account/access`. `release` conserva Google Play Billing para la tienda. No se elimina la verificación de acceso del servidor ni se añade un bypass.

## Compilar y firmar

En `local.properties`, mantener `clerkPublishableKey=pk_live_…`, `billingApiUrl=https://conviene-server.fadetechs.com` y `privacyPolicyUrl=https://conviene.fadetechs.com/privacidad-app/`. No guardar contraseñas de firma allí.

```powershell
$env:JAVA_HOME='C:/Program Files/Android/Android Studio/jbr'
.\gradlew.bat :app:assembleDirect :app:lintDirect
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\firmar-apk.ps1
```

El script usa `C:\Users\USER\conviene-release.jks`, alias `conviene-release`, y pide la contraseña localmente con entrada oculta. La pasa por stdin al firmador, sin ponerla en argumentos, variables persistentes, archivos ni logs. El almacén PKCS12 creado con el comando de esta sesión utiliza la misma contraseña para el almacén y la clave. La directiva de ejecución se modifica solo para ese proceso, no para todo Windows.

Resultado según la versión compilada: `app/build/outputs/apk/direct/conviene-<versionName>.apk`. El nombre `conviene-1.0.1.apk` usado abajo es un ejemplo histórico. Se verifica con `apksigner` y se muestra el SHA-256. El script no sobrescribe un APK firmado existente. Para comprobar nuevamente sin contraseña:

```powershell
& "$env:JAVA_HOME/bin/java.exe" -jar "$env:LOCALAPPDATA/Android/Sdk/build-tools/36.0.0/lib/apksigner.jar" verify --verbose --print-certs app/build/outputs/apk/direct/conviene-1.0.1.apk
```

Respaldar el keystore, alias y contraseña. Android solo instala una actualización sobre una versión existente si coinciden paquete y firma y la versión es compatible. Un APK debug anterior tiene otra firma: no se sustituye automáticamente y no debe desinstalarse sin conservar primero los datos necesarios. No se toca el teléfono del conductor para validar esta tarea.

## Activación real

En el servidor: `MARKET_ENABLED=true`, `BILLING_ENABLED=false` solo si el servidor atiende exclusivamente APK manuales (conservarlo activo si también atiende Google Play), y Clerk Production con el issuer correspondiente, origen del admin autorizado y tu sujeto de producción en `CLERK_ADMIN_SUBJECTS`. El comprador inicia sesión en la app; registrar/conceder días a esa misma identidad en el panel y abrir la app o pulsar «Actualizar acceso de mi cuenta». Verificar vigencia, denegación sin acceso y revocación. Sin conexión el acceso almacenado dura como máximo 24 horas desde su comprobación y nunca más que su vencimiento.

## Aviso de actualizaciones

El APK directo consulta `GET /v1/app/version` al abrirse y como máximo una vez cada 30 minutos mientras el proceso permanezca vivo. Una versión mayor muestra el número, notas y opción de descargar o posponer. Posponer evita repetir ese código durante el proceso actual. No se bloquea el uso por errores de red. No hay instalación silenciosa: se abre el enlace HTTPS oficial en el navegador y Android solicita autorización para instalar. La variante de Google Play no utiliza este actualizador externo.

El servidor debe desplegar el código nuevo. Sin metadatos responde 204; un servidor anterior puede responder 404 y la app continúa funcionando. Para publicar cada versión:

1. Incrementar `appVersionCode`; cambiar `appVersionName` al compilar, por ejemplo `-PappVersionCode=2 -PappVersionName=1.0.1`.
2. Firmar con el mismo keystore. Subir el APK a un volumen persistente de Dokploy montado en `/usr/share/nginx/html/descargas` del contenedor de la landing y comprobar su descarga HTTPS. También puede servirse esa ruta desde almacenamiento oficial. Para una construcción local puede copiarse a `landing/public/descargas/conviene-1.0.1.apk`; está excluido de Git y no llegará por sí solo a un despliegue que clone el repositorio. No versionar el binario ni perderlo al reemplazar el contenedor.
3. Después de tener disponible el archivo, configurar en Dokploy **server**:

```dotenv
ANDROID_VERSION_CODE=2
ANDROID_VERSION_NAME=1.0.1
ANDROID_APK_URL=https://conviene.fadetechs.com/descargas/conviene-1.0.1.apk
ANDROID_RELEASE_NOTES=Descripcion breve de los cambios.
```

4. Redesplegar el servidor y comprobar `/v1/app/version`. Solo se aceptan APK HTTPS bajo `conviene.fadetechs.com/descargas/`. No publicar un número mayor hasta tener el archivo correcto firmado y descargable. Retirar todos los campos deshabilita el aviso; publicar una versión menor no degrada dispositivos.
5. En la landing, `PUBLIC_APK_URL` puede apuntar al mismo archivo. Reconstruir la landing cuando cambie esa variable. Las actualizaciones no se publican únicamente por compilar en la PC.

La información de versión es pública y no modifica PostgreSQL. La integración local no acredita instalación, ingreso, concesión de acceso ni actualización real hasta probar esos recorridos con una cuenta y dispositivo de pruebas.

## Validación local de esta entrega

El 5 de diciembre de 2026 pasaron 60 pruebas de core, 13 del servidor y 33 unitarias Android de la variante directa. Una prueba de integración PostgreSQL se omitió por no tener configurada una base de pruebas; no se iniciaron servidores contra bases remotas. `assembleDirect` y `lintDirect` terminaron correctamente: cero errores Lint y 40 advertencias. Se comprobó la alineación del APK con `zipalign -c -P 16 4`, `DEBUG=false`, distribución directa activa, compras Play deshabilitadas y las URLs finales en BuildConfig. El APK sin firma ocupa aproximadamente 64 MiB.

La firma definitiva requiere introducir localmente la contraseña del titular con `scripts/firmar-apk.ps1`; no se guarda en el repositorio. La API remota respondió `/health` 200 y `/v1/app/version` 404 durante esta revisión, por lo que falta desplegar el código de actualizaciones antes de publicar metadatos. No se probó instalación, login ni activación de una cuenta real en el teléfono.

### Corrección de acceso en 1.0.1 (versionCode 2)

La pantalla mostraba bienvenida sin campos porque `AuthView` se componía antes de que Clerk cargara sus capacidades; esas propiedades del SDK no son observables por sí mismas. `AccountGate` ahora observa `Clerk.isInitialized` y `Clerk.initializationError`, espera antes de componer `AuthView` y ofrece `Clerk.reinitialize()` ante fallos, conservando las funciones locales de cuentas ya vinculadas. No se sustituyó el formulario preconstruido ni se cambiaron los métodos de autenticación.

Se comprobó además que Conviene Production tenía Native API deshabilitada y ninguna aplicación Android registrada. Se registró `com.fadetechs.conviene` con el SHA-256 del certificado del APK firmado y se habilitó Native API mediante Clerk. La lectura posterior confirmó ambos cambios.

`testDirectUnitTest`, `assembleDirect`, `lintDirect` y la compilación de instrumentación terminaron correctamente. Las dos regresiones de espera y reintento pasaron exclusivamente en el emulador aislado `emulator-5560`, conectado a un servidor ADB de pruebas en el puerto 5038; después se detuvieron ese emulador y ese servidor. El teléfono no ejecutó pruebas automatizadas.

El APK 1.0.1 fue firmado con el mismo certificado e instalado por USB mediante actualización, sin borrar datos. Una captura local del teléfono confirmó el campo de correo, Continuar y el botón Google. El ingreso y la concesión comercial necesitan todavía una prueba con la cuenta del titular; no se introdujeron credenciales ni se creó una cuenta desde esta comprobación. En la captura apareció también un aviso genérico del proveedor; no se pudo atribuir a una causa concreta solo con los errores disponibles.

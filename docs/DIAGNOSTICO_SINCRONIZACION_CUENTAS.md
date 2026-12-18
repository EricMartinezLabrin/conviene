# Diagnóstico de sincronización de cuentas en producción

El servidor conserva el identificador de cada cuenta. El país confirmado desde la app puede estar guardado antes de que se importen el nombre y el correo. Por eso una cuenta real puede aparecer como «Cuenta de Conviene» mientras falla la sincronización.

## Aplicar y comprobar

1. Desplegar el servidor con este cambio mediante el procedimiento habitual de producción. No hace falta recompilar el panel ni distribuir un APK.
2. Abrir los logs de ejecución del servidor en Dokploy y buscar `Clerk directory`. La sincronización se intenta al iniciar y después de cada ejecución, con una espera de 60 segundos.
3. Interpretar el diagnóstico usando la tabla siguiente. Los registros omiten cuerpos de respuesta, credenciales, nombres, correos, identificadores de cuenta y mensajes de excepciones.

| Registro | Qué revisar |
| --- | --- |
| `request failed: operation=users httpStatus=401` | La validez de `CLERK_SECRET_KEY` en el entorno del servidor y que pertenezca a la instancia de producción correcta. No compartir la clave ni ponerla en el panel o APK. |
| `httpStatus=403` | El acceso de la credencial a la consulta de usuarios. |
| `httpStatus=429` | El límite de solicitudes del proveedor; el servidor conserva el listado y vuelve a intentar automáticamente. |
| `httpStatus=5xx` | La disponibilidad del proveedor y de la conexión desde el contenedor. |
| `request failed: operation=users failureType=...` | La clase de excepción distingue problemas de red, TLS, timeout o JSON. No se imprime el mensaje porque puede contener datos privados. |
| `sync failed: stage=fetch` | Falló la consulta o la estructura de la lista recibida. Buscar también el registro de la solicitud. |
| `sync failed: stage=parse` | Falló la interpretación de un perfil. `profileField` identifica el campo inválido sin imprimir su valor. |
| `sync failed: stage=persist ... sqlState=...` | Falló el guardado. El SQLSTATE permite distinguir errores de esquema, restricciones o conexión sin imprimir SQL ni datos del perfil. |
| `sync succeeded: processed=...` | Terminó la primera sincronización del proceso o se recuperó después de un fallo. Los éxitos posteriores no generan un registro cada minuto. |

`offset` indica el inicio de la página solicitada y `processed` las cuentas guardadas durante ese intento. Un fallo posterior no deshace las cuentas de páginas o perfiles ya confirmados; el siguiente intento vuelve a recorrer el directorio.

4. Corregir la causa indicada y esperar al siguiente intento; reiniciar el servidor si cambió su configuración.
5. En **Clientes y cuentas**, pulsar **Actualizar registros** para consultar el listado y el estado. Este botón no fuerza una sincronización. Comprobar que desaparezca el aviso y aparezca una fecha de última actualización.

Los usuarios no necesitan iniciar sesión otra vez ni reinstalar. Solo se recuperan datos que sigan existiendo en la instancia original. El panel muestra el correo principal incluso cuando no está verificado, con la etiqueta **Correo no verificado**. Este cambio agrega diagnóstico; no garantiza por sí solo que se resuelva el fallo de producción.

No recrear usuarios ni modificar identificadores para resolver este problema. No resetear la base ni los volúmenes. Cualquier reparación persistente manual requiere autorización y respaldo previo.

## Perfil con verificación de correo nula

El esquema del proveedor permite `email_addresses[].verification=null`. El parser anterior intentaba convertir ese valor en objeto y abortaba la sincronización con `IllegalArgumentException`. El parser corregido admite ese caso: importa el perfil y continúa con las cuentas siguientes, pero no considera verificado ese correo ni lo utiliza para aceptar una invitación.

La regresión reproduce una página de siete perfiles con ese valor en el sexto y verifica que se importen también los posteriores. Un dato estructuralmente inválido sigue deteniendo el intento y genera `profileField`, sin ocultarlo como éxito ni descartar silenciosamente la cuenta. Para el incidente de producción, `processed=5` no demuestra por sí solo qué campo contiene el sexto perfil: tras desplegar, comprobar `sync succeeded` o el nuevo campo de diagnóstico.

## Correo visible y estado de verificación

La migración aditiva `V11__display_account_email.sql` añade `market.registered_accounts.display_email` para el correo principal que se muestra en el admin. La columna `email` sigue reservada al principal verificado para búsquedas de identidad. Así se permite mostrar y buscar el contacto sin habilitar aceptación de invitaciones ni altas de equipo mediante un correo no verificado.

La API añade `displayEmail` y `emailVerified` a los listados. La etiqueta aparece en las cuentas sin asignar, en los clientes de la cartera y en el diálogo de asignación. Se retira después de que la sincronización confirme la verificación. Los contactos manuales sin un estado confirmado no se marcan como verificados ni reciben una etiqueta falsa.

Desplegar primero el servidor (que aplicará V11 al inicializar mercado) y después el admin. La siguiente sincronización completa los correos de las cuentas existentes; no requiere un APK ni intervención del usuario. Respaldar la base antes del despliegue habitual. Este cambio local no ejecuta migraciones en producción. Para revertir el código no hace falta borrar la nueva columna.

Capturas de validación con datos sintéticos: [escritorio](images/admin-email-unverified-desktop.png) y [móvil](images/admin-email-unverified-mobile.png). Se verifican la etiqueta en ambos listados y el diálogo de asignación, su desaparición al confirmar la verificación y la conservación de los límites de identidad por correo.

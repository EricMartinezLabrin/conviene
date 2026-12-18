# Recuperar el prototipo de Android Auto para investigación

Fecha de retirada autorizada: 16 de diciembre de 2026. Versión posterior a la retirada: 1.0.6, código 7.

## Material conservado

- Commit base antes de esta retirada: `0d43298416148e511606da1f7923650deb12828e`.
- `archive/android-auto-2026-12-16/retirada.patch`: diff de la retirada, limitado al código Android y sus pruebas. Aplicarlo en reversa recupera el prototipo anterior. No incluye cambios ajenos del admin o servidor, credenciales ni builds.
- [Documento original de notificaciones](archive/android-auto-2026-12-16/ANDROID_AUTO_NOTIFICACIONES.md).
- [Documento original de sonidos y automóvil](archive/android-auto-2026-12-16/ANDROID_AUTO_Y_SONIDOS.md).
- [Diagnóstico y requisitos oficiales](RECHAZO_PLAY_ANDROID_AUTO_2026-12-16.md).

El prototipo anunciaba soporte de notificaciones con `com.google.android.gms.car.application` y `automotive_app_desc.xml`, usaba `androidx.car.app:app:1.7.0`, `CarNotificationManager`, `CarAppExtender`, `MessagingStyle` y `RemoteInput`. El teléfono tenía importancia baja; la extensión del auto, alta. El interruptor se llamaba «Avisos Android Auto». En release las respuestas solo descartaban; aceptar DiDi era experimental y exclusivo de debug. Eso no satisface MF-5.

## Recuperación inmediata en una rama separada

Primero guardar mediante un commit revisado los cambios actuales de la retirada y el material de archivo. No incluir secretos ni cambios ajenos. No ejecutar un reset o restore general: el workspace puede contener trabajo de otras tareas.

Desde la raíz del repositorio, con un árbol de trabajo limpio:

```powershell
git switch -c investigacion/android-auto
git apply --reverse --check docs/archive/android-auto-2026-12-16/retirada.patch
git apply --reverse docs/archive/android-auto-2026-12-16/retirada.patch
```

Si `--check` falla, no forzar el parche. Comparar cada bloque con el código actual y recuperar solo las piezas necesarias. En el futuro conviene usar otro worktree para no interferir con la versión de Play.

El parche también revierte la versión de Gradle a su valor anterior. Para cualquier nuevo artefacto, establecer un código de versión superior al máximo usado y conservar el certificado existente. No distribuir una versión inferior encima de una instalación nueva ni desinstalar para resolver incompatibilidades.

Para una recuperación posterior a más cambios, usar el parche y los archivos del commit base como referencias, sin reemplazar archivos completos que hayan evolucionado. La clave persistida `offer_car_alerts_debug` no se ha borrado: conserva la selección de cada cuenta y actualmente controla los avisos del teléfono.

## Condiciones para una futura integración

1. Consultar de nuevo las categorías y requisitos vigentes: https://developer.android.com/training/cars y https://developer.android.com/docs/quality-guidelines/car-app-quality.
2. Definir una función real admitida. MF-5 exige mensajería entre personas y excluye los servicios de avisos. Cambiar etiquetas, añadir respuestas automáticas o convertir ofertas en eventos de calendario no satisface ese requisito.
3. La categoría Navegación admite servicios para conductores y repartidores cuando ofrecen navegación giro a giro. Esto requiere una implementación real y revisar qué información complementaria permiten las plantillas; no garantiza la admisión de tarjetas de rentabilidad.
4. Diseñar y validar la nueva experiencia, incluyendo distracción del conductor, privacidad, acciones, permisos y compatibilidad. Probar primero en un emulador seleccionado y después en un host de Android Auto estacionado. No automatizar pruebas en el teléfono de trabajo del conductor.
5. No reintroducir el prototipo rechazado en los artefactos de Play. Recuperarlo sirve para investigar, no acredita cumplimiento ni aprobación.

## Preparar y subir la versión corregida de Play

El AAB debe conservar el certificado de publicación existente. La compilación normal genera un AAB sin firma; no subirlo como si fuera el firmado. El script `scripts/firmar-aab.ps1` solicita localmente la contraseña y produce el archivo `-upload.aab`, sin guardar la contraseña.

Para el artefacto preparado, abrir PowerShell en la raíz del repositorio y ejecutar:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\firmar-aab.ps1
```

Escribir la contraseña del almacén cuando Java la solicite (no se muestra). El script compara la firma con `conviene-1.0.4-upload.aab` y, si todo es correcto, entrega `app/build/outputs/bundle/release/conviene-1.0.6-upload.aab`. No subir `conviene-1.0.6-unsigned.aab`. Si falla la contraseña o el certificado, corregir la causa sin crear otra clave. Antes de subir, confirmar que el código 7 es superior al máximo ya utilizado en Play; si no lo es, reconstruir con un código mayor.

Después de verificar la firma y el manifiesto, cargar el AAB corregido en Prueba interna y Producción, excluir el código 5 según el aviso y revisar otros canales afectados. Confirmar los dos accesos y corregir cualquier promesa de Android Auto en la ficha antes de enviar a revisión. No se publican ni despliegan cambios automáticamente.

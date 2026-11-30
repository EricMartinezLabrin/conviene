# Primera tarea para Claude Code

Copiar este encargo en Claude Code dentro de un checkout de `EricMartinezLabrin/conviene`.
No se ha ejecutado Claude Code desde la revisión que preparó este documento.

---

Trabajamos con Gonzalo para publicar Conviene por primera vez. Prioridad: conservar la aplicación Android
de Eric y completar solo los cambios necesarios para Google Play. No ha sido creada en ninguna tienda.
Antes de editar, lee `AGENTS.md`, `docs/PUBLICACION_TIENDAS.md`, `docs/PRODUCCION.md` y el diff de la
propuesta `codex/store-readiness` frente a `main`. Si ya fue integrada, usa el commit actual y no dupliques cambios.
Conserva el trabajo local del usuario y trabaja en una rama separada.

1. Comprueba SO, JDK 17, Android SDK 36 y wrapper. Ejecuta:

   ```text
   bash ./gradlew :core:test :server:test :app:testDebugUnitTest
   bash ./gradlew :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest
   ```

   En Windows utiliza `gradlew.bat`. Registra resultados reales y fallos completos sin secretos.
   Revisa primero GitHub Actions para aprovechar los resultados existentes.

2. Revisa independientemente las correcciones de consentimiento y bloqueo de compras con URL inválida.
   En emulador de pruebas elegido explícitamente ejecuta las pruebas instrumentadas de consentimiento,
   además de las regresiones necesarias si cambias servicios. Rechazar/cerrar no debe abrir permisos ni leer pantalla.
   La simulación debe seguir disponible sin suscripción; release debe ignorar Premium de desarrollo.
   Si falta una herramienta, informa el bloqueo y continúa con lo que sí pueda comprobarse.

3. Prepara un inventario mínimo de datos y una política de privacidad para revisión cuando Gonzalo indique
   titular, correo de soporte y URL definitiva. No inventes identidad, dominio, credenciales ni política de retención.
   Incorpora el enlace de privacidad en la app cuando exista una URL válida y pública.

4. Cuando se proporcionen configuración de Play y backend, prepara build release y pruebas internas.
   Verifica compras, restauración, expiración y RTDN con Google real, inspecciona bibliotecas nativas para 16 KB
   y prepara video/declaraciones de accesibilidad y servicios. No declares validada una compra usando mocks.
   Mantén claves y tokens fuera del repositorio. No alteres datos persistentes sin la autorización correspondiente.

5. iPhone: entrega primero una propuesta breve de alcance y una decisión técnica. No conviertas el proyecto
   completo a Flutter/React Native ni introduzcas Kotlin Multiplatform para conseguir un supuesto build iOS.
   No hay cliente iOS actual y `core` depende de JVM. La propuesta de menor riesgo es un cliente SwiftUI
   con finanzas/calculadora e importación voluntaria de capturas. Cualquier radar continuo exige prototipo
   con APIs públicas y consentimiento; no prometas overlay global ni aprobación de Apple.

Entrega un reporte con commit, archivos cambiados, resultados de comandos, pruebas en dispositivo,
pendientes concretos y siguiente paso. Distingue resultados nuevos de los heredados en `docs/VALIDACION.md`.
No rediseñes el producto ni añadas funciones comerciales sin una decisión del propietario.

# Inspección de Ruta Rentable instalada

Se revisó en modo lectura la aplicación instalada en el teléfono del usuario: paquete `com.wsb.dalehelperdriver`, versión **2.45.10**, código 111, minSdk 24 y targetSdk 36. No se modificaron sus filtros, cuenta, suscripción o permisos, ni se inició ni aceptó un viaje.

## Evidencia comprobada

- La pantalla inicial muestra Panel de control, México, un botón Play y **Método: lectura de pantalla**. Se observan filtros por hora y por kilómetro.
- Su manifiesto declara un servicio de accesibilidad `ScreenReaderService` y, por separado, `ScreenshotService` con tipo de primer plano `mediaProjection`.
- La configuración de accesibilidad declara `canRetrieveWindowContent=true` y **`canTakeScreenshot=true`**; atiende cambios de ventana/contenido y declara un timeout de 1000 ms.
- La inspección puntual de las llamadas compiladas del lector confirma una llamada a la API pública **`AccessibilityService.takeScreenshot`**.
- El APK incluye los componentes de reconocimiento de texto de ML Kit.

Esto no equivale a conocer su código fuente original, sus fórmulas privadas, todas sus pantallas ni su efectividad con cada plataforma. No se ha reproducido una lectura de oferta en vivo dentro de Ruta Rentable durante esta inspección. Los nombres de componentes y la presencia de bibliotecas no prueban que todas sus funciones estén activas.

## Diferencia pertinente para Conviene

La implementación inicial de Conviene leía nodos de accesibilidad y ofrecía OCR mediante MediaProjection en una sesión manual independiente. No usaba la captura visual que Android ofrece al propio servicio de accesibilidad.

La API `AccessibilityService.takeScreenshot` está disponible desde Android 11 / API 30 y requiere declarar la capacidad correspondiente. Se verificó con la documentación oficial:

https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshot(int,java.util.concurrent.Executor,android.accessibilityservice.AccessibilityService.TakeScreenshotCallback)

Conviene incorpora ahora esa API para teléfonos compatibles. La captura se condiciona a radar activo, permiso vigente, pantalla encendida, acceso autorizado y una plataforma habilitada en primer plano. El texto de nodos sigue disponible y ambos orígenes de imágenes usan el mismo OCR local. MediaProjection se conserva como alternativa y para Android 8–10.

La actualización también prioriza la ventana enfocada, incluidas ventanas emergentes de sistema. En el teléfono se observó que DiDi presenta ofertas mediante una ventana emergente `APPLICATION_OVERLAY`; limitar la selección a ventanas de tipo aplicación no cubría todos los casos reales.

## Activación tras actualizar

1. Instalar el nuevo APK de Conviene.
2. En los ajustes de accesibilidad de Android, desactivar y volver a activar **Conviene: lectura de ofertas** para cargar la nueva capacidad de capturas. Leer y aceptar la explicación del sistema.
3. Abrir Conviene y comprobar **Captura por accesibilidad habilitada**.
4. Iniciar el radar y volver a una plataforma habilitada. No hace falta iniciar además la alternativa MediaProjection si la captura de accesibilidad funciona.
5. Consultar **Lectura** para distinguir espera de plataforma, procesamiento de imagen, líneas reconocidas y rechazos de Android.

Las imágenes se procesan en memoria, no se guardan ni se envían al servidor. La nueva capacidad sigue requiriendo la autorización de accesibilidad del usuario; no evita permisos ni límites de captura de Android.

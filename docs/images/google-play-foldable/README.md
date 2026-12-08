# Capturas para los formatos de plegables de Google Play

Capturas PNG de Conviene 1.0.2/código 3 ejecutándose en un emulador Android 36 aislado. Se utilizaron tamaños de pantalla emulados; no se estiraron capturas del teléfono ni se generó la interfaz con IA. Esto no acredita pruebas de bisagra o cambio de postura en hardware físico.

| Archivo | Tamaño | Relación | Pantalla |
| --- | --- | --- | --- |
| `01-abierto-1x1.png` | 1600 × 1600 | 1:1 | Finanzas |
| `02-abierto-4x3.png` | 1600 × 1200 | 4:3 | Vehículo y reglas |
| `03-exterior-10x16.png` | 1000 × 1600 | 10:16 | Finanzas |

Todos los archivos están por debajo de 8 MB. Descomprimir `conviene-plegables.zip` y subir sus tres PNG, no el ZIP, al apartado de plegables de Play Console.

Origen reproducible: `StoreScreenshotsTest.captureAtCurrentDisplaySize`, con cuenta de prueba local sin compras, contribución desactivada y sin datos personales. Ejecutado exclusivamente en `emulator-5560` mediante servidor ADB aislado en puerto 5038. Parámetros: `capturePage=history/settings` y nombre de captura; tamaños configurados con `wm size` y densidades 320/240/260.

Las capturas de teléfono actualizadas están en `../google-play-phone-v2/`. Sustituyen a las composiciones anteriores de `../google-play-phone/`, que usaban una interfaz antigua del repositorio.

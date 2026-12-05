# UI limpia de Conviene

Referencia: `ui_reference.html`. Validación local: 3 de diciembre de 2026.

## Resultado

- Tema oscuro fijo con los colores semánticos solicitados, tarjetas de 24 dp e inputs de 12–16 dp.
- Cuatro destinos: Radar, Finanzas, Mercado/Auto y Reglas. Premium se abre desde la cabecera en una hoja inferior.
- Radar: control Play/Stop de 64 dp, permisos en una hoja, meta diaria y jornada. Los registros de viaje, gasto y bono conservan el guardado existente dentro de BottomSheets.
- Finanzas: períodos existentes, utilidad estimada y caja separadas, gráfica Canvas de siete días y filtros. Se conserva también el período personalizado y el historial de ofertas.
- Mercado: referencias comparables por plataforma y ciudad. Aplicar requiere confirmación; modifica solo mínimos verdes disponibles, conserva ámbar y utiliza `saveConfig`. Sin datos comparables no se inventan cifras ni se habilita aplicar.
- Reglas: cuatro acordeones y guardado con confirmación. Ajustes avanzados y Cuenta/estadísticas están en el menú de tres puntos. Se mantienen preferencias inDrive, duración del overlay, borrador y recuperación de configuración. Los km diarios son opcionales; no se reactiva el cálculo anterior de mínimos por distancia estimada.

## Límites preservados

`AppViewModel.kt`, los servicios de Accesibilidad/OCR/Overlay, Room/DataStore, la autenticación, core y servidor no se modificaron. Se compararon SHA-256 de 69 archivos protegidos antes/después: ninguna diferencia. El cuerpo del callback de guardado de registros es idéntico al anterior.

La migración mantiene el flujo original de cuenta pendiente: el icono abre información cuando la cuenta ya está vinculada, sin fingir que se han detectado datos ni modificar Clerk. Los avisos explícitos de consentimiento siguen intactos.

## Evidencia

Compilación del APK y APK de instrumentación correctas. 23 pruebas unitarias Android y 27 pruebas instrumentadas aprobadas; estas últimas ejecutadas en `emulator-5560` en 142.439 s. Lint: cero errores y 38 advertencias existentes. Las pruebas cubren simulación, retirada/aceptación del consentimiento, preferencias inDrive, acceso manual/dev, persistencia, gastos y aplicación confirmada de referencias.

Capturas con datos sintéticos y contribución desactivada:

- [Radar](images/clean-ui-radar.png)
- [Finanzas](images/clean-ui-finances.png)
- [Mercado/Auto](images/clean-ui-market.png)
- [Reglas](images/clean-ui-rules.png)
- [Premium](images/clean-ui-premium.png)

No son evidencia de ofertas reales ni de conexión autenticada a producción. No se operó el teléfono del conductor ni se aplicaron migraciones remotas. APK: `app/build/outputs/apk/debug/app-debug.apk`.

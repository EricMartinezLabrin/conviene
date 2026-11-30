# Evidencia pendiente para validar Conviene

La implementación Kotlin ya existe. No necesitamos otra propuesta de arquitectura ni nuevas descripciones basadas en fichas de tiendas. Necesitamos evidencia de las ofertas reales para ajustar y validar los parsers.

Ya recibimos dos capturas de **DiDi México** con ofertas de $51.50 y $36.02, sus desgloses y ambos tramos. Esos formatos están cubiertos con pruebas de transcripción; no hace falta volver a solicitarlos. Sigue pendiente el árbol de accesibilidad, confirmar el resultado en vivo y cubrir los demás escenarios.

También recibimos **Pon Tu Precio** ($76.90 con contraofertas) y **Centro de viajes** (tarjetas de $72.55 y $76.90). Ya se especificó usar el importe de Aceptar y evaluar cada tarjeta por separado con un marcador a su altura. No vuelvas a solicitar estas capturas; se necesitan nodos reales y confirmación en vivo de estos flujos.

También recibimos tres capturas de **UberX México**: Radar de solicitud de viaje y tarjetas normales con “Me interesa”, de $53.73, $58.70 y $45.50. El parser ya separa la tarifa total del `$/km est.` e interpreta ambos tramos. Totales esperados: 9.7 km / 27 min; 10.5 km / 28 min; 5.0 km / 16 min. No hace falta volver a pedir estas capturas. Faltan los nodos de accesibilidad reales, metadatos de versión/paquete y la comprobación en vivo con el APK actualizado; otros tipos de producto de Uber siguen pendientes.

## Combinaciones

- México: Uber, DiDi e inDrive.
- Chile: Uber e inDrive.

Para cada una entrega versión de la plataforma, identificador real del paquete, Android, idioma y fecha de prueba. Adjunta capturas anonimizadas y transcripciones exactas; si puedes inspeccionar accesibilidad, incluye texto, contentDescription, viewId, límites y estructura de nodos.

## Muestras por combinación

1. Oferta completa: tarifa, distancia/tiempo de recogida y distancia/tiempo del trayecto.
2. Recogida en metros y duración superior a una hora.
3. Oferta sin distancia o tiempo de alguno de los segmentos.
4. Varios importes: total, bono, propina, peaje o saldo; identifica cuál representa lo recibido por el conductor y si descuenta comisión.
5. Cambio de precio/distancia antes de aceptar.
6. Dos ofertas distintas con importes y métricas iguales, indicando cómo distinguir su aparición.
7. Aceptación, inicio, finalización y cancelación, con sus señales de pantalla observables.
8. Pantallas negativas: mapa sin oferta, saldo, resumen, chat y detalle de viaje terminado.

En cada muestra indica el resultado esperado de extracción. No asumas que la primera distancia es recogida ni que el importe mayor es la tarifa. No compartas nombres, teléfonos, direcciones o identificadores de pasajeros.

Si no tienes acceso real, declara la combinación como pendiente. No inventes capturas, nodos, compatibilidad ni resultados; la documentación pública no sustituye estas pruebas.

Las reglas de negocio de Conviene ya están definidas en README: ambas condiciones para amarillo, utilidad estimada separada de caja y confirmación manual de ingreso final. No necesitamos inferir las fórmulas privadas de Ruta Rentable.

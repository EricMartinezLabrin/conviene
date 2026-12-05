# Información y validación externa para habilitar Conviene

El código local está preparado; completar estos datos sin compartir secretos en chats ni subirlos a Git.

1. **Clerk:** confirmar instancia del titular y sus métodos de acceso; proporcionar clave publicable Android/web, issuer exacto y, si se configura, audiencia. Identificar los sujetos `user_…` de administradores y lectores. Configurar Native API, huellas de firma y callbacks/orígenes. Validar ingreso, cierre y revocación real con dos cuentas de prueba.
2. **Despliegue:** dominio HTTPS de API y panel, hosting elegido y PostgreSQL de staging. Autorizar por separado respaldo y migraciones. El operador debe configurar secretos directamente en el entorno: credenciales PostgreSQL, HMAC, Google Play y Pub/Sub. No copiarlos en este archivo.
3. **Privacidad:** nombre legal y país del responsable, contacto de privacidad, URL pública y eliminación de cuenta, plazos aprobados, proveedores/subencargados y revisión jurídica de México y Chile. Resolver el tratamiento de agregados históricos ante solicitudes de eliminación antes de recopilar datos reales.
4. **Referencias nacionales:** para cada cifra propuesta entregar país/moneda, plataforma, servicio, base de pago, indicador, población, muestra, fechas, metodología, fuente HTTPS y límites de comparabilidad. Un dato de ingresos de jornada no sustituye una tarifa de oferta por hora. Sin evidencia se admite únicamente simulación provisional.
5. **Plataformas reales:** prueba voluntaria posterior con ofertas anonimizadas y nodos de accesibilidad de versiones actuales. Las pruebas sintéticas y del emulador no acreditan lectura en vivo de todas las combinaciones de país/plataforma.
6. **Publicación:** instancia Clerk de producción, firma, productos Google Play, política actualizada y divulgación de datos/SDK. Configurar cuenta de revisión y ruta de eliminación de cuenta exigidas por la tienda. No se certifica aprobación de Google Play desde compilación local.

Gemini puede ayudar a describir decisiones y recopilar documentación pública; no debe inventar capturas, muestras, cifras nacionales, resultados de pruebas ni autorizaciones del titular.

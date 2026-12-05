# Atención de solicitudes de eliminación de Conviene

La landing incluye `/eliminar-cuenta/`: prepara un correo al canal configurado en `PUBLIC_SUPPORT_EMAIL`, sin exigir instalar la app. No envía formularios a un servidor ni elimina datos automáticamente. Antes de publicar, el titular debe tener un buzón operativo, responsables de atención y plazos definidos en `landing/src/legal-policy.mjs`.

## Procedimiento operativo

1. Registrar la solicitud con acceso restringido y confirmar recepción según el plazo publicado. Verificar titularidad con la información mínima necesaria y ofrecer una alternativa si ya no se tiene acceso al correo. Nunca pedir contraseñas, códigos de sesión, capturas de pasajeros ni tokens de compra.
2. Antes de eliminar la identidad en Clerk, identificar el sujeto `user_…` correcto y los registros asociados. Una coincidencia de nombre no basta. No borrar por aproximación ni afectar otras cuentas.
3. Revisar aportaciones, consentimientos, registros comerciales y resúmenes que puedan permitir identificación. `MarketStore.deleteContributions` borra originales y marca resúmenes para reconstrucción, pero no es una eliminación integral. Los históricos sin originales requieren revisión específica; no afirmar que son anónimos ni quedan exentos automáticamente.
4. Evaluar las obligaciones de conservación de ventas, auditoría y verificaciones. La verificación de Play almacena hash del token y no tiene un vínculo directo con el sujeto Clerk; no prometer localizarla por correo. Identificar registros mediante un procedimiento seguro sin solicitar el token secreto.
5. Obtener autorización antes de acciones persistentes en la base o Clerk. Ejecutar un procedimiento dirigido a esa cuenta y verificar el resultado; no borrar esquemas o volúmenes. Eliminar Clerk por sí solo no limpia PostgreSQL.
6. Revocar sesiones y eliminar la identidad de Clerk después de coordinar los registros asociados. Explicar que el historial local no se borra a distancia y que borrar datos de Android afecta todas las cuentas locales de esa instalación.
7. Informar del resultado, las categorías conservadas, el motivo y el periodo aplicable. Aplicar la política de respaldos para que una restauración no reintroduzca datos ya eliminados sin volver a atender la solicitud.

La cancelación de Google Play se gestiona por separado. No condicionar la solicitud a comprar, mantener la app instalada o tener suscripción activa. No afirmar que eliminar la cuenta produce un reembolso.

## Límites actuales

- Android elimina aportaciones, pero no tiene un botón dedicado a iniciar la eliminación integral. Añadir un enlace visible a esta página desde Cuenta y estadísticas en una tarea Android que respete `DESIGN.md`.
- No existe un endpoint integral ni una automatización que coordine Clerk, mercado y registros comerciales. El canal requiere atención real del operador y un procedimiento autorizado.
- Completar conservación, atención de derechos, alojamiento y transferencias. `check:launch` falla mientras falten estos textos o los datos del responsable.

Esta tarea creó páginas y documentación. No envió correos, eliminó usuarios ni modificó bases.

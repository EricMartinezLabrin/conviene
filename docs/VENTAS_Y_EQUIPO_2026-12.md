# Actualización de equipo y ventas

## Actualización

1. Respaldar PostgreSQL con el procedimiento habitual. Desplegar primero **server** y después **admin**. El arranque del servidor aplica la migración aditiva **V10__app_accounts.sql**: agrega una marca de perfil de app y tres índices; no elimina datos ni modifica regalos históricos.
2. No hace falta una nueva versión Android: se usa el envío de perfil que la app ya realiza. Los miembros anteriores mostrarán **uso sin confirmar** hasta que su app vuelva a sincronizar el perfil; no equivale a afirmar que nunca la hayan utilizado.
3. En **Equipo → Invitar miembro**, probar tanto un correo nuevo como una cuenta existente. Para esta última marcar **La persona ya tiene una cuenta en Conviene**. No se envía invitación de registro a una cuenta existente. Verificar país, rango y superior, y que no cambie su cartera.
4. En **Ventas y regalos**, buscar un cliente por correo completo y registrar una venta de prueba autorizada. Probar un cliente de otro vendedor: la cartera debe conservarse y el cobro pertenecer al operador que lo registra. Si el correo no existe, enviar invitación y comprobar que no se concede acceso ni se registra dinero antes de confirmar una venta tras el registro.
5. Intentar regalar 31 días: debe rechazarse. Un regalo de 30 días y una venta pagada de más de 30 días siguen permitidos.
6. En **Estadísticas de ventas**, comprobar el país del líder, la exclusión de ventas de superadmin, y combinar los filtros de país/miembro y **Ignorar mis ventas** como superadmin. No se suman monedas distintas ni registros anulados.

## Validación local

- Suite del servidor: **49 aprobadas, 1 carga opcional omitida**, sin fallos. PostgreSQL temporal y aislado en `127.0.0.1:55442`, base `conviene_test_sales`: 20 casos comerciales, incluyendo equipo, correo, cartera, límite de regalos y estadísticas de más de 100 ventas. Paquete `:server:installDist` generado.
- Pruebas HTTP: autorización, rechazo de país ajeno, restricción de vendedores, búsqueda exacta y límite de regalos.
- Frontend: **11 pruebas aprobadas** de API y permisos de navegación; compilación TypeScript/Vite aprobada.
- Navegador con cuentas y API simuladas: miembro existente, venta a otra cartera, invitación desde la venta, límite de regalo y filtros de estadísticas en escritorio y móvil. No acredita envío real de correo ni acceso real de una cuenta de producción.

Capturas con datos sintéticos: [estadísticas del superadmin](images/admin-sales-statistics-superadmin.png), [estadísticas del líder en móvil](images/admin-sales-statistics-leader.png), [invitación desde una venta en móvil](images/admin-sales-email-leader.png).

Esta entrega no publica ni despliega, no aplica migraciones a producción y no registra ventas ni envía correos reales.

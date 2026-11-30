# Configuración externa: inventario y preparación

Inventario del 30-11-2026 con los accesos disponibles en la revisión. Nada de lo indicado como «candidato» está decidido:
titular, URLs, dominio de la API y precios los confirma el titular.

## Inventario

| Elemento | Encontrado | Estado |
| --- | --- | --- |
| Play Console | Sin sesión ni credenciales disponibles en la revisión | **Desconocido**: confirmar si la app o la cuenta de desarrollador ya existen |
| Google Cloud / cuenta de servicio | No hay credenciales en el repo ni en el equipo de revisión | Pendiente |
| Secretos, variables y entornos de GitHub | Ninguno configurado en este repositorio | Correcto para el estado actual |
| Dominio del paquete (`com.fadetechs` → `fadetechs.com`) | Activo, DNS en Cloudflare, sitio Astro del repositorio `Fade-Techs-Landing` | **Candidato** para alojar la política |
| Política general en `fadetechs.com/privacy/` | Política de Fade Technologies (16-11-2026) con responsable y contacto; indica que los productos con aviso específico se rigen por él | No cubre Conviene: falta un aviso propio |
| Página de eliminación `fadetechs.com/delete/` | Existe, para datos de Fade Technologies | Útil si Data safety la pide |
| `fadetechs.com/conviene…`, `api.`/`conviene.` | No existen (404 / sin DNS) | Pendiente de decisión |
| Servidor de suscripciones | No hay despliegue de Conviene | Pendiente: elegir destino con disco y respaldos suficientes |
| Imagen Docker del servidor | `server/Dockerfile` construye (ver VALIDACION.md) | Lista para un despliegue |

## Preparación, en orden

1. **Titular y cuenta.** Confirmar titular legal, tipo de cuenta de Play (personal/organización), verificación de
   desarrollador y correo de soporte. Si el titular es Fade Technologies, la política general ya identifica responsable y contacto.
2. **Política de Conviene.** Completar [PRIVACIDAD_BORRADOR.md](PRIVACIDAD_BORRADOR.md) y publicarla como página propia
   (por ejemplo, una página legal más del sitio Astro, con el mismo `LegalLayout`). La URL elegida se pasa a la app con
   `-PprivacyPolicyUrl` y se registra en Play Console.
3. **Dominio de la API.** Elegir subdominio HTTPS y destino. Registro DNS en Cloudflare hacia el servidor; TLS válido.
4. **Servidor** (Dokploy u otro, ver [PRODUCCION.md](PRODUCCION.md)):
   - Aplicación Docker: `server/Dockerfile`, contexto raíz del repo, puerto 8080, comprobación `GET /health`.
   - PostgreSQL 17 con volumen persistente y respaldo programado **antes** de abrir tráfico.
   - Variables: `JDBC_URL`, `DB_USER`, `DB_PASSWORD`, `PUBSUB_AUDIENCE` (`https://<api>/v1/google/rtdn`),
     `PUBSUB_SERVICE_ACCOUNT`, `GOOGLE_APPLICATION_CREDENTIALS` apuntando a un archivo montado en solo lectura.
   - Proxy: cuerpo ≤ 32 KiB, límite de solicitudes en `/v1/purchases/verify`, sin registrar cuerpos ni `Authorization`.
5. **Google Cloud.** Habilitar Android Developer API; cuenta de servicio con permisos mínimos en Play Console;
   tema Pub/Sub con publicación para `google-play-developer-notifications@system.gserviceaccount.com`; suscripción push
   OIDC al endpoint RTDN.
6. **Play Console.** Crear la app `com.fadetechs.conviene`; producto `conviene_premium` con planes `monthly`/`annual`,
   precios MX/CL y prueba de 7 días; RTDN; declaraciones ([accesibilidad y FGS](JUSTIFICACION_FGS.md)), Data safety,
   ficha e instrucciones para el revisor; testers de licencia y pista interna.
7. **Primer AAB firmado.**
   `./gradlew :app:bundleRelease -PbillingApiUrl=https://<api> -PprivacyPolicyUrl=https://<política>` con la clave de
   subida fuera del repo y Play App Signing. Instalar desde la pista interna y probar compra, prueba, restauración,
   cancelación, vencimiento y RTDN con cuentas tester.

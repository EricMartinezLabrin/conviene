# Desplegar el panel administrador en Dokploy

El panel es una aplicación independiente de la API. Su imagen compila React/Vite con pnpm y sirve solo archivos estáticos mediante Nginx sin root. No incluye PostgreSQL ni inicia el servidor Kotlin.

## 1. Crear la aplicación

En el mismo proyecto de Dokploy, crear otra **Application** para el administrador y conectar el repositorio de Conviene y la rama que contiene estos archivos.

| Configuración | Valor |
| --- | --- |
| Build Type | Dockerfile |
| Dockerfile Path | `admin/Dockerfile` |
| Docker Context Path | `.` (raíz del repositorio) |
| Puerto interno del dominio | `8080` |
| Ruta pública | `/` |
| HTTPS del dominio | Habilitado |
| Comando de arranque | Predeterminado de la imagen; no usar `pnpm dev` |

Mantener el contexto en la raíz: las instrucciones `COPY` usan rutas `admin/...`. No elegir `server/Dockerfile` para este servicio.

## 2. Configurar argumentos de construcción

Pasar ambos valores como **Build Arguments** de Docker. No basta con añadir variables de ejecución al contenedor Nginx después de construirlo.

```dotenv
VITE_API_BASE_URL=https://conviene-server-gn2kze-52da9a-192-99-168-116.sslip.io
VITE_CLERK_PUBLISHABLE_KEY=pk_test_TU_CLAVE_PUBLICA
```

La clave pública actual está en `admin/.env.local`; copiar solo el valor de `VITE_CLERK_PUBLISHABLE_KEY`. Usar `pk_live_...` de la instancia de producción cuando corresponda. Ambas variables son públicas y quedan dentro del JavaScript del navegador. No pasar `DB_PASSWORD`, `JDBC_URL`, claves `sk_`, JSON de Google ni tokens de sesión.

El Dockerfile verifica que la clave tenga prefijo público y que la API use HTTPS. `admin/.env.local` no se copia a la imagen. Si cambia cualquiera de estas variables, **reconstruir y desplegar**: reiniciar Nginx no cambia el JavaScript compilado.

Ejemplo equivalente desde la raíz, con Docker instalado:

```powershell
docker build -f admin/Dockerfile `
  --build-arg VITE_API_BASE_URL=https://conviene-server-gn2kze-52da9a-192-99-168-116.sslip.io `
  --build-arg VITE_CLERK_PUBLISHABLE_KEY=pk_test_TU_CLAVE_PUBLICA `
  -t conviene-admin .
docker run --rm -p 8081:8080 conviene-admin
```

## 3. Autorizar el dominio del panel en la API

En el **servicio backend**, añadir el origen HTTPS real del panel, sin ruta ni barra final, a ambas listas:

```dotenv
ADMIN_ORIGINS=http://localhost:5173,http://127.0.0.1:5173,https://TU_DOMINIO_ADMIN
CLERK_AUTHORIZED_PARTIES=http://localhost:5173,http://127.0.0.1:5173,https://TU_DOMINIO_ADMIN
```

Guardar y aplicar la configuración del backend. Mantener el emisor Clerk correspondiente a la clave pública del panel. Registrar también el dominio/callback en Clerk si lo requiere el método de acceso elegido. El dominio del panel y el dominio de la API son distintos; la app Android sigue conectándose al de la API.

## 4. Comprobar el despliegue

1. Abrir `https://TU_DOMINIO_ADMIN/health`: debe responder `ok`.
2. Abrir `/`: debe aparecer el inicio de sesión. Las rutas SPA también devuelven `index.html`; los assets inexistentes devuelven 404.
3. Verificar `/health` de la API: debe responder 200; un panel saludable no acredita que su backend funcione.
4. Iniciar sesión como superadmin y consultar ventas/estadísticas; probar cada rango con cuentas propias. La salud de Nginx no comprueba Clerk, CORS ni los permisos del usuario.

No se añaden ventas ni se ejecutan migraciones al construir o arrancar este contenedor. Las operaciones comerciales usan la API protegida y los permisos documentados en [CONTRATO_ADMIN.md](CONTRATO_ADMIN.md).

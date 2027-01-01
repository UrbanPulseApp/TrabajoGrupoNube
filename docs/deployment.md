# Guía de empaquetado y ejecución - UrbanPulse

`docker-compose.yml` levanta por defecto solo PostgreSQL. Con perfiles levanta también el monolito, el proxy de entrada, los microservicios de la iteración 2, sus bases de datos, el broker y la caché (ver [development.md §2.6](development.md#26-arquitectura-completa-con-docker-compose-iteración-2)).

Para encender la aplicación entera con Docker basta con `docker compose --profile app up -d --build` y abrir `http://localhost:8000` (ver la [puesta en marcha](../README.md#puesta-en-marcha)). La preparación del entorno para programar está en [development.md](development.md).

## Empaquetado

```bash
cd backend
mvn clean package -DskipTests

cd ../frontend
npm install
npm run build
```

Spring Boot produce el JAR en `backend/target/` y Vite genera los recursos en `frontend/dist/`.

## Imágenes Docker

| Imagen | Dockerfile | Contexto | Contenido |
|---|---|---|---|
| `urbanpulse/backend` | `docker/spring-boot.Dockerfile` | `backend/` | JAR del monolito sobre `eclipse-temurin:11-jre-alpine`, usuario sin privilegios. |
| `urbanpulse/audit-service`, `urbanpulse/context-service` | `docker/spring-boot.Dockerfile` | `audit-service/`, `context-service/` | Igual, para cada microservicio. |
| `urbanpulse/proxy` | `docker/proxy/Dockerfile` | `frontend/` | Build de la SPA servido por Nginx, con las rutas de `docker/proxy/nginx.conf`. |

Las imágenes Spring Boot se construyen en dos etapas: Maven compila el JAR (sin tests, que ya pasan en CI) y la imagen final solo lleva el JRE y el JAR. La JVM usa como máximo el 75 % de la memoria del contenedor (`-XX:MaxRAMPercentage=75`).

```bash
docker compose --profile full build      # construir todas las imágenes
```

El proxy cumple la regla de la SPA descrita abajo (devuelve `index.html` para las rutas del navegador) y admite subidas de hasta 11 MB, el mismo límite que el backend. En local sirve HTTP; para un despliegue expuesto habría que añadirle TLS ([ADR-18](adr/ADR-18-proxy-entrada-servicios.md)).

El frontend es una SPA con rutas del navegador (`/incidencias/:id`, `/reportar`, `/historico`…). El servidor que publique `frontend/dist/` debe devolver `index.html` para cualquier ruta que no sea un archivo existente ni empiece por `/api`; de lo contrario, recargar o compartir un enlace a una incidencia daría un 404.

## Despliegue y seguridad

La API usa sesiones HttpOnly y protección CSRF. En producción debe servirse detrás de HTTPS para proteger las credenciales y cookies durante el transporte. Configura un administrador inicial mediante secretos de entorno; no guardes esas credenciales en Git ni dejes cuentas predeterminadas. Ten en cuenta que, si la tabla de usuarios está vacía al arrancar, el backend carga los usuarios de prueba de `data/initial-data.json`, cuyas contraseñas están en el repositorio. Es suficiente para el proyecto de la asignatura; si alguna vez se desplegara de verdad, habría que desactivar esa carga ([ADR-12](adr/ADR-12-autenticacion-multirol-bcrypt-rbac.md)).

**No actives `URBANPULSE_DEMO_LOGIN_ENABLED` en un despliegue accesible desde fuera.** Habilita el acceso rápido por rol del login, que permite entrar con cualquier rol, también `ADMIN`, sin contraseña. Está desactivado por defecto; si se activa, el backend lo avisa en el log al arrancar.

Los PDF y adjuntos locales anteriores a ADR-15 se guardan en `uploads/attachments` relativo al directorio desde el que se inicia el backend. Configura `ATTACHMENTS_DIRECTORY` con una ruta persistente, móntala con permisos de escritura y respalda esos archivos junto con PostgreSQL. Las imágenes nuevas se suben a Cloudinary; configura `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` y `CLOUDINARY_API_SECRET` como secretos del backend. Nunca los incluyas en Git ni en el frontend. La política de acceso, retención y datos personales de imágenes sigue pendiente de validación; no habilites el servicio en un despliegue público hasta acordarla. La base de datos y el almacén local se respaldan por separado.

Redis guarda los indicadores del panel ([ADR-38](adr/ADR-38-cache-indicadores-panel-redis.md)) y se configura con `REDIS_HOST`, `REDIS_PORT` y `DASHBOARD_CACHE_TTL`. No tiene contraseña: no lo publiques fuera de la red interna. No hace falta respaldarlo.

Las operaciones de cambio de estado y asignación están protegidas por rol.

Spring Boot Actuator solo expone `/actuator/health` (sin detalles), útil para las comprobaciones de disponibilidad del contenedor o del balanceador. El resto de rutas `/actuator/**` exige rol `ADMIN`. No actives el perfil `k6` en producción: publica sin autenticación las métricas para Prometheus y solo está pensado para las pruebas de carga locales ([ADR-13](adr/ADR-13-observabilidad-local-actuator-prometheus.md)).

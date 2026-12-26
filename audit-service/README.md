# audit-service

Microservicio de auditoría de UrbanPulse (F5, [#129](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/129)). Es un proyecto Maven independiente (Java 11, Spring Boot 2.6) con su propia base de datos.

## Qué hace

* **Consume** de RabbitMQ los eventos de dominio de incidencias y cuentas ([ADR-34](../docs/adr/ADR-34-catalogo-esquema-eventos-auditoria.md), [ADR-35](../docs/adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md)). Un evento repetido (mismo `eventId`) se guarda una sola vez.
* **Guarda** cada evento en `audit_events`, una tabla de solo inserción, y mantiene la proyección `incident_status_history`, con el tiempo que pasa cada incidencia en cada estado ([ADR-36](../docs/adr/ADR-36-base-datos-auditoria-solo-insercion.md)).
* **Ofrece** una API de solo lectura en `/api/audit`, para los roles `AUDITOR` y `ADMIN` ([ADR-37](../docs/adr/ADR-37-rol-auditor-autorizacion-microservicio.md)). El contrato está en [acuerdo-api.md](../docs/api/acuerdo-api.md#api-del-microservicio-de-auditoría-apiaudit).

**Si algo falla:** con la base de datos caída, el evento vuelve a la cola y se procesa cuando se recupera. Un mensaje no válido (JSON mal formado, campos obligatorios ausentes o versión no soportada) va a la cola de mensajes fallidos: `audit.incident-events.dlq` o `audit.user-events.dlq`.

## Variables de entorno

Fuera de Docker, el servicio lee `audit-service/.env` (no el `.env` de la raíz). Créalo a partir de [.env.example](.env.example); no se versiona. Las variables de entorno del sistema tienen prioridad.

| Variable | Valor de ejemplo | Para qué |
|---|---|---|
| `PORT` | `8082` | Puerto HTTP. |
| `AUDIT_DB_URL` | `jdbc:postgresql://localhost:5433/urbanpulse_audit` | Base de datos de auditoría. |
| `AUDIT_DB_USER`, `AUDIT_DB_PASSWORD` | `audit_app` | Usuario de la aplicación, con permisos mínimos. |
| `AUDIT_DB_OWNER_USER`, `AUDIT_DB_OWNER_PASSWORD` | `audit_owner` | Propietario del esquema; solo lo usan las migraciones Flyway. |
| `RABBIT_HOST`, `RABBIT_PORT` | `localhost`, `5672` | Broker. |
| `RABBIT_USER`, `RABBIT_PASSWORD` | `urbanpulse` | Credenciales del broker. |
| `JWT_PUBLIC_KEY` | *(vacía)* | Clave pública que valida los tokens del monolito ([ADR-17](../docs/adr/ADR-17-autenticacion-entre-servicios.md)). Vacía: el servicio arranca y consume eventos, pero la API responde `401` a todo. |

La pareja de claves se genera una vez, desde la raíz del repositorio y en Git Bash:

```bash
sh scripts/generate-jwt-keys.sh >> .env
```

Para arrancar desde el IDE, copia después **solo** `JWT_PUBLIC_KEY` a `audit-service/.env`. La clave privada es del monolito.

## Arranque con Docker Compose

Desde la raíz del repositorio:

```bash
docker compose --profile audit up -d --build
docker compose --profile audit ps                      # audit-db, rabbitmq y audit-service: healthy
docker compose --profile audit logs -f audit-service
docker compose --profile audit stop audit-service audit-db rabbitmq   # parar solo la auditoría
docker compose --profile audit down                    # parar y eliminar los contenedores; conserva los datos
```

El PostgreSQL del monolito no pertenece a ningún perfil, así que `up` también lo arranca y `down` también lo para. Si estás usando el monolito, para la auditoría con `stop`.

Aquí la configuración sale del `.env` de la raíz, no de `audit-service/.env`. El contenedor no publica su puerto en el equipo: a la API se llega por el proxy, que está en el perfil `app` (`--profile app --profile audit`), en `http://localhost:8000/api/audit/...`.

> **No uses `down -v`.** Puede borrar todos los volúmenes del proyecto, también la base de datos del monolito. Para borrar solo los datos de auditoría, con los contenedores parados: `docker volume rm trabajogruponube_audit_db_data`.

## Arranque desde el IDE

1. Levanta solo la base de datos (`localhost:5433`) y el broker (`localhost:5672`), desde la raíz:

   ```bash
   docker compose --profile audit up -d audit-db rabbitmq
   ```

   Si `audit-service` ya estaba en marcha en Docker, páralo con `docker compose --profile audit stop audit-service`: los dos se repartirían los mensajes de las colas.

2. Crea `audit-service/.env` a partir de `.env.example` y rellena `JWT_PUBLIC_KEY`.
3. Ejecuta `AuditServiceApplication` en el IDE, o bien:

   ```bash
   cd audit-service
   mvn spring-boot:run
   ```

El servicio queda en `http://localhost:8082`, con Swagger UI en `/swagger-ui.html`. Flyway aplica las migraciones al arrancar. Vite (`npm run dev`) reenvía `/api/audit` a ese puerto.

## Publicar un evento a mano

Sirve para probar el servicio sin el monolito. Arranca antes `audit-service`, que es quien crea los exchanges y las colas.

1. Entra en `http://localhost:15672` con el usuario `urbanpulse` (contraseña de desarrollo: `urbanpulse`, o la de `RABBIT_PASSWORD`).
2. En **Exchanges**, abre el exchange que corresponda y despliega **Publish message**.
3. Rellena **Routing key** con el tipo de evento y pega en **Payload** uno de los JSON de [src/test/resources/contracts](src/test/resources/contracts):

   | Exchange | Routing key | JSON | Resultado |
   |---|---|---|---|
   | `urbanpulse.incident-events` | `IncidentReported` | `incident-reported-v1.json` | Se guarda. |
   | `urbanpulse.incident-events` | `IncidentStatusChanged` | `incident-status-changed-v1.json` | Se guarda. |
   | `urbanpulse.user-events` | `UserAccountCreated` | `user-account-created-v1.json` | Se guarda. |
   | `urbanpulse.incident-events` | `IncidentStatusChanged` | `incident-status-changed-v99.json` | Versión no soportada: va a `audit.incident-events.dlq`. |

4. Pulsa **Publish message**. En los logs aparece `Audit event STORED`. Con el JSON de la versión 99 aparece `unsupported schemaVersion 99` y la traza de una excepción: es lo esperado.
5. Para ver un mensaje fallido, entra en **Queues and Streams**, abre `audit.incident-events.dlq`, despliega **Get messages** y pulsa **Get Message(s)**. Con el **Ack Mode** por defecto (`Nack message requeue true`), el mensaje sigue en la cola después de verlo.

Para publicar otra vez el mismo JSON, cambia su `eventId` por otro UUID; si no, se descarta (`Audit event DUPLICATE`). La clave no filtra nada, porque las colas reciben todos los mensajes de su exchange.

## Consultar la API con curl

El token lo emite el monolito a una cuenta `AUDITOR` o `ADMIN` y dura 5 minutos. Este ejemplo (Git Bash) usa el monolito y `audit-service` arrancados en el equipo, en los puertos 8080 y 8082. El monolito necesita `JWT_PRIVATE_KEY` en el `.env` de la raíz; sin ella, `POST /api/auth/tokens` responde `503`.

```bash
# 1. Inicia sesión en el monolito (cambia el correo y la contraseña)
curl -s -c cookies.txt -H "Content-Type: application/json" \
  -d '{"email":"auditor@example.com","password":"tu-contraseña"}' \
  http://localhost:8080/api/auth/login

# 2. Pide el token CSRF y, con él, el token de acceso
CSRF=$(curl -s -b cookies.txt -c cookies.txt http://localhost:8080/api/auth/csrf \
  | sed -E 's/.*"token":"([^"]+)".*/\1/')
TOKEN=$(curl -s -b cookies.txt -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $CSRF" \
  -d '{"audience":"urbanpulse-audit"}' http://localhost:8080/api/auth/tokens \
  | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')

# 3. Consulta los eventos
curl -s -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8082/api/audit/events?type=IncidentReported&page=0&size=20"

# 4. Consulta el historial de una incidencia (esta es la de los JSON de prueba)
curl -s -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8082/api/audit/incidents/a3d5c7e9-1f2b-4a6c-8e0d-5b7f9a1c3e10/history"

rm cookies.txt
```

Con todo en Docker (`docker compose --profile app --profile audit up -d --build`), cambia todas las direcciones por la del proxy, `http://localhost:8000`.

**Sin contraseña (solo en desarrollo):** con `URBANPULSE_DEMO_LOGIN_ENABLED=true` en el `.env` de la raíz y el monolito reiniciado, puedes entrar con la cuenta de prueba de `AUDITOR`. Sustituye el paso 1 por este, que sí necesita el token CSRF, y sigue con el paso 2:

```bash
CSRF=$(curl -s -c cookies.txt http://localhost:8080/api/auth/csrf \
  | sed -E 's/.*"token":"([^"]+)".*/\1/')
curl -s -b cookies.txt -c cookies.txt -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $CSRF" \
  -d '{"role":"AUDITOR"}' http://localhost:8080/api/auth/demo-login
```

Vuelve a ponerla en `false` al terminar: permite entrar con cualquier rol, también `ADMIN`.

`/actuator/health` es público; el resto de Actuator (`/actuator/prometheus`, `/actuator/metrics`) necesita un token de `ADMIN`.

## Reconstruir las proyecciones

El perfil `rebuild-projections` recalcula `incident_status_history` a partir de `audit_events` y termina. No usa RabbitMQ y se puede ejecutar con el servicio en marcha: si falla, se conserva la proyección anterior.

```bash
# En el equipo, desde audit-service/
mvn spring-boot:run "-Dspring-boot.run.profiles=rebuild-projections"

# Con Docker Compose, desde la raíz
docker compose --profile audit run --rm audit-service --spring.profiles.active=rebuild-projections
```

## Tests

```bash
mvn -B verify --file audit-service/pom.xml
```

**Necesitan Docker en marcha**, pero no el Compose: Testcontainers arranca su propio PostgreSQL y su propio RabbitMQ y los elimina al terminar. No tocan tus datos de desarrollo. `DatabaseOutageTest` tarda cerca de un minuto, porque pausa la base de datos y espera a que se agoten los reintentos.

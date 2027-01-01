# Guía de Desarrollo - UrbanPulse

Este documento describe los requisitos y pasos necesarios para preparar el entorno de desarrollo local y contribuir al proyecto.

---

## 1. Requisitos previos

Para trabajar con el proyecto es necesario disponer de:

* **Java**: OpenJDK **11** (versión fijada en `backend/pom.xml` y en la CI).
* **Build Tool**: Apache Maven **3.8+**.
* **Node.js**: **v18+** (ver `engines` en `frontend/package.json`) y `npm`.
* **Contenedores**: Docker y Docker Compose.
* **Control de versiones**: Git.

PostgreSQL **no** hace falta instalarlo en el equipo: se ejecuta mediante Docker Compose.

---

## 2. Preparación del entorno local

Los apartados 2.3 a 2.5 encienden la aplicación **para programar**: base de datos en Docker, y backend y frontend en tu equipo. Si solo quieres **mostrarla o probarla entera**, haz los apartados 2.1 y 2.2 y ejecuta `docker compose --profile app up -d --build`: queda en `http://localhost:8000` (ver [2.6](#26-arquitectura-completa-con-docker-compose-iteración-2)).

### 2.1. Clonar el repositorio

```bash
git clone https://github.com/UrbanPulseApp/TrabajoGrupoNube.git
cd TrabajoGrupoNube
```

### 2.2. Configurar variables de entorno

Copia el fichero de ejemplo para crear tu configuración local:

```bash
cp .env.example .env
```

Revisa las variables de `.env` y ajusta sus valores si fuera necesario. El fichero `.env` **no debe versionarse** (está en `.gitignore`); solo se versiona `.env.example` con valores de ejemplo.

`REPORT_GROUPING_RADIUS_METERS` es la distancia máxima, en metros, a la que un reporte se puede sumar a una incidencia existente (50 por defecto, [ADR-26](adr/ADR-26-criterio-modo-agrupacion-reportes.md)). Basta con cambiarlo en el backend: el formulario usa el mismo valor a través de la API.

### 2.3. Levantar la base de datos (PostgreSQL)

El proyecto usa `docker-compose.yml` para PostgreSQL 16:

```bash
docker compose up -d postgres
```

Comprobar el estado de los contenedores:

```bash
docker compose ps
```

Detener el entorno cuando termines:

```bash
docker compose down
```

### 2.4. Ejecutar el backend (Spring Boot)

Con la base de datos levantada:

```bash
cd backend
mvn spring-boot:run
```

El servidor quedará disponible en `http://localhost:8080`.

**Administrador inicial:** para crear el primer administrador, configura `URBANPULSE_ADMIN_EMAIL` y `URBANPULSE_ADMIN_PASSWORD` en las variables de entorno de la configuración de ejecución (p. ej. IntelliJ) antes de iniciar Spring. La contraseña debe tener **al menos 12 caracteres**. Si ambas variables están vacías, no se crea esa cuenta. Con la tabla de usuarios vacía, el backend carga además las cuentas de prueba de `backend/src/main/resources/data/initial-data.json`, una por rol, solo para desarrollo.

Para probar la subida de imágenes, copia `.env.example` como `.env` en la raíz del repositorio y rellena `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` y `CLOUDINARY_API_SECRET`. Spring Boot importa ese archivo local al iniciar, tanto si el directorio de trabajo es la raíz como si es `backend/`; también puedes definir las variables directamente en la configuración de ejecución de IntelliJ. Sin esas credenciales el backend arranca, pero la carga de imágenes devuelve 503; las subidas PDF y la lectura de adjuntos locales siguen disponibles. No guardes el API secret en Git ni en el frontend.

* Las cuentas ciudadanas se registran desde `/login`.
* El administrador crea cuentas de operador, técnico y analista mediante `POST /api/admin/users`.

**Acceso rápido por rol:** para probar la aplicación con cualquier rol sin escribir credenciales, pon `URBANPULSE_DEMO_LOGIN_ENABLED=true` en tu `.env` y reinicia el backend. En `/login` aparece el apartado **Acceso de prueba**, con un desplegable de roles. Usa la primera cuenta de cada rol de `backend/src/main/resources/data/initial-data.json`. Si tu base de datos es anterior a alguna de esas cuentas, el backend la crea al arrancar con una contraseña aleatoria, así que en ella solo se entra por el acceso rápido. Está desactivado por defecto y es solo para desarrollo o demostraciones ([ADR-12](adr/ADR-12-autenticacion-multirol-bcrypt-rbac.md)).

### 2.5. Ejecutar el frontend (React + Vite)

```bash
cd frontend
npm install
npm run dev
```

La página de acceso está en `http://localhost:5173/login`. El inicio de sesión se conserva en una **cookie de sesión `HttpOnly`**; las peticiones de escritura incluyen **protección CSRF**. Vite reenvía `/api` a `http://localhost:8080`.

El mapa histórico lee el CSV de GECOR incluido en `backend/src/main/resources/data/gecor/`, por lo que no necesita conexión a Internet ni configuración adicional.

Otros comandos disponibles en el frontend (definidos como scripts en `package.json`):

| Comando | Descripción |
|---|---|
| `npm run dev` | Servidor de desarrollo (Vite) |
| `npm run build` | Compila la build de producción |
| `npm run preview` | Sirve localmente la build de producción |

### 2.6. Arquitectura completa con Docker Compose (iteración 2)

`docker compose up -d` sigue levantando **solo PostgreSQL**, para trabajar como en los apartados anteriores. El resto de contenedores se activan con **perfiles**, para levantar solo lo que necesitas (equipos con poca memoria, riesgo R-6):

| Perfil | Contenedores | Para qué |
|---|---|---|
| *(ninguno)* | `postgres` | Desarrollo normal: backend desde el IDE y frontend con Vite. |
| `app` | `backend`, `redis` y `proxy` | Monolito y frontend en contenedores, detrás del proxy: `http://localhost:8000`. |
| `audit` | `audit-db`, `rabbitmq` y `audit-service` | Microservicio de auditoría (F5) y broker. |
| `context` | `context-db` y `context-service` | Microservicio de contexto externo (F4). |
| `full` | Todos los anteriores | Arquitectura completa de la iteración 2. |
| `observability` | `prometheus` y `grafana` | Pruebas de carga k6 ([ADR-13](adr/ADR-13-observabilidad-local-actuator-prometheus.md)). |

```bash
docker compose --profile app up -d --build      # monolito + proxy
docker compose --profile full up -d --build     # todo
docker compose --profile full ps                # estado y health checks
docker compose --profile full logs -f backend   # logs de un servicio
docker compose --profile full down              # parar (conserva los datos)
```

**Toda la aplicación con un solo comando:** añade `COMPOSE_PROFILES=app` a tu `.env` y `docker compose up -d --build` levantará la base de datos, el backend y el frontend en `http://localhost:8000`, sin escribir `--profile`. Para levantar solo PostgreSQL con esa línea activa, usa `docker compose up -d postgres`.

Se pueden combinar perfiles (`--profile app --profile audit`). `--build` vuelve a construir las imágenes con tu código actual; sin él se usa la última imagen construida.

**Puertos en tu equipo:**

| Servicio | Dirección | Notas |
|---|---|---|
| Proxy (SPA + API) | `http://localhost:8000` (`PROXY_PORT`) | Único punto de entrada del navegador ([ADR-18](adr/ADR-18-proxy-entrada-servicios.md)). |
| PostgreSQL del monolito | `localhost:5432` | Igual que antes. |
| BD de auditoría | `localhost:5433` | `urbanpulse_audit`; usuarios `audit_owner` y `audit_app`. |
| BD de contexto | `localhost:5434` | `urbanpulse_context`; usuarios `context_owner` y `context_app`. |
| RabbitMQ | `localhost:5672`, consola en `http://localhost:15672` | Usuario `RABBIT_USER` (por defecto `urbanpulse`). |

`backend`, `audit-service`, `context-service` y `redis` no se publican en el equipo: se accede a los dos primeros a través del proxy, y a F4 y a Redis solo los llama el monolito. Las bases de datos y RabbitMQ solo escuchan en `127.0.0.1`, para poder arrancar un servicio desde el IDE contra ellas.

**Caché del panel desde el IDE:** sin Redis, el backend calcula los indicadores en PostgreSQL y avisa en el log en cada consulta. Para probar la caché, arranca uno con `docker run --rm -p 127.0.0.1:6379:6379 redis:7-alpine`; para trabajar sin ella y sin avisos, pon `SPRING_CACHE_TYPE=none` en `.env`.

**Reglas para los servicios:**

* **Dentro de Compose, los servicios se llaman por su nombre** (`backend:8080`, `audit-db:5432`, `rabbitmq:5672`), nunca por `localhost`, que dentro de un contenedor es el propio contenedor. Por eso `docker-compose.yml` fija `DATABASE_URL` del backend en vez de tomar el de `.env`.
* **Imagen:** los tres servicios Spring Boot se construyen con el mismo `docker/spring-boot.Dockerfile`; solo necesitan un `pom.xml` en su carpeta (`backend/`, `audit-service/`, `context-service/`). El perfil `context` funciona en cuanto el código de su servicio esté en `main`.
* **Health check:** cada servicio debe responder `{"status":"UP"}` en `/actuator/health` sin autenticación, como el monolito. Compose espera a que la base de datos y el broker estén sanos antes de arrancar el servicio que depende de ellos.
* **Usuarios de base de datos:** `docker/postgres/init-service-roles.sh` crea en el primer arranque el propietario (`*_owner`, ejecuta las migraciones Flyway) y el usuario de la aplicación (`*_app`, sin permisos sobre tablas). Cada servicio concede los permisos de sus tablas en sus migraciones ([ADR-19](adr/ADR-19-base-datos-por-servicio-migraciones.md)).
* **Sin dependencias duras del monolito:** el backend arranca aunque Redis, F4 o el broker no estén levantados (degradación controlada, [ADR-33](adr/ADR-33-degradacion-controlada-contexto-externo.md), [ADR-35](adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md) y [ADR-38](adr/ADR-38-cache-indicadores-panel-redis.md)). Si `audit-service` no está levantado, el proxy responde 502 en `/api/audit/**` y el resto sigue funcionando.

**Borrar los datos de un servicio:** `docker compose --profile audit down -v` puede borrar **todos** los volúmenes del proyecto, también el de tu PostgreSQL del monolito. Para borrar solo uno, usa `docker volume rm trabajogruponube_audit_db_data` (con los contenedores parados). El script de usuarios solo se ejecuta cuando el volumen está vacío.

### 2.7. Eventos de auditoría en RabbitMQ

El monolito guarda los eventos de auditoría en la tabla `outbox_events` y los publica en RabbitMQ en segundo plano ([ADR-35](adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md); formato en el [contrato de la API](api/acuerdo-api.md#eventos-de-auditoría-que-publica-el-monolito)). Sin RabbitMQ funciona igual: los eventos quedan pendientes y en el log aparece `Audit event not published` en cada reintento. Si no necesitas el broker, pon `OUTBOX_RELAY_ENABLED=false` (§5).

**Ver los eventos en la consola:**

1. Levanta el broker y la auditoría con `docker compose --profile audit up -d --build` y arranca el backend.
2. Entra en `http://localhost:15672` con `RABBIT_USER` y `RABBIT_PASSWORD` (por defecto, `urbanpulse` los dos).
3. `audit-service` vacía su cola `audit.incident-events` enseguida, así que crea una propia para recibir una copia: en **Queues and Streams**, **Add a new queue**, llámala `debug.incident-events`.
4. Abre esa cola y, en **Bindings**, enlázala al exchange `urbanpulse.incident-events` con la **Routing key** `#`.
5. Crea una incidencia o cambia su estado. En la misma cola, despliega **Get messages** y pulsa **Get Message(s)**.
6. Al terminar, bórrala con **Delete Queue**. No la dejes sola: si la cola de la auditoría no existe, basta con la tuya para que el evento conste como publicado, y la auditoría no lo recibiría.

**Ver los eventos pendientes**, con el motivo del último fallo (`NO_ROUTE` significa que ninguna cola los recibe: falta arrancar `audit-service`):

```sql
SELECT event_type, created_at, attempts, next_attempt_at, last_error
FROM outbox_events WHERE published_at IS NULL ORDER BY created_at;
```

---

## 3. Pruebas y validación

Antes de abrir un Pull Request es obligatorio verificar que la suite pasa:

```bash
cd backend
mvn clean verify
```

`mvn verify` compila el proyecto, ejecuta las pruebas y realiza las comprobaciones de validación configuradas en el `pom.xml`.

Los tests necesitan el PostgreSQL de `docker compose up -d`, pero **no escriben en tus datos de desarrollo** (ADR-14):

* Se ejecutan con el perfil `test` (`backend/src/test/resources/application-test.properties`), que usa el esquema `urbanpulse_test` dentro de la base `urbanpulse`. El esquema se crea solo; la aplicación sigue usando `public`.
* Los tests que crean incidencias o asignaciones llevan `@Transactional` y se revierten al terminar.
* Si añades un test `@SpringBootTest`, declara siempre `@ActiveProfiles("test")`, y `@Transactional` si escribe datos.
* Flyway vacía y reconstruye `urbanpulse_test` desde `V1` cada vez que arranca un contexto de test, así que cada ejecución comprueba también que las migraciones funcionan desde cero. Puedes borrar el esquema cuando quieras con `DROP SCHEMA urbanpulse_test CASCADE;`.

### 3.1. Migraciones de base de datos (Flyway)

El esquema **no lo genera Hibernate**: lo definen migraciones SQL versionadas que aplica Flyway al arrancar (ADR-19). Hibernate solo comprueba que las entidades coinciden con las tablas (`spring.jpa.hibernate.ddl-auto=validate`). Si añades o cambias una entidad sin su migración, **el backend no arranca** y los tests fallan.

**Crear una migración:**

1. Crea un fichero en `backend/src/main/resources/db/migration` con el siguiente número libre: `V<n>__descripcion_en_snake_case.sql` (dos guiones bajos). Por ejemplo, `V2__create_reports.sql`.
2. Escribe SQL plano de PostgreSQL (`CREATE TABLE`, `ALTER TABLE`, `CREATE INDEX`, `INSERT ... SELECT` para migrar datos). No uses sintaxis propia de Flyway ni migraciones en Java.
3. Ajusta la entidad JPA para que coincida exactamente (nombres, tipos y nulabilidad).
4. Ejecuta `mvn test`: los tests aplican todas las migraciones en `urbanpulse_test` y validan las entidades.
5. Arranca el backend: Flyway aplica la migración nueva sobre tu base de desarrollo.

**Reglas:**

* **Nunca modifiques una migración que ya esté en `main`.** Flyway guarda una suma de control de cada fichero aplicado y se niega a arrancar si cambia. Para corregir algo, crea otra migración.
* Si dos ramas usan el mismo número, la segunda en fusionarse debe renumerar la suya antes de entrar en `main`.
* Las migraciones de datos (por ejemplo, crear un `Report` por cada incidencia existente, F3) deben ser **idempotentes** y conservar los datos.
* La tabla `flyway_schema_history` registra qué versiones se han aplicado; no la edites a mano.

**Bases creadas antes de Flyway:** si tu base local ya tenía las tablas creadas por Hibernate, la primera vez que arranques el backend Flyway la marcará como versión 1 (`<< Flyway Baseline >>`) sin tocar los datos y aplicará solo las migraciones posteriores. Si tu esquema local se había desviado del de `main` (columnas sobrantes o tablas de pruebas), lo más sencillo es recrear la base con `docker compose down -v && docker compose up -d`; ten en cuenta que **esto borra tus datos locales**.

**Patrón para los microservicios (contexto externo y auditoría):** misma herramienta y misma convención, con su propia base y su propia carpeta `db/migration` (no se comparten migraciones entre servicios). Las migraciones se ejecutan con el usuario propietario del esquema y la aplicación con un usuario de privilegios mínimos:

```properties
spring.jpa.hibernate.ddl-auto=validate   # o none
spring.flyway.user=${<SERVICIO>_DB_OWNER_USER}
spring.flyway.password=${<SERVICIO>_DB_OWNER_PASSWORD}
spring.datasource.username=${<SERVICIO>_DB_USER}
```

En sus tests, cada servicio aísla su base según ADR-14 y aplica sus migraciones desde cero.

> Al arrancar aparece el aviso *"Flyway upgrade recommended: PostgreSQL 16 is newer than this version of Flyway"*. Spring Boot 2.6 incluye Flyway 8.0, que no está certificado para PostgreSQL 16, pero funciona con nuestras migraciones (ver ADR-19).

> La **integración continua** (`.github/workflows/ci.yml`) ejecuta exactamente `mvn -B verify --file backend/pom.xml` en cada Pull Request hacia `main`, levantando un PostgreSQL 16 como servicio y usando **JDK 11**. También ejecuta `mvn -B verify --file audit-service/pom.xml`, cuyos tests arrancan sus propios contenedores (ver [audit-service/README.md](../audit-service/README.md)). Si en local pasa `mvn verify` con JDK 11, debería pasar en CI.

---

## 4. Flujo de trabajo con Git

El flujo (ramas efímeras desde `main`, Conventional Commits y Pull Request con revisión) está descrito en **[CONTRIBUTING.md](../CONTRIBUTING.md)**.

---

## 5. Variables de entorno y secretos

* Las credenciales y valores dependientes del entorno **no** se incluyen en el código fuente.
* Se documentan las variables necesarias en `.env.example`; el `.env` real **nunca** se sube al repositorio. Para el entorno local, copia `.env.example` a `.env` y rellena allí los valores.
* Spring Boot importa el `.env` local como archivo de propiedades; las variables de entorno del sistema también se pueden usar y tienen prioridad.
* El administrador inicial se define con `URBANPULSE_ADMIN_EMAIL` y `URBANPULSE_ADMIN_PASSWORD` (contraseña ≥ 12 caracteres); no se versionan y no hay cuentas predeterminadas.
* **Claves de los tokens para los microservicios ([ADR-17](adr/ADR-17-autenticacion-entre-servicios.md)):** genera tu propia pareja con `sh scripts/generate-jwt-keys.sh >> .env` (necesita `openssl`, incluido en Git Bash). Añade `JWT_PRIVATE_KEY`, que solo lee el monolito, y `JWT_PUBLIC_KEY`, que leen la auditoría y el contexto externo. Sin ellas el monolito arranca igual, pero `POST /api/auth/tokens` responde `503`. No compartas ni subas la clave privada; si se filtra, genera otra pareja.
* **Eventos de auditoría ([ADR-35](adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md)):** `OUTBOX_RELAY_ENABLED` (por defecto `true`) activa el envío de los eventos a RabbitMQ; con `false` se guardan sin enviarse y se publican cuando vuelvas a activarlo. Se aplica al backend arrancado en tu equipo: `docker-compose.yml` no la pasa al contenedor. La conexión usa `RABBIT_HOST` (por defecto `localhost`), `RABBIT_PORT`, `RABBIT_USER` y `RABBIT_PASSWORD`.

---

## 6. Buenas prácticas

* Mantener `main` en estado estable.
* Una rama por funcionalidad/corrección/cambio relevante.
* Commits pequeños y descriptivos (Conventional Commits).
* Ejecutar `mvn clean verify` antes de subir cambios.
* Integrar siempre mediante Pull Request.
* No almacenar contraseñas, tokens ni credenciales en Git.
* Mantener actualizada la documentación cuando cambie el comportamiento o la configuración.
* **Trazabilidad (ADR-21):** no generes identificadores de petición propios. Para leer el `X-Request-ID` actual usa `RequestId.from(request)` o `RequestId.current()` (`com.urbanpulse.tracing`), y crea los clientes REST con `RestTemplateBuilder` (no con `new RestTemplate()`) para que reenvíen la cabecera. Busca en los logs por `requestId=<valor>` para seguir una petición.

---

## 7. Solución de problemas

### Aparecen miles de incidencias GECOR en «Explorar»

Las versiones anteriores al commit `47968d4` copiaban el histórico GECOR (5.000 filas) en la tabla `incidents`. Hoy el histórico se sirve solo desde el CSV por `/api/opendata/incidents` («Histórico municipal»), así que esas copias sobran en «Explorar» y en la analítica. Si tu base local las conserva, bórralas (todas comparten el mismo instante de inserción; compruébalo antes con el `SELECT`):

```sql
-- 1. Localiza el lote: debe devolver ~5000 filas con títulos tipo MlgF-…, 900-…, DIST-…
SELECT created_at, count(*) FROM incidents GROUP BY created_at HAVING count(*) > 100;

-- 2. Sustituye <instante> por el created_at obtenido y borra el lote con sus dependencias
BEGIN;
CREATE TEMP TABLE doomed AS SELECT id FROM incidents WHERE created_at = '<instante>';
DELETE FROM notifications         WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM attachments           WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM reports               WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM status_changes        WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM assignments           WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM external_observations WHERE urban_context_id IN (SELECT id FROM doomed);
DELETE FROM urban_contexts        WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM incidents             WHERE id IN (SELECT id FROM doomed);
COMMIT;
```

Ejecútalo con `docker exec -it urbanpulse-postgres psql -U postgres -d urbanpulse`.

> Los tests del backend (`@SpringBootTest`) usan la misma base de datos local, por lo que tras `mvn test` aparecen incidencias de prueba («Semáforo averiado», «Bache peligroso Alameda», «Farola rota en Soho»).

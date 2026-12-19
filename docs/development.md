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

### 2.3. Levantar la base de datos (PostgreSQL)

El proyecto usa `docker-compose.yml` para PostgreSQL 16:

```bash
docker compose up -d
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

**Administrador inicial:** para crear el primer administrador, configura `URBANPULSE_ADMIN_EMAIL` y `URBANPULSE_ADMIN_PASSWORD` en las variables de entorno de la configuración de ejecución (p. ej. IntelliJ) antes de iniciar Spring. La contraseña debe tener **al menos 12 caracteres**. Si ambas variables están vacías, no se crea una cuenta administrativa; **no hay credenciales por defecto**.

Para probar la subida de imágenes, copia `.env.example` como `.env` en la raíz del repositorio y rellena `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` y `CLOUDINARY_API_SECRET`. Spring Boot importa ese archivo local al iniciar, tanto si el directorio de trabajo es la raíz como si es `backend/`; también puedes definir las variables directamente en la configuración de ejecución de IntelliJ. Sin esas credenciales el backend arranca, pero la carga de imágenes devuelve 503; las subidas PDF y la lectura de adjuntos locales siguen disponibles. No guardes el API secret en Git ni en el frontend.

* Las cuentas ciudadanas se registran desde `/login`.
* El administrador crea cuentas de operador, técnico y analista mediante `POST /api/admin/users`.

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
* Puedes borrar el esquema de test cuando quieras con `DROP SCHEMA urbanpulse_test CASCADE;`; se recrea en la siguiente ejecución.

> La **integración continua** (`.github/workflows/ci.yml`) ejecuta exactamente `mvn -B verify --file backend/pom.xml` en cada Pull Request hacia `main`, levantando un PostgreSQL 16 como servicio y usando **JDK 11**. Si en local pasa `mvn verify` con JDK 11, debería pasar en CI.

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

---

## 6. Buenas prácticas

* Mantener `main` en estado estable.
* Una rama por funcionalidad/corrección/cambio relevante.
* Commits pequeños y descriptivos (Conventional Commits).
* Ejecutar `mvn clean verify` antes de subir cambios.
* Integrar siempre mediante Pull Request.
* No almacenar contraseñas, tokens ni credenciales en Git.
* Mantener actualizada la documentación cuando cambie el comportamiento o la configuración.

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
DELETE FROM status_changes        WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM assignments           WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM external_observations WHERE urban_context_id IN (SELECT id FROM doomed);
DELETE FROM urban_contexts        WHERE incident_id IN (SELECT id FROM doomed);
DELETE FROM incidents             WHERE id IN (SELECT id FROM doomed);
COMMIT;
```

Ejecútalo con `docker exec -it urbanpulse-postgres psql -U postgres -d urbanpulse`.

> Los tests del backend (`@SpringBootTest`) usan la misma base de datos local, por lo que tras `mvn test` aparecen incidencias de prueba («Semáforo averiado», «Bache peligroso Alameda», «Farola rota en Soho»).

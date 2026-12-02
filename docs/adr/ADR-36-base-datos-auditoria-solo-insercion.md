# ADR-36: Base de datos de auditoría de solo inserción

- **Asunto (Issue):** 
  El enunciado exige que el microservicio de auditoría tenga una base de datos independiente. Un registro de auditoría solo tiene valor si nadie puede alterar lo registrado, y el dashboard necesita consultas por incidencia, por usuario y por periodo sin cargar el monolito.
  En términos de CQRS, es la base de datos de consulta construida con los eventos de dominio que publica el monolito.

- **Decisión (Decision):** 
  - **PostgreSQL propio del microservicio:** base de datos `urbanpulse_audit` en su propio contenedor. El microservicio es su único dueño y ningún otro servicio la consulta (patrones CQRS y base de datos por servicio).
  - **Tabla `audit_events`** (registro inmutable): `event_id` (UUID, único), `event_type`, `schema_version`, `incident_id`, `actor_id`, `actor_role`, `occurred_at`, `received_at`, `correlation_id` y `payload` (JSONB). Índices por `(incident_id, occurred_at)`, `(actor_id, occurred_at)` y `(event_type, occurred_at)`.
  - **Proyección `incident_status_history`:** una fila por cada estado de cada incidencia, con su entrada, su salida y su duración, actualizada al consumir cada evento, para calcular los tiempos entre estados sin recorrer todo el registro. Si se corrompe, se reconstruye reprocesando `audit_events`.
  - **Protección frente a modificaciones:** el usuario de BD del microservicio solo tiene `INSERT` y `SELECT` sobre `audit_events` (sin `UPDATE` ni `DELETE`) y la API no ofrece operaciones de escritura. Las proyecciones sí admiten `UPDATE`, porque son datos derivados.
  - **Retención:** los eventos se conservan mientras exista la incidencia más el plazo que fije el cliente.
  - **Dependencia:** la gestión del esquema (migraciones) la fija D-ARQ-04 (ADR-19).

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Datos / Persistencia.

- **Supuestos (Assumptions):** 
  - El volumen de eventos de UrbanPulse lo cubre PostgreSQL con índices y funciones de ventana, sin un motor especializado.
  - Los eventos llegan con el sobre de ADR-34 y pueden llegar repetidos (ADR-35); `event_id` único permite descartarlos.
  - El equipo ya conoce PostgreSQL (ADR-03).

- **Restricciones (Constraints):** 
  - La base de datos debe ser independiente de la del monolito (enunciado de F5).
  - Sin claves foráneas entre bases: la auditoría guarda referencias `incident_id`, y el monolito conserva la autoridad sobre las incidencias (D-ARQ-04).
  - Las lecturas masivas de la API de auditoría (`/api/audit/**`) se paginan con el formato común de D-RA1-01 (ADR-20).
  - Los tests del microservicio no pueden escribir en los datos operativos (aislamiento de ADR-14, replicado por servicio).

- **Posiciones (Positions):** 
  1. **PostgreSQL propio del microservicio, con una tabla de eventos de solo inserción y proyecciones de consulta (Seleccionada):** misma tecnología que el resto (ADR-03), JSONB para el `payload` e índices y funciones de ventana para el dashboard.
  2. **Esquema `audit` dentro de la BD PostgreSQL del monolito:** no añade contenedores, pero incumple la BD independiente del enunciado y el principio de una BD privada por servicio; una caída o un pico de carga en una afecta a la otra. Rechazada.
  3. **Almacén de documentos o motor de búsqueda (MongoDB, Elasticsearch):** esquema flexible y búsqueda de texto, pero es tecnología nueva para el equipo y no aporta nada que PostgreSQL no cubra con este volumen. Rechazada.

- **Argumento (Argument):** 
  Una instancia PostgreSQL propia cumple el enunciado y aísla la auditoría del monolito sin añadir una tecnología nueva. Separar un registro inmutable (`audit_events`), protegido por los permisos del propio usuario de BD y no solo por el código, de unas proyecciones derivadas y reconstruibles da a la vez integridad del registro y consultas rápidas para el dashboard.

- **Implicaciones (Implications):** 
  - Un contenedor más que operar en el despliegue local, con su persistencia y sus credenciales.
  - Las consultas del dashboard no cargan la BD operativa del monolito.
  - Lo registrado no se puede modificar ni borrar desde la API ni con el usuario de BD del microservicio.
  - Las proyecciones son prescindibles: se pueden rehacer desde `audit_events` si cambian los indicadores o se corrompen.
  - La comprobación de estado del microservicio (`/actuator/health`) incluye esta BD.

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-03](ADR-03-persistencia-postgresql-docker-jpa.md):* PostgreSQL en Docker con JPA. Se amplía a una instancia PostgreSQL propia del microservicio de auditoría; sigue vigente para el monolito.
  - *[ADR-14](ADR-14-aislamiento-base-datos-tests.md):* Aislamiento de la base de datos de tests. Se replica en el microservicio.
  - *ADR-19 (reservado en #82, en redacción en #100):* Base de datos por servicio y gestión del esquema. Fija las migraciones de esta BD.
  - *ADR-20 (reservado en #82, en redacción en #100):* Formato común de paginación y endpoints afectados. Se aplica a las consultas de `/api/audit/**`.
  - *[ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md):* Catálogo y esquema de los eventos de auditoría. Las columnas de `audit_events` siguen el sobre.
  - *[ADR-35](ADR-35-envio-eventos-sin-perdidas-outbox-broker.md):* Envío de eventos sin pérdidas. El evento se confirma al broker después de guardarlo aquí.

- **Requisitos relacionados (Related requirements):** 
  - **RF18:** Auditoría (registro inmutable de las acciones y los cambios de estado).
  - **F5:** Microservicio de auditoría con base de datos independiente y dashboard de análisis.
  - **RA1:** Paginación de las lecturas masivas de la API de auditoría.

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación; ninguno está implementado todavía:
  - Base de datos `urbanpulse_audit` y su contenedor en `docker-compose.yml`.
  - Tabla `audit_events` y proyección `incident_status_history`.
  - Usuario de BD del microservicio con solo `INSERT` y `SELECT` sobre `audit_events`.
  - Endpoints de solo lectura `/api/audit/**` (`GET /api/audit/incidents/{incidentId}/history`, `GET /api/audit/events`, `GET /api/audit/stats/summary` y `GET /api/audit/stats/status-durations`).

- **Principios relacionados (Related principles):** 
  - **Inmutabilidad del registro:** lo auditado no se modifica; solo se añade.
  - **Base de datos por servicio:** cada servicio es dueño exclusivo de sus datos.
  - **Simplicidad operativa:** se reutiliza la tecnología que el equipo ya opera.

- **Notas (Notes):** 
  Registrado en la Issue #104. Decisión de origen: [D-F5-03](../design-docs/documento-diseno.md#d-f5-03-base-de-datos-de-solo-inserción), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  Cuestión abierta de la sección 6.6 que afecta a este ADR: el plazo de retención de los eventos de auditoría y si deben anonimizarse pasado un tiempo, que debe fijar el cliente.

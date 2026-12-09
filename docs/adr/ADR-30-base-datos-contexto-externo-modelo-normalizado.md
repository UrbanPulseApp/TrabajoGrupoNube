# ADR-30: Base de datos propia y modelo normalizado del contexto externo

- **Asunto (Issue):**
  El enunciado exige una BD independiente para F4. Los activos, polígonos y observaciones deben reutilizarse entre incidencias sin depender de las entidades JPA del monolito.

- **Decisión (Decision):**
  - **Database per Service:** PostgreSQL 16 en contenedor `context-db`, volumen y credenciales propios, con JPA y migraciones versionadas según D-ARQ-04 (ADR-19). PostGIS es la extensión espacial candidata, pendiente de validación técnica; si no se aprueba, procesar geometrías en Java sin cambiar el contrato externo.
  - **`UrbanArea`:** `source`, `externalId`, `type` (BARRIO/DISTRITO), `name`, geometría EPSG:4326, fecha de ingesta; unicidad por fuente, tipo e identificador.
  - **`UrbanAsset`:** `source`, `externalId`, `type`, `name`, coordenadas, metadatos permitidos y fecha de ingesta; unicidad por fuente e identificador.
  - **`WeatherStation`:** código AEMET único, nombre, coordenadas y fecha de actualización.
  - **`ExternalObservation`:** estación, métrica, valor, unidad, `observedAt`, `ingestedAt` y calidad si la fuente la facilita; unicidad estación/métrica/instante.
  - **`SourceSyncState`:** fuente, último intento, último éxito, versión o huella del recurso, resultado y número de registros válidos/rechazados.
  - F4 es propietario de los datos externos canónicos. No replica `Incident` ni comparte tablas, entidades, credenciales o claves foráneas con el monolito. Las instantáneas de cada incidencia siguen en el monolito (ADR-32).

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Datos / Persistencia.

- **Supuestos (Assumptions):**
  - El equipo utiliza PostgreSQL y JPA (ADR-03).
  - Las consultas espaciales se benefician de índices; la viabilidad de PostGIS se validará antes de cerrar su adopción.

- **Restricciones (Constraints):**
  - BD independiente (enunciado de F4), migraciones propiedad del servicio y tests aislados (ADR-14 y D-ARQ-04).
  - Normalizar y validar SRID, coordenadas y geometrías; la ingesta repetida no debe duplicar registros.
  - El monolito no consulta directamente la BD de F4.

- **Posiciones (Positions):**
  1. **PostgreSQL independiente con JPA y PostGIS como candidata (Seleccionada):** reutiliza tecnología y permite índices espaciales y punto en polígono; añade extensión y migraciones.
  2. **PostgreSQL independiente sin extensión espacial:** menos infraestructura, pero más lógica y coste en Java. Alternativa si PostGIS no se aprueba.
  3. **BD documental independiente con índices geoespaciales:** flexible ante formatos variables, pero introduce otro motor y nuevas herramientas. Rechazada para esta iteración.

- **Argumento (Argument):**
  Una instancia propia cumple el enunciado y aísla la adquisición y consulta de fuentes del dominio de incidencias. Un modelo normalizado con claves naturales facilita la ingesta idempotente y evita replicar el modelo operativo. PostGIS puede simplificar las consultas espaciales sin imponer su uso al monolito.

- **Implicaciones (Implications):**
  - Añadir contenedor, volumen, configuración externa y migraciones de F4; verificar índices y consultas espaciales.
  - Usar claves únicas y actualización por clave natural; sustituir inventarios validados de manera transaccional, conservando el último válido ante fallos (ADR-33).
  - Probar ingestas repetidas, aislamiento de BD y consultas por ubicación; no modificar automáticamente snapshots históricos.

- **Decisiones relacionadas (Related decisions):**
  - *[ADR-03](ADR-03-persistencia-postgresql-docker-jpa.md):* PostgreSQL en Docker con JPA; sigue vigente para el núcleo del monolito.
  - *[ADR-14](ADR-14-aislamiento-base-datos-tests.md):* Aislamiento de tests, replicado por servicio.
  - *[ADR-19](ADR-19-base-datos-por-servicio-migraciones.md):* Base de datos por servicio y gestión del esquema; fija migraciones.
  - *[ADR-28](ADR-28-datasets-open-data-malaga.md):* Fuentes espaciales.
  - *[ADR-29](ADR-29-integracion-aemet.md):* Observaciones AEMET.
  - *[ADR-32](ADR-32-destino-contexto-mocks-gecor.md):* Titularidad de datos e instantáneas.
  - *[ADR-33](ADR-33-degradacion-controlada-contexto-externo.md):* Persistencia del último conjunto válido.

- **Requisitos relacionados (Related requirements):**
  - **RF21:** Contexto urbano.
  - **RF23:** Contexto externo.
  - **F4:** BD propia independiente y normalización.

- **Artefactos relacionados (Related artifacts):**
  Previstos para la implementación; los cambios descritos aún no están implementados:
  - Contenedor `context-db` y volumen en `docker-compose.yml`.
  - Entidades propias de F4 y migraciones de esquema.
  - Pruebas con BD aislada y fixtures de fuentes.

- **Principios relacionados (Related principles):**
  - **Base de datos por servicio:** cada servicio es dueño exclusivo de sus datos.
  - **Simplicidad operativa:** reutilizar PostgreSQL.
  - **Idempotencia:** repetir una ingesta sin duplicados.

- **Notas (Notes):**
  Registrado en la Issue #103. Decisión de origen: [D-F4-03](../design-docs/documento-diseno.md#d-f4-03-base-de-datos-propia-y-modelo-normalizado), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  PostGIS se mantiene como candidata, no como tecnología ya instalada ni definitivamente verificada. La elección concreta de extensión, migraciones y retención debe coordinarse antes de implementar.

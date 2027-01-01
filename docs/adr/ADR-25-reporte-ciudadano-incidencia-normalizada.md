# ADR-25: Modelo de reporte ciudadano frente a incidencia normalizada

- **Asunto (Issue):** 
  El enunciado de F3 pide unificar en una única incidencia normalizada los reportes de distintos ciudadanos y mantener la trazabilidad de cada reporte con ella. Hoy `Incident` es una entidad plana: cada envío crea una incidencia nueva, no se guarda quién reporta (`IncidentService.create` no registra al usuario autenticado) y no hay forma de relacionar dos avisos del mismo problema. Si dos vecinos avisan del mismo bache, hay dos incidencias, con dos historiales de `StatusChange`, dos posibles asignaciones, dos marcadores en el mapa y dos en los totales.
  Es un cambio del modelo de dominio: afecta a la creación de incidencias, al mapa, a los totales, a las notificaciones y a la auditoría, y equivocarse obliga a migrar datos otra vez.

- **Decisión (Decision):** 
  Separar el **reporte ciudadano** (`Report`, lo que envía cada persona, inmutable) de la **incidencia normalizada** (`Incident`, la unidad de trabajo que valida, asigna y cierra el personal municipal), con una relación N:1: cada reporte pertenece a una sola incidencia y una incidencia agrupa uno o más reportes. El ciclo de vida, las asignaciones y el historial de estados siguen en la incidencia.
  - **Agregado:** `Incident` es la raíz del agregado y sus reportes forman parte de él; solo se añaden, se mueven o se cuentan a través de la incidencia, en una transacción local por agregado. Las referencias a otros agregados (el usuario que reporta, las asignaciones) son por UUID y no por relación de objetos.
  - **`Report`** (tabla `reports`): `id` (UUID), `incidentId` (UUID de la incidencia actual), `reporterId` (UUID del usuario), `description`, `category`, `latitude`, `longitude`, `createdAt` (UTC) y `linkType` (cómo se vinculó: `ORIGINAL`, `CITIZEN_CONFIRMED`, `MERGED` o `SPLIT`). El texto, la categoría y la ubicación del reporte no se modifican nunca: son lo que dijo el ciudadano.
  - **`Incident`** pasa a ser la versión normalizada: `title`, `description`, `category` y la ubicación se copian del primer reporte y el operador puede corregirlas al validar. La ubicación no se recalcula como centroide de los reportes, para que el marcador no se desplace con cada reporte. Se añaden `reportCount` y `lastReportedAt` (se actualizan en la misma transacción que el reporte), `mergedIntoIncidentId` (ADR-27) y `version` (bloqueo optimista).
  - **`Attachment`** gana `reportId`: cada evidencia sigue colgando de la incidencia, pero recuerda de qué reporte viene, para moverla con él si se separa.
  - **Alta:** `POST /api/reports` (`CITIZEN`, `OPERATOR` y `ADMIN`) crea un reporte; con `targetIncidentId` se añade a esa incidencia (confirmación del ciudadano, ADR-26) y sin él crea una incidencia nueva en `REPORTED`. Devuelve `reportId` e `incidentId`. `POST /api/incidents` se mantiene durante la transición (frontend y k6), crea internamente un reporte con su incidencia y se marca como obsoleto.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Dominio / Modelo de datos.

- **Supuestos (Assumptions):** 
  - Todo el modelo vive en el monolito y en su base de datos; no hace falta coordinar transacciones entre servicios.
  - El usuario que reporta se obtiene de la sesión en el monolito y se guarda solo como UUID.
  - El UUID de la incidencia identifica la misma incidencia en todos los servicios (D-RA2-01, ADR-10).

- **Restricciones (Constraints):** 
  - El ciclo de vida solo existe en la incidencia (ADR-05): los reportes no tienen estado propio.
  - Quién reporta es un dato personal (sección 7.6 del documento de diseño): el público solo ve `reportCount`; los reportes de una incidencia solo los ve el personal municipal, y cada ciudadano solo ve los suyos.
  - Prohibido exponer entidades JPA en los controladores: el contrato usa DTOs explícitos y UUID (ADR-10).
  - Los cambios de esquema se aplican según D-ARQ-04 (ADR-19); desde la Issue #110, mediante migraciones Flyway del monolito (`ddl-auto=validate`).

- **Posiciones (Positions):** 
  1. **Autorreferencia en `Incident`, con un campo `canonicalIncidentId` que apunta a la principal:** es el cambio mínimo y los endpoints actuales siguen igual, pero los duplicados conservan su propio ciclo de vida y aparecen en listados, mapa y totales salvo que se filtren en cada consulta, no distingue lo que dijo un ciudadano de la unidad de trabajo y permite cadenas de duplicados. Rechazada.
  2. **Entidad nueva `Report` con relación N:1 con `Incident`, dentro del agregado de la incidencia (Seleccionada):** separa lo que se reporta de lo que se gestiona, el ciclo de vida solo existe en la incidencia y permite contar reportes, ofrecer "mis reportes" y notificar a todos. A cambio, hay que migrar las incidencias actuales y cambiar el alta, el contrato REST y el frontend.
  3. **Tabla de agrupación muchos a muchos entre incidencias, o entre reportes e incidencias, con su historial:** es muy flexible para reagrupar, pero un reporte podría estar en varias incidencias a la vez y complica las consultas y la propiedad de los datos sin que el enunciado lo pida. Rechazada.

- **Argumento (Argument):** 
  Distinguir el reporte de la incidencia es lo que pide el enunciado: lo que dice cada ciudadano se conserva intacto y trazable, y el personal municipal trabaja sobre una sola unidad con un solo ciclo de vida. Con la incidencia como raíz del agregado, el número de reportes y los vínculos se mantienen coherentes en una transacción local, y referenciar al usuario y a las asignaciones por UUID evita que el modelo dependa de dónde viva cada dato si más adelante se separa en servicios. La relación N:1 descarta los duplicados en listados, mapa y totales sin filtros adicionales, algo que la autorreferencia no consigue.

- **Implicaciones (Implications):** 
  - El alta pasa a ser "crear un reporte"; la incidencia se crea como efecto de ese alta o ya existe. Hay que adaptar `ReportPage`, `IncidentDetailPage` y `acuerdo-api.md`.
  - Las consultas de incidencias, el mapa y los totales dejan de contar duplicados sin filtros adicionales. `IncidentResponse` y `MapIncidentResponse` añaden `reportCount`.
  - DTOs nuevos `CreateReportRequest` y `ReportResponse`. Datos: tabla `reports`; `incidents` añade `report_count`, `last_reported_at`, `merged_into_incident_id` y `version`; `attachments` añade `report_id`.
  - **Trazabilidad (D-F3-04, sin ADR propio):**
    - El monolito guarda el vínculo actual (`Report.incidentId`) y su propio historial en `report_incident_links` (`reportId`, `fromIncidentId`, nulo en el alta, `toIncidentId`, `linkType`, `actorId`, `reason` y `linkedAt`), escrito en la misma transacción que el cambio. La trazabilidad operativa no depende del microservicio de auditoría, con el mismo criterio que `StatusChange` en D-F5-04.
    - Consultas: `GET /api/incidents/{id}/reports` (`OPERATOR`, `TECHNICIAN` y `ADMIN`, paginado), `GET /api/users/me/reports` (autenticado, paginado, con el estado actual de la incidencia a la que pertenece cada reporte, aunque haya cambiado por una fusión) y `GET /api/reports/{id}` (detalle con su historial de vínculos; comprueba que el reporte sea del usuario o que quien consulta sea personal municipal, contra IDOR). DTO nuevo `ReportLinkResponse`.
    - En `SecurityConfiguration`, la regla pública `/api/users/**` (hoy solo cubre el registro, `POST /api/users`) se limita a ese `POST`, para que `/api/users/me/**` exija sesión.
    - Las notificaciones a quienes reportaron y los eventos de auditoría de reportes, fusiones y separaciones se recogen en ADR-27.
  - **Migración de las incidencias existentes (D-F3-05, sin ADR propio):**
    - Un proceso único e idempotente crea un `Report` (`linkType = ORIGINAL`, `reporterId` nulo) y su primera fila de `report_incident_links` para cada incidencia que no tenga reportes, y fija `reportCount = 1`. Así todas las incidencias cumplen el invariante "al menos un reporte" y la migración se puede ejecutar varias veces sin duplicar reportes.
    - No se agrupan las incidencias existentes: los duplicados aparecen como sugerencias de agrupación para que el operador decida (ADR-26), sin fusiones automáticas.
    - Los reportes migrados no tienen autor y no generan notificaciones.
    - Se actualizan la carga inicial (`DatabaseDataLoader` e `initial-data.json`) y los guiones de k6 que usan `POST /api/incidents`.
    - Los datos abiertos históricos de GECOR no se tocan: no son reportes de usuarios de UrbanPulse.
    - Conciliación de la máquina de estados: la fuente de verdad es `IncidentStatus.canTransitionTo`, que coincide con `acuerdo-api.md`; se corrige `ia-contexto.md` y se añade `MERGED` (ADR-27) en los tres sitios.
    - Cómo se aplican los cambios de esquema lo decide D-ARQ-04 (ADR-19).

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-05](ADR-05-maquina-estados-ciclo-vida-incidencias.md):* Máquina de estados. El ciclo de vida y `StatusChange` siguen solo en la incidencia.
  - *[ADR-10](ADR-10-estandarizacion-identificadores-uuid-idor.md):* Identificadores UUID. `Report` usa UUID, referencia al usuario y a la incidencia por UUID, y `GET /api/reports/{id}` comprueba además la propiedad; el UUID no sustituye a la autorización.
  - *[ADR-12](ADR-12-autenticacion-multirol-bcrypt-rbac.md):* Autenticación multirol y RBAC. Permisos de los endpoints de reportes y regla de sesión para `/api/users/me/**`.
  - *[ADR-26](ADR-26-criterio-modo-agrupacion-reportes.md):* Criterio y modo de agrupación de reportes. Decide cuándo un reporte se añade a una incidencia existente (`CITIZEN_CONFIRMED`).
  - *[ADR-27](ADR-27-fusion-separacion-incidencias.md):* Fusionar y separar incidencias. Mueve reportes entre incidencias (`MERGED` y `SPLIT`), usa `mergedIntoIncidentId` y `version`, y recoge las notificaciones y los eventos de F3.
  - *[ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md):* Catálogo y esquema de los eventos de auditoría. El alta de un reporte se publica como `ReportSubmitted` con el mismo sobre (ADR-27).
  - *[ADR-19](ADR-19-base-datos-por-servicio-migraciones.md):* Base de datos por servicio y gestión del esquema. Fija cómo se aplican las tablas nuevas y la migración de D-F3-05.
  - *[ADR-20](ADR-20-formato-comun-paginacion.md):* Formato común de paginación de `GET /api/incidents/{id}/reports` y `GET /api/users/me/reports`.

- **Requisitos relacionados (Related requirements):** 
  - **F3:** Unificación en una única incidencia normalizada de los reportes de distintos ciudadanos, con trazabilidad de los reportes con la incidencia normalizada.
  - **RF03:** Registrar incidencia (el alta pasa a ser el alta de un reporte).
  - **RF05:** Evidencias (cada adjunto recuerda su reporte).
  - **RF06:** Consulta y seguimiento ("mis reportes" y el historial de vínculos).
  - **RA2:** Trazabilidad entre servicios por el UUID de la incidencia.

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación; en las Notas se indica lo que ya está implementado:
  - Entidad `Report` y tablas `reports` y `report_incident_links`; campos nuevos de `Incident` y `Attachment`.
  - Endpoints `POST /api/reports`, `GET /api/incidents/{id}/reports`, `GET /api/users/me/reports` y `GET /api/reports/{id}`; `POST /api/incidents` marcado como obsoleto.
  - DTOs `CreateReportRequest`, `ReportResponse` y `ReportLinkResponse`.
  - Proceso de migración idempotente, `DatabaseDataLoader`, `initial-data.json` y guiones de k6.
  - `ReportPage`, `IncidentDetailPage`, página "Mis reportes" y servicios en `frontend/src/services/`.
  - `docs/api/acuerdo-api.md` (alta de reportes, consultas y permisos).

- **Principios relacionados (Related principles):** 
  - **La incidencia es el centro del dominio:** el ciclo de vida auditable sigue en `Incident`, ahora como raíz del agregado.
  - **Trazabilidad:** cada reporte se puede seguir hasta su incidencia aunque se fusione o se separe.
  - **Minimización de datos:** el público solo ve el número de reportes, nunca quién reportó.

- **Notas (Notes):** 
  Registrado en la Issue #101. Decisión de origen: [D-F3-01](../design-docs/documento-diseno.md#d-f3-01-modelo-de-reporte-ciudadano-frente-a-incidencia-normalizada), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)). Incluye la trazabilidad de [D-F3-04](../design-docs/documento-diseno.md#d-f3-04-trazabilidad-notificaciones-y-eventos-de-auditoría) (historial de vínculos y consultas) y la migración de [D-F3-05](../design-docs/documento-diseno.md#d-f3-05-migración-de-las-incidencias-existentes), que no requieren ADR propio. Las notificaciones y los eventos de D-F3-04 están en ADR-27.
  Prioridad (Q-3, [sección 11.1](../design-docs/documento-diseno.md#111-problemas-resueltos)): no se añade campo de prioridad, así que el número de reportes no influye en ninguna prioridad; el panel filtra por número de reportes y antigüedad (ADR-23).
  Cuestión abierta de la sección 6.4 que afecta a este ADR: si el ciudadano debe ver cuántas personas más han reportado su misma incidencia. La decisión muestra solo el número.

- **Nota de implementación (Issue #116):**
  - **Modelo:** `Report` se crea solo desde `Incident` (`addOriginalReport`) y no tiene *setters*, así que su texto, categoría, ubicación, autor y fecha no cambian. `reporterId` no es clave foránea porque el usuario es otro agregado; `incident_id` sí lo es, porque está dentro del mismo.
  - **Migración:** `V2__create_reports.sql` crea la tabla `reports`, añade `report_count` y `last_reported_at` a `incidents` y da a cada incidencia existente su reporte `ORIGINAL` sin autor. Se puede ejecutar varias veces sin duplicar reportes.
  - **Invariante:** `POST /api/incidents` y la carga inicial crean ya la incidencia con su reporte. `initial-data.json` no cambia: sus incidencias se cargan con un reporte sin autor. El sembrado de k6 (`seed-volume.sql`) también crea los reportes.
  - **Máquina de estados:** `ia-contexto.md`, `acuerdo-api.md` e `IncidentStatus.canTransitionTo` ya coincidían; `MERGED` se añade con la fusión (#118).
  - **Pendiente en otras issues:** el alta de reportes (#117); `mergedIntoIncidentId`, `version` y `MERGED` (#118); `report_incident_links` y las consultas de reportes (#119).

- **Nota de implementación (Issue #117):**
  - **Alta:** `POST /api/reports` (`ReportService`) crea una incidencia o se suma a la que indica `targetIncidentId`. `POST /api/incidents` está marcado como obsoleto y usa el mismo registro interno, así que los guiones de k6 siguen funcionando.
  - **Título:** solo es obligatorio cuando el reporte crea una incidencia.
  - **Concurrencia:** la incidencia se bloquea (`SELECT ... FOR UPDATE`) mientras se suma un reporte, e `Incident` usa `@DynamicUpdate` para que un cambio de estado simultáneo no pise `report_count`. La columna `version` llega con la fusión (#118).
  - **Evidencias:** `V3__add_report_to_attachments.sql` añade `report_id` a `attachments` y liga las evidencias existentes al reporte original de su incidencia. El límite de 4 evidencias por incidencia no cambia.

- **Nota de implementación (Issue #118):**
  - **Modelo:** `V5__add_incident_merge.sql` añade `merged_into_incident_id` y `version` a `incidents`. Los reportes cambian de incidencia solo con `Incident.absorb` e `Incident.moveReportsTo`, que recalculan `reportCount` y `lastReportedAt`.
  - **Concurrencia:** con `version`, los cambios de estado y las asignaciones bloquean también la fila, para que un reporte simultáneo no obligue al operador a repetir la acción.
  - **Consulta adelantada:** `GET /api/incidents/{id}/reports` llega con esta issue, porque el operador necesita ver los reportes para separarlos. El resto de consultas y `report_incident_links` siguen en la #119.

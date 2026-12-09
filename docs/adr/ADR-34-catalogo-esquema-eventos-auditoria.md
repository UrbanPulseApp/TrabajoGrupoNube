# ADR-34: Catálogo y esquema de los eventos de auditoría

- **Asunto (Issue):** 
  El microservicio de auditoría (F5) solo sabe lo que el monolito le cuenta. El formato del evento es un contrato entre servicios: cambiarlo después obliga a migrar productores, consumidores y datos ya guardados.
  El enunciado pide registrar todos los estados de una incidencia, los cambios realizados y el usuario que los hizo, y RA2 pide seguir la incidencia por su UUID entre servicios. Hay que decidir qué eventos se publican y con qué esquema.

- **Decisión (Decision):** 
  - **Eventos de dominio específicos por tipo**, publicados por el monolito en cada punto que modifica una incidencia, una asignación, un adjunto o una cuenta.
  - **Sobre común en JSON** para todos los eventos:
    - `eventId`: UUID propio del evento; sirve para descartar duplicados.
    - `eventType` y `schemaVersion` (versión por tipo de evento).
    - `occurredAt`: en UTC (`Instant`, ISO-8601), no en `LocalDateTime` como `StatusChange.changedAt`.
    - `incidentId`: UUID de la incidencia (D-RA2-01); los eventos de cuentas llevan `userId` en su lugar.
    - `actor`: solo `actorId` (UUID) y `role` del usuario autenticado, nunca su nombre ni su email.
    - `correlationId`: copia del `X-Request-ID` de la petición que originó el cambio.
    - `payload`: datos propios de cada tipo.
  - **Catálogo inicial:**

    | Evento | Cuándo se publica | `payload` |
    |---|---|---|
    | `IncidentReported` | Alta de la incidencia (`IncidentService.create`) | Categoría, coordenadas y estado inicial `REPORTED` |
    | `IncidentStatusChanged` | Cualquier transición (`IncidentService.transition` y `AssignmentService`) | `previousStatus`, `newStatus` y `reason` |
    | `AssignmentCreated` y `AssignmentUpdated` | Alta o cambio de una asignación | `assignmentId` y los campos antes y después (estado, equipo y notas) |
    | `AttachmentAdded` | Subida de una evidencia | `attachmentId`, tipo MIME y tamaño, no el fichero |
    | Fusión y separación de incidencias | Los define F3 en D-F3-04 | Mismo sobre |
    | `UserAccountCreated`, `UserRoleChanged` y `UserAccountDeactivated` | Gestión de cuentas por `ADMIN` | `userId` y el rol antes y después |

  - **Datos prohibidos:** ningún evento lleva contraseñas ni su hash, ni datos personales del actor, ni el contenido de los ficheros adjuntos.
  - **Versionado:** añadir campos no cambia `schemaVersion` y el consumidor ignora los que no conoce. Un cambio incompatible crea una versión nueva y el consumidor admite las dos durante la transición.
  - **Pruebas de contrato dirigidas por el consumidor** en CI, para detectar cualquier cambio del monolito que rompa a la auditoría.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Integración / Contratos entre servicios.

- **Supuestos (Assumptions):** 
  - El monolito sigue siendo el dueño del agregado Incidencia y el único productor de estos eventos.
  - El actor y su rol se obtienen del usuario autenticado en el monolito en el momento del cambio.
  - El UUID de la incidencia identifica la misma incidencia en todos los servicios (D-RA2-01, ADR-10).
  - `X-Request-ID` existe en todas las peticiones y no solo en los errores (D-RA2-02), para poder copiarlo en `correlationId`.

- **Restricciones (Constraints):** 
  - El sobre es un contrato entre servicios: un cambio incompatible exige una versión nueva y un periodo en el que el consumidor admite las dos.
  - Minimización de datos personales (sección 7.6 del documento de diseño): el actor viaja solo como UUID y rol.
  - Este ADR fija el formato, no el transporte: la entrega la decide ADR-35 y la tecnología del broker, D-ARQ-01 (ADR-16).

- **Posiciones (Positions):** 
  1. **Eventos de dominio específicos por tipo, con un sobre común (Seleccionada):** expresan la intención del cambio, el consumidor no tiene que interpretar diferencias entre filas y se versionan por tipo.
  2. **Evento genérico `EntityChanged` con las columnas modificadas (captura de cambios de la BD):** no toca la lógica de negocio, pero acopla la auditoría al esquema de tablas del monolito, pierde el motivo y la intención del cambio y necesita infraestructura adicional. Rechazada.
  3. **Logs de la aplicación como registro de auditoría:** no requiere desarrollo, pero los logs sirven para operar y se rotan, no garantizan integridad ni completitud y no permiten consultar por incidencia o por usuario. Rechazada.

- **Argumento (Argument):** 
  Un evento con nombre de negocio (`IncidentStatusChanged`, `UserRoleChanged`) conserva lo que el enunciado pide auditar: qué cambió, por qué y quién lo hizo, sin que la auditoría dependa de cómo guarda el monolito sus tablas. Un sobre común con `eventId`, `occurredAt` en UTC, `incidentId`, actor y `correlationId` permite deduplicar, ordenar, filtrar y trazar todos los tipos de la misma forma, y el versionado por tipo con pruebas de contrato deja evolucionar el catálogo sin romper al consumidor.

- **Implicaciones (Implications):** 
  - Hay que publicar el evento en cada punto del monolito que modifica una incidencia, una asignación, un adjunto o una cuenta, y obtener el actor y su rol del usuario autenticado. Es la concesión aceptada frente a la captura de cambios: más código en el monolito a cambio de eventos con intención.
  - El catálogo queda abierto: F3 añade sus eventos de reportes, fusión y separación con el mismo sobre (D-F3-04).
  - El consumidor debe ser tolerante a campos desconocidos y admitir varias versiones de un tipo durante una transición.
  - `StatusChange` se mantiene en el monolito (D-F5-04, sin ADR propio): cada transición sigue guardando su `StatusChange` y además se publica como `IncidentStatusChanged`.

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-05](ADR-05-maquina-estados-ciclo-vida-incidencias.md):* Máquina de estados. Cada transición se publica también como `IncidentStatusChanged`; `StatusChange` sigue vigente (D-F5-04).
  - *[ADR-10](ADR-10-estandarizacion-identificadores-uuid-idor.md):* Identificadores UUID. `eventId`, `incidentId`, `userId` y `actorId` son UUID; el UUID no sustituye a la autorización.
  - *[ADR-35](ADR-35-envio-eventos-sin-perdidas-outbox-broker.md):* Envío de eventos sin pérdidas. Transporta este sobre y usa `eventId` para la idempotencia.
  - *[ADR-36](ADR-36-base-datos-auditoria-solo-insercion.md):* Base de datos de auditoría de solo inserción. Guarda cada evento en `audit_events` con las columnas del sobre.
  - *[ADR-37](ADR-37-rol-auditor-autorizacion-microservicio.md):* Rol AUDITOR. Los cambios de rol se publican como `UserRoleChanged`.
  - *[ADR-21](ADR-21-identificador-correlacion-peticiones.md):* Identificador de correlación en respuestas y logs. Origen de `correlationId`.
  - *[ADR-27](ADR-27-fusion-separacion-incidencias.md):* Reportes sobre incidencias cerradas; fusionar y separar incidencias. Los eventos de fusión y separación de D-F3-04 usan este sobre.

- **Requisitos relacionados (Related requirements):** 
  - **RF18:** Auditoría (qué cambió, cuándo y quién lo hizo).
  - **RF12:** Ciclo de vida (cada transición de estado genera un evento).
  - **F5:** Microservicio de auditoría que recoja todos los estados, los cambios y el usuario que los realizó.
  - **RA2:** Trazabilidad entre servicios por el UUID de la incidencia y el identificador de correlación.

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación; ninguno está implementado todavía:
  - Sobre y catálogo de eventos (sección 6.6 del [documento de diseño](../design-docs/documento-diseno.md)).
  - Puntos de publicación en el monolito: `IncidentService.create`, `IncidentService.transition`, `AssignmentService`, subida de adjuntos y gestión de cuentas.
  - Temas `urbanpulse.incident-events` y `urbanpulse.user-events` (ADR-35).
  - Tablas `outbox_events` (monolito, ADR-35) y `audit_events` (auditoría, ADR-36).
  - Pruebas de contrato dirigidas por el consumidor en CI.

- **Principios relacionados (Related principles):** 
  - **Contrato explícito entre servicios:** el formato del evento se diseña, se versiona y se prueba como una API.
  - **Minimización de datos:** el evento lleva solo los identificadores y datos necesarios para auditar.
  - **Bajo acoplamiento:** la auditoría depende de eventos de negocio, no del esquema interno del monolito.

- **Notas (Notes):** 
  Registrado en la Issue #104. Decisión de origen: [D-F5-01](../design-docs/documento-diseno.md#d-f5-01-catálogo-y-esquema-de-los-eventos-de-auditoría), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  Cuestiones abiertas de la sección 6.6 que afectan a este ADR:
  - Eventos de fusión y separación de incidencias: los concreta [D-F3-04](../design-docs/documento-diseno.md#d-f3-04-trazabilidad-notificaciones-y-eventos-de-auditoría) (`ReportSubmitted`, `IncidentsMerged`, `IncidentSplit` y `GroupingSuggestionDismissed`) con este mismo sobre; se incorporan al catálogo junto con ADR-27.
  - Si el auditor debe ver el nombre y el email de quien hizo cada cambio, habría que incluirlos en el evento o consultar al monolito; hoy el sobre lleva solo UUID y rol.
  - Si se auditan también las consultas de los auditores, harían falta eventos nuevos en el catálogo.

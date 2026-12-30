# ADR-27: Reportes sobre incidencias resueltas o cerradas; fusionar y separar incidencias

- **Asunto (Issue):** 
  Un reporte puede llegar cuando la incidencia cercana ya está resuelta o cerrada: puede ser que no se arreglara bien o que sea un problema nuevo en el mismo sitio. Además, el operador necesita fusionar duplicados que no se agruparon al reportar (ADR-26) y separar reportes agrupados por error. Hoy no hay fusión ni separación de incidencias, ni forma de deshacer un duplicado una vez creado.
  Estas operaciones mueven reportes, adjuntos e historial entre incidencias y no se pueden deshacer sin dejar rastro, así que hay que decidir cómo se representan en la máquina de estados (ADR-05) y cómo se protegen frente a cambios simultáneos.

- **Decisión (Decision):** 
  - **Reportes sobre incidencias terminadas, según el estado:**
    - Si la incidencia cercana está `RESOLVED`, se sugiere al operador, que decide reabrirla o crear una incidencia nueva.
    - Si está `CLOSED` o `REJECTED`, se crea una incidencia nueva que referencia a la anterior.
  - **Fusionar** (`POST /api/incidents/{targetId}/merge`, `OPERATOR` o `ADMIN`, con `sourceIncidentIds` y `reason`):
    - Nuevo estado terminal **`MERGED`**, alcanzable solo desde `REPORTED` y `VALIDATED`, con **`mergedIntoIncidentId`** apuntando a la incidencia principal.
    - Los reportes y adjuntos de las incidencias absorbidas pasan a la principal (`linkType = MERGED`) y las absorbidas pasan a `MERGED`, con su historial de `StatusChange` intacto.
    - Solo se pueden absorber incidencias en `REPORTED` o `VALIDATED`, para no cancelar trabajo en curso: si una tiene una asignación activa, el operador la devuelve antes a `VALIDATED` (la transición `ASSIGNED → VALIDATED` ya existe). La principal debe estar en un estado activo. El motivo es obligatorio.
  - **Separar** (`POST /api/incidents/{id}/split`, `OPERATOR` o `ADMIN`, con `reportIds`, `targetIncidentId` opcional y `reason`):
    - El operador elige reportes de una incidencia y los mueve a una incidencia nueva (en `REPORTED`, con los datos del primero de ellos) o a otra existente activa (`linkType = SPLIT`). Sus adjuntos se mueven con ellos.
    - La incidencia de origen conserva al menos un reporte.
    - Deshacer una fusión es separar los reportes que llegaron con ella.
  - **Concurrencia:**
    - Fusionar y separar modifican varias incidencias en una sola transacción local. Es la excepción a "una transacción por agregado" (ADR-25), aceptable porque todo vive en la misma base de datos y es una acción poco frecuente de un operador.
    - **Bloqueo optimista** (`@Version` en `Incident`): si otra operación cambió alguna de las incidencias, se devuelve **`409 Conflict`** y el operador repite la acción. También se devuelve `409` si el estado no permite la fusión o la separación, con `ApiError` y `X-Request-ID` como el resto de errores.
    - Si llega un reporte confirmado para una incidencia que acaba de pasar a `MERGED`, se añade a la indicada en `mergedIntoIncidentId`.
  - **Navegación:** `GET /api/incidents/{id}` de una incidencia fusionada devuelve `mergedIntoIncidentId` y el frontend redirige a la principal.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Lógica de Negocio / Dominio.

- **Supuestos (Assumptions):** 
  - Todas las incidencias afectadas viven en el monolito y en su base de datos: la fusión es una transacción local y no necesita una saga.
  - Fusionar y separar son acciones poco frecuentes de un operador, así que los conflictos de concurrencia son raros y basta con repetir la acción.
  - El historial de vínculos de cada reporte (`report_incident_links`, ADR-25) permite saber qué reportes llegaron con cada fusión.

- **Restricciones (Constraints):** 
  - `CLOSED` y `REJECTED` son estados finales de la máquina de estados (ADR-05): un reporte nuevo no los reabre.
  - *Human-in-the-loop* (ia-contexto, §1): ningún ciudadano reabre trabajo municipal ni fusiona incidencias sin revisión del operador.
  - Ningún cambio de estado se hace sin su `StatusChange` (ADR-05), y la entrada en `MERGED` también se publica a la auditoría.
  - Los eventos hacia la auditoría no llevan el texto del reporte ni datos personales (sección 7.6 del documento de diseño).

- **Posiciones (Positions):** 
  Para los reportes sobre incidencias terminadas:
  1. **Crear siempre una incidencia nueva:** es sencillo y no altera incidencias terminadas, pero se pierde la pista de que el problema puede ser el mismo y haberse resuelto mal. Rechazada.
  2. **Reabrir automáticamente la incidencia (`RESOLVED → REOPENED`):** refleja enseguida que el problema sigue, pero un ciudadano reabre trabajo municipal sin revisión y, si era otro problema, se mezclan historiales. Rechazada.
  3. **Según el estado: si está `RESOLVED`, se sugiere al operador, que decide reabrir o crear una incidencia nueva; si está `CLOSED` o `REJECTED`, se crea una incidencia nueva que referencia a la anterior (Seleccionada):** respeta la máquina de estados y el principio *human-in-the-loop* y conserva la relación entre ambas, a cambio de un caso más en la revisión del operador.

  Para fusionar:
  1. **La incidencia absorbida pasa a `REJECTED` con el motivo "duplicada de X":** no añade estados, pero mezcla rechazos reales con duplicados en los totales y en la auditoría, y no hay un enlace navegable a la incidencia principal. Rechazada.
  2. **Estado terminal nuevo `MERGED`, con `mergedIntoIncidentId` apuntando a la incidencia principal (Seleccionada):** la semántica es clara, los enlaces antiguos siguen funcionando y llevan a la principal y los totales excluyen las fusionadas. A cambio, cambia la máquina de estados (ADR-05) y los filtros por estado.

- **Argumento (Argument):** 
  Tratar cada estado terminal según su significado evita tanto perder la relación con una incidencia mal resuelta como reabrir trabajo municipal sin que nadie lo revise. Un estado `MERGED` propio separa los duplicados de los rechazos reales en los totales y en la auditoría, y `mergedIntoIncidentId` mantiene navegables los enlaces que ya tenían los ciudadanos. Limitar la absorción a `REPORTED` y `VALIDATED` impide cancelar trabajo en curso por una fusión, y el bloqueo optimista garantiza que una fusión, una separación y un reporte simultáneos no se pisen ni pierdan reportes.

- **Implicaciones (Implications):** 
  - ADR-05 se amplía con `MERGED` (desde `REPORTED` y `VALIDATED`). `IncidentStatus` añade `MERGED`, que se incorpora también a `acuerdo-api.md` e `ia-contexto.md` (D-F3-05, ADR-25).
  - Los filtros de estado, el mapa (ADR-24) y los totales excluyen `MERGED` por defecto. `IncidentResponse` añade `mergedIntoIncidentId`.
  - DTOs nuevos `MergeIncidentsRequest` y `SplitIncidentRequest`; `incidents` añade `merged_into_incident_id` y `version` (ADR-25).
  - Cada movimiento de un reporte queda en `report_incident_links` con su `actorId` y su `reason` (ADR-25).
  - `IncidentDetailPage` muestra las acciones de fusionar y separar al operador y redirige si la incidencia está fusionada.
  - Prueba prevista (sección 7.4 del documento de diseño): test de integración con dos transacciones concurrentes sobre la misma incidencia, que comprueba el `409 Conflict` y que no se pierde ningún reporte.
  - **Notificaciones (D-F3-04, sin ADR propio):** cada cambio de estado de la incidencia, y cada fusión o separación que mueva un reporte, genera una notificación para cada persona distinta que reportó. Se generan con un *listener* del propio monolito después del *commit*: si falla, se registra en el log con el `incidentId` y no se deshace el cambio de estado (degradación controlada). Las notificaciones del usuario se consultan con la sesión en `GET /api/users/me/notifications` (paginado), que sustituye a `GET /api/notifications/user/{userId}`. Los reportes migrados no tienen autor y no generan notificaciones.
  - **Eventos de auditoría (D-F3-04, sin ADR propio):** amplían el catálogo de ADR-34 con el mismo sobre, en el tema `urbanpulse.incident-events` y con la misma tabla de salida de ADR-35, sin infraestructura nueva para F3:

    | Evento | Cuándo se publica | `incidentId` | `payload` |
    |---|---|---|---|
    | `ReportSubmitted` | Alta de un reporte | Incidencia a la que queda vinculado | `reportId`, `linkType` (`ORIGINAL` o `CITIZEN_CONFIRMED`) y categoría |
    | `IncidentsMerged` | Fusión | Incidencia principal | `sourceIncidentIds`, `movedReportIds` y `reason` |
    | `IncidentSplit` | Separación | Incidencia de origen | `targetIncidentId`, si es nueva, `movedReportIds` y `reason` |
    | `GroupingSuggestionDismissed` | El operador descarta una sugerencia (ADR-26) | Incidencia revisada | `candidateIncidentId` |
    | `IncidentStatusChanged` (ya definido en ADR-34) | Paso de cada incidencia absorbida a `MERGED` | Incidencia absorbida | `previousStatus`, `newStatus = MERGED` y `reason` |

    El actor es el usuario autenticado (UUID y rol); en `ReportSubmitted` es quien reporta. No se envían el texto del reporte ni datos personales. Con estos eventos, la auditoría puede reconstruir el historial completo de cualquier reporte.

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-05](ADR-05-maquina-estados-ciclo-vida-incidencias.md):* Máquina de estados del ciclo de vida. Amplía ADR-05 con el estado terminal `MERGED`, alcanzable desde `REPORTED` y `VALIDATED`; `StatusChange` sigue registrando cada transición.
  - *[ADR-06](ADR-06-manejador-global-excepciones-api.md):* Manejador global de excepciones. El `409 Conflict` se devuelve como `ApiError` con `X-Request-ID`.
  - *[ADR-25](ADR-25-reporte-ciudadano-incidencia-normalizada.md):* Modelo de reporte ciudadano frente a incidencia normalizada. Reportes, `linkType`, historial de vínculos, `mergedIntoIncidentId` y `version`.
  - *[ADR-26](ADR-26-criterio-modo-agrupacion-reportes.md):* Criterio y modo de agrupación de reportes. Las sugerencias que el operador confirma con una fusión y el evento de descarte.
  - *[ADR-24](ADR-24-carga-incidencias-mapa-area-visible.md):* Carga de incidencias en el mapa. El mapa excluye `MERGED` por defecto.
  - *[ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md):* Catálogo y esquema de los eventos de auditoría. `ReportSubmitted`, `IncidentsMerged`, `IncidentSplit` y `GroupingSuggestionDismissed` amplían su catálogo con el mismo sobre.
  - *[ADR-35](ADR-35-envio-eventos-sin-perdidas-outbox-broker.md):* Envío de eventos sin pérdidas. Los eventos de F3 se guardan en la misma tabla de salida y en la misma transacción que el cambio.
  - *[ADR-20](ADR-20-formato-comun-paginacion.md):* Formato común de paginación de `GET /api/users/me/notifications`.
  - *[ADR-32](ADR-32-destino-contexto-mocks-gecor.md):* Destino de UrbanContext, ExternalObservation, los mocks y GECOR. F3 conserva la relación del contexto en fusiones y separaciones, sin modificar automáticamente contextos históricos.

- **Requisitos relacionados (Related requirements):** 
  - **F3:** Unificación de reportes en una incidencia normalizada y trazabilidad de los reportes con ella.
  - **RF12:** Ciclo de vida (nuevo estado terminal `MERGED`).
  - **RF16:** Detección de incidencias duplicadas (fusión de duplicados confirmada por el operador).
  - **RF18:** Auditoría (quién fusionó o separó qué).
  - **F5:** El microservicio de auditoría recoge las fusiones y separaciones.

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación (la nota del final indica lo que ya está hecho):
  - `IncidentStatus` (valor `MERGED`) y `IncidentStatus.canTransitionTo`.
  - Endpoints `POST /api/incidents/{targetId}/merge` y `POST /api/incidents/{id}/split`; DTOs `MergeIncidentsRequest` y `SplitIncidentRequest`.
  - `@Version` en `Incident` y campo `mergedIntoIncidentId` en `IncidentResponse`.
  - *Listener* de notificaciones después del *commit* y `GET /api/users/me/notifications`.
  - Eventos `ReportSubmitted`, `IncidentsMerged`, `IncidentSplit` y `GroupingSuggestionDismissed` en el tema `urbanpulse.incident-events` (ADR-34 y ADR-35).
  - `IncidentDetailPage` (acciones del operador y redirección) y servicios en `frontend/src/services/`.
  - `docs/api/acuerdo-api.md` (estados, endpoints y errores `409`) e `ia-contexto.md` (máquina de estados).
  - Test de integración de concurrencia sobre la misma incidencia.

- **Principios relacionados (Related principles):** 
  - **Human-in-the-Loop:** el operador decide cada fusión, separación y reapertura.
  - **Trazabilidad y auditoría:** ningún movimiento de reportes ni cambio de estado se queda sin registrar.
  - **Degradación controlada:** un fallo al notificar no deshace el cambio de estado.

- **Notas (Notes):** 
  Registrado en la Issue #101. Decisión de origen: [D-F3-03](../design-docs/documento-diseno.md#d-f3-03-reportes-sobre-incidencias-resueltas-o-cerradas-fusionar-y-separar-incidencias), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)). Incluye las notificaciones y los eventos de auditoría de [D-F3-04](../design-docs/documento-diseno.md#d-f3-04-trazabilidad-notificaciones-y-eventos-de-auditoría), que no requiere ADR propio; su historial de vínculos y sus consultas están en ADR-25.
  Fusión de incidencias asignadas (Q-4, [sección 11.1](../design-docs/documento-diseno.md#111-problemas-resueltos)): solo se pueden absorber en una fusión incidencias en `REPORTED` o `VALIDATED`; una incidencia asignada o en curso no se fusiona.
  Cuestión abierta de la sección 6.5 (F4) que afecta a este ADR: confirmar el tratamiento de las instantáneas de contexto en fusiones y separaciones.

- **Nota de implementación (Issue #118):**
  - **Hecho:** el estado `MERGED`, la fusión, la separación, el bloqueo optimista, la redirección a la principal y la interfaz del operador.
  - **Bloqueo optimista:** cada operación incrementa la `version` de todas sus incidencias antes de mover nada, siempre en el mismo orden. Así también chocan dos separaciones que no cambian `reportCount`, y dos operaciones no se bloquean entre sí. El error es `409 CONCURRENT_MODIFICATION`; si es el estado el que no lo permite, `409 INCIDENT_STATE_CONFLICT`.
  - **Título al separar:** los reportes no tienen título, así que `SplitIncidentRequest` añade `title`, obligatorio si se crea una incidencia.
  - **Origen de la separación:** se puede separar una incidencia `RESOLVED`, porque uno de sus reportes puede describir un problema que sigue sin arreglar, pero no una en un estado final.
  - **Reportes para una fusionada:** se sigue la cadena hasta la incidencia que no está fusionada. La categoría y la distancia se comparan con la que eligió el ciudadano, porque el operador ya decidió que la principal es el mismo problema. Las evidencias que llegan después siguen el mismo camino.
  - **Evidencias:** el límite de 4 se aplica al subirlas; una fusión no se rechaza por superarlo.
  - **Auditoría:** cada incidencia absorbida publica su `IncidentStatusChanged` a `MERGED`, y la que nace de una separación, su `IncidentReported`, con la tabla de salida de ADR-35 y en la misma transacción.
  - **Pendiente en otras issues:** `report_incident_links`, las notificaciones y los eventos `ReportSubmitted`, `IncidentsMerged`, `IncidentSplit` y `GroupingSuggestionDismissed` (#119). Hasta entonces, el motivo de una separación hacia una incidencia existente no se guarda. La sugerencia de incidencias `RESOLVED` al operador y la referencia a la anterior cuando está `CLOSED` o `REJECTED` no están en ninguna de las dos issues.

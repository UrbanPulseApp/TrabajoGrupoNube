# ADR-26: Criterio y modo de agrupación de reportes

- **Asunto (Issue):** 
  Con el modelo de reporte e incidencia normalizada (ADR-25) hay que decidir cuándo dos reportes describen el mismo problema y quién lo decide. Un criterio demasiado amplio junta problemas distintos (dos farolas a 30 m) y uno demasiado estricto deja duplicados. La agrupación automática es irreversible para el ciudadano, que deja de ver "su" incidencia.
  Hoy solo existe la detección preventiva de ADR-11: `GET /api/incidents/duplicates` busca en `REPORTED`, `VALIDATED`, `ASSIGNED` e `IN_PROGRESS`, pero no en `REOPENED`, que el frontend sí considera abierta; el backend usa 50 m por defecto y `ReportPage` consulta con 60 m; y el aviso no vincula nada: si el ciudadano continúa, se crea otra incidencia, y si desiste, su aviso no queda registrado.

- **Decisión (Decision):** 
  Agrupación **mixta**: el ciudadano confirma al reportar y, si no lo hace, el sistema sugiere candidatas que el operador confirma o descarta. Nada se agrupa sin que una persona lo confirme (*human-in-the-loop*).
  - **Criterio de candidata:** misma categoría, distancia menor o igual que el radio (prefiltro por *bounding box* y Haversine, como en ADR-11) e incidencia en un estado activo: `REPORTED`, `VALIDATED`, `ASSIGNED`, `IN_PROGRESS` y, a diferencia de hoy, `REOPENED`. Mientras la incidencia está activa no hace falta ventana temporal; las incidencias resueltas o cerradas se tratan en ADR-27.
  - **Radio:** un único valor configurable, `REPORT_GROUPING_RADIUS_METERS`, con 50 m como valor inicial, que usan tanto el backend como `ReportPage`. El valor es una hipótesis (H-F3-1) que se calibrará con los datos históricos de GECOR y se valida con el cliente.
  - **Confirmación del ciudadano:** si al reportar elige una candidata ("es la misma"), el reporte se añade a ella (`linkType = CITIZEN_CONFIRMED`) y no se crea incidencia.
  - **Sugerencias al operador:** si el reporte crea una incidencia nueva, el backend calcula sus candidatas al consultarlas (no se guardan) y el operador las ve en la incidencia en `REPORTED`: `GET /api/incidents/{id}/grouping-suggestions` (`OPERATOR` y `ADMIN`) devuelve como máximo 10 incidencias candidatas con su distancia. El operador decide entre fusionar (ADR-27), descartar la sugerencia o validar.
  - **Descartes:** `POST /api/incidents/{id}/grouping-suggestions/{candidateId}/dismiss` (`OPERATOR` y `ADMIN`) guarda el descarte (tabla `grouping_dismissals`) para no volver a sugerir esa candidata.
  - **Mismo ciudadano, misma incidencia:** se admite el reporte (puede aportar una foto nueva), pero `reportCount` cuenta personas distintas.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Dominio / Consultas espaciales.

- **Supuestos (Assumptions):** 
  - Un radio de 50 m con la misma categoría identifica bien los duplicados (hipótesis H-F3-1, pendiente de calibrar con GECOR).
  - Los radios de interés siguen siendo pequeños, así que el prefiltro por *bounding box* y Haversine de ADR-11 sigue siendo suficiente.
  - El número de candidatas de una incidencia es pequeño, por lo que se pueden calcular al consultarlas sin guardarlas.

- **Restricciones (Constraints):** 
  - *Human-in-the-loop* (ia-contexto, §1): el sistema sugiere y una persona decide; no se agrupan reportes automáticamente sin confirmación humana (no objetivo N2 del documento de diseño).
  - La detección sigue siendo orientativa y no bloquea el alta del reporte (ADR-11).
  - El backend y el frontend usan el mismo radio, configurado fuera del código.

- **Posiciones (Positions):** 
  1. **Agrupación automática: el backend vincula el reporte a la incidencia candidata más cercana si cumple el criterio:** no da trabajo al operador y el mapa queda limpio desde el primer momento, pero produce falsos positivos invisibles, contradice el principio *human-in-the-loop* y un error mezcla historiales y asignaciones. Rechazada.
  2. **Solo manual: cada reporte crea una incidencia y el operador fusiona cuando detecta duplicados:** no hay errores automáticos, pero es casi la situación actual y depende de que el operador encuentre los duplicados sin ayuda. Rechazada.
  3. **Mixta: el ciudadano confirma al reportar y, si no, el sistema sugiere candidatas que el operador confirma o descarta (Seleccionada):** aprovecha la detección preventiva que ya existe, nadie agrupa sin que una persona lo confirme y el operador decide en el momento de validar, que ya forma parte de su trabajo. A cambio, hay que desarrollar las sugerencias y su revisión, y los duplicados no confirmados siguen visibles hasta que el operador los revisa.

- **Argumento (Argument):** 
  La agrupación mixta reparte la decisión entre quien mejor conoce cada caso: el ciudadano, que está viendo el problema cuando reporta, y el operador, que ya revisa cada incidencia al validarla. Reutilizar el criterio espacial de ADR-11, ampliado a `REOPENED` y con un radio único configurable, hace que el aviso al ciudadano y la sugerencia al operador usen la misma regla, y guardar los descartes evita repetir sugerencias ya revisadas. Como ninguna agrupación ocurre sin confirmación humana y cualquier error se puede separar (ADR-27), el riesgo de unir problemas distintos (R-4) queda acotado.

- **Implicaciones (Implications):** 
  - `GET /api/incidents/duplicates` (ADR-11) se mantiene como paso de la confirmación del ciudadano, incluye `REOPENED` y usa el radio configurable. La detección preventiva pasa a ser el momento en que el ciudadano se suma a una incidencia existente.
  - Nuevos endpoints de sugerencias y descartes; DTO nuevo `GroupingSuggestionResponse` y tabla `grouping_dismissals`.
  - `ReportPage` deja de consultar con 60 m y envía el reporte con la incidencia elegida (`POST /api/reports` con `targetIncidentId`, ADR-25).
  - El operador tiene una tarea más al validar; el panel le ofrece un acceso directo a las incidencias "con sugerencias de agrupación" (ADR-23).
  - Los duplicados migrados de las incidencias existentes aparecen como sugerencias, sin fusiones automáticas (D-F3-05, ADR-25).
  - El descarte de una sugerencia se publica como evento `GroupingSuggestionDismissed` hacia la auditoría (D-F3-04, ADR-27).

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-11](ADR-11-deteccion-preventiva-incidencias-duplicadas.md):* Detección preventiva de duplicados. Amplía ADR-11: incluye `REOPENED`, usa un radio único configurable (`REPORT_GROUPING_RADIUS_METERS`) y la confirmación del ciudadano vincula su reporte a la incidencia elegida.
  - *[ADR-25](ADR-25-reporte-ciudadano-incidencia-normalizada.md):* Modelo de reporte ciudadano frente a incidencia normalizada. Los reportes que se agrupan y el `linkType` `CITIZEN_CONFIRMED`.
  - *[ADR-27](ADR-27-fusion-separacion-incidencias.md):* Fusionar y separar incidencias. Trata los reportes sobre incidencias resueltas o cerradas, la fusión que confirma una sugerencia y la separación que deshace un error.
  - *[ADR-23](ADR-23-alcance-dashboard-vista-por-rol.md):* Alcance del dashboard y vista por rol. Acceso directo del operador a las sugerencias de agrupación pendientes.
  - *[ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md):* Catálogo y esquema de los eventos de auditoría. `GroupingSuggestionDismissed` usa el mismo sobre.

- **Requisitos relacionados (Related requirements):** 
  - **F3:** Unificación en una única incidencia normalizada de los reportes de distintos ciudadanos.
  - **RF16:** Detección de incidencias duplicadas.
  - **RF09:** Validación y rechazo con registro de motivos (el operador revisa las sugerencias al validar).

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación (las notas del final indican lo que ya está hecho):
  - Variable de configuración `REPORT_GROUPING_RADIUS_METERS` (backend y frontend).
  - `IncidentService#findDuplicates` con `REOPENED` y el radio configurable.
  - Endpoints `GET /api/incidents/{id}/grouping-suggestions` y `POST /api/incidents/{id}/grouping-suggestions/{candidateId}/dismiss`; DTO `GroupingSuggestionResponse`.
  - Tabla `grouping_dismissals`.
  - `frontend/src/pages/ReportPage.jsx`, `IncidentDetailPage` (sugerencias del operador) y servicios en `frontend/src/services/`.
  - `docs/api/acuerdo-api.md` (endpoints de sugerencias y descartes).

- **Principios relacionados (Related principles):** 
  - **Human-in-the-Loop:** el sistema sugiere y la persona decide.
  - **Evolución incremental:** se reutiliza el cálculo espacial existente, sin PostGIS.
  - **Configuración externa:** el radio se ajusta por configuración y no en el código.

- **Notas (Notes):** 
  Registrado en la Issue #101. Decisión de origen: [D-F3-02](../design-docs/documento-diseno.md#d-f3-02-criterio-y-modo-de-agrupación-de-reportes), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  Cuestiones abiertas de la sección 6.4 que afectan a este ADR:
  - Radio de agrupación: 50 m para todas las categorías o uno por categoría (por ejemplo, mayor para árboles caídos que para farolas). Se calibrará con GECOR (H-F3-1) y se valida con el cliente.

- **Nota de implementación (Issue #117):**
  - **Hecho:** el criterio de candidata (`ReportGroupingCriterion`), el radio configurable, `REOPENED` en `GET /api/incidents/duplicates` y la confirmación del ciudadano en `ReportPage` y `POST /api/reports`.
  - **Radio:** vive solo en el backend. `ReportPage` no envía `radiusMeters`, así que la API aplica siempre el valor configurado y no hay una segunda variable en el frontend que pueda quedar distinta.
  - **Confirmación:** el formulario pregunta en el primer paso, antes de pedir la categoría, y por eso muestra las incidencias cercanas de cualquier categoría. Al elegir una, el reporte toma su categoría.
  - **La candidata puede cambiar:** el backend repite la comprobación al guardar. Si ya no cumple el criterio responde `409 REPORT_TARGET_NOT_ELIGIBLE` y el formulario vuelve a buscar y a preguntar.
  - **Pendiente en otras issues:** sugerencias al operador y descartes (#118).

- **Nota de implementación (Issue #118):**
  - **Sugerencias y descartes:** hechos (`GroupingSuggestionService`), con el mismo criterio y radio que el alta de reportes. El operador los revisa en `IncidentDetailPage`.
  - **Un descarte vale en los dos sentidos:** si se descarta B al revisar A, tampoco se sugiere A al revisar B, porque la decisión es que son problemas distintos.
  - **Separar también descarta:** los reportes separados suelen quedar al lado de la incidencia de origen, así que sin esto el sistema propondría volver a unirlos.
  - **Pendiente en otras issues:** el evento `GroupingSuggestionDismissed` (#119).

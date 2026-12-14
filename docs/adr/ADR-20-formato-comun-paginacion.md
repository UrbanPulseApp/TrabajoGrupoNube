# ADR-20: Formato común de paginación y endpoints afectados

- **Asunto (Issue):**
  Las lecturas masivas no deben transferir colecciones ilimitadas ni obligar a cada cliente a manejar un formato diferente. `GET /api/incidents` ya usa `page`, `size`, ordenación y el formato de página de Spring; F1 define que el mapa es una consulta acotada por área, no una lista paginada.

- **Decisión (Decision):**
  Mantener el formato de página de Spring existente y extenderlo a los listados que puedan crecer sin un límite natural:
  - Parámetros: `page` (base 0, por defecto `0`), `size` (por defecto `20`, máximo `100`) y ordenación con un orden estable.
  - Mantener el contrato existente de `GET /api/incidents`; no introducir un sobre alternativo ni paginación por cursor en esta iteración.
  - Aplicar el formato a los listados masivos de reportes F3 y eventos/historial F5, además de los listados existentes sin límite natural una vez confirmada su cardinalidad.
  - No paginar el mapa F1 por bbox, los agregados/contadores ni `GET /api/incidents/{id}/status-changes` mientras este historial siga acotado según el diseño.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  API / Rendimiento.

- **Supuestos (Assumptions):**
  - Los consumidores pueden iterar páginas para obtener un conjunto completo.
  - El formato actual de Spring Data es compatible con los clientes del proyecto y se conserva para `GET /api/incidents`.
  - Algunas colecciones asociadas a un recurso podrían tener un límite natural; su cardinalidad debe comprobarse antes de exigir paginación.

- **Restricciones (Constraints):**
  - Validar `page`, `size` y campos de ordenación permitidos; no aceptar tamaños sin límite.
  - Usar orden estable para que los elementos no cambien arbitrariamente entre páginas.
  - No paginar endpoints de detalle, agregados ni la consulta espacial del mapa que limita resultados por bbox e informa `totalInBounds`/`truncated`.
  - Para asignaciones/adjuntos por incidencia y listados existentes, documentar y hacer cumplir el límite natural si no se paginan.

- **Posiciones (Positions):**
  1. **Extender el formato Spring existente (Seleccionada):** mantiene compatibilidad y reutiliza Spring Data; los clientes quedan ligados a la serialización actual.
  2. **Crear un sobre propio o usar cursores en todos los listados:** desacopla el contrato del framework y puede mejorar recorridos de conjuntos cambiantes, pero rompe el endpoint vigente y añade complejidad no justificada por las mediciones actuales.

- **Argumento (Argument):**
  Reutilizar la paginación de `GET /api/incidents` evita una migración incompatible y estandariza los listados que pueden crecer. Las excepciones se limitan a consultas acotadas o agregadas: paginar el mapa escondería parte del área visible y paginar contadores no aporta valor.

- **Implicaciones (Implications):**
  - Los listados de reportes F3 y los eventos/historial de auditoría F5 deben aceptar `page` y `size`, con los topes y el formato común.
  - Revisar `GET /api/opendata/incidents`, `GET /api/incidents/{id}/assignments`, `GET /api/incidents/{id}/attachments` y `GET /api/users/me/notifications`; paginar los que puedan crecer sin cota o documentar y hacer cumplir su límite natural.
  - No cambiar el comportamiento espacial `items`/`totalInBounds`/`truncated` definido por ADR-24.
  - Actualizar el contrato API y los clientes afectados al implementar los cambios, sin alterar endpoints que no sean lecturas masivas.

- **Decisiones relacionadas (Related decisions):**
  - [D-RA1-01](../design-docs/documento-diseno.md#d-ra1-01-formato-común-de-paginación-y-endpoints-afectados): formato y alcance de paginación.
  - [ADR-08](ADR-08-busqueda-filtrado-paginado-mapas.md): paginación/filtrado existentes y consulta espacial.
  - [ADR-24](ADR-24-carga-incidencias-mapa-area-visible.md): excepción para mapa por área visible con aviso de truncamiento.
  - [ADR-25](ADR-25-reporte-ciudadano-incidencia-normalizada.md): listados de reportes F3.
  - [ADR-36](ADR-36-base-datos-auditoria-solo-insercion.md): consultas de auditoría F5.

- **Requisitos relacionados (Related requirements):**
  - **RA1:** paginación de lecturas masivas.
  - **D-F1-03:** consulta del mapa por bbox con truncamiento.
  - **F3/F5:** listados de reportes y de auditoría.

- **Artefactos relacionados (Related artifacts):**
  - `GET /api/incidents` y el formato de página existente.
  - Listados de GECOR, asignaciones, adjuntos y notificaciones cuya cardinalidad debe revisarse.
  - `GET /api/incidents/{id}/reports`, `GET /api/users/me/reports`, `GET /api/audit/events` y `GET /api/audit/incidents/{incidentId}/history`.
  - `docs/api/acuerdo-api.md` y los clientes frontend de los listados.

- **Principios relacionados (Related principles):**
  - **Respuestas acotadas:** evitar transferencias de colecciones ilimitadas.
  - **Compatibilidad:** conservar el formato ya usado por los clientes.
  - **Semántica de consulta:** una página no debe ocultar puntos de un mapa acotado por área.

- **Notas (Notes):**
  Registrado en la Issue #100. Decisión de origen: [D-RA1-01](../design-docs/documento-diseno.md#d-ra1-01-formato-común-de-paginación-y-endpoints-afectados), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  La cardinalidad de asignaciones y adjuntos por incidencia y la compatibilidad exacta del formato con los consumidores de F3/F5 deben confirmarse durante la implementación.

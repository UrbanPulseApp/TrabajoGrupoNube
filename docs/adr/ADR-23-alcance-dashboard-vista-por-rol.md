# ADR-23: Alcance del dashboard frente a Explorar y Analítica, y vista por rol

- **Asunto (Issue):** 
  El enunciado de F1 pide un dashboard para operadores municipales y técnicos con un mapa de incidencias, indicadores generales y filtrado. Hoy ya existen un mapa público (`ExplorePage`, en `/`) y una página de indicadores (`/analitica`, solo `OPERATOR`, `ADMIN` y `ANALYST`), pero no hay una vista de trabajo para el personal municipal, y `TECHNICIAN` no tiene acceso a la analítica.
  Hay que decidir si el dashboard es una página nueva o una ampliación de alguna de las existentes, y qué ve cada rol. La decisión afecta a la seguridad (qué datos internos llegan a vistas públicas) y a la estructura del frontend.

- **Decisión (Decision):** 
  - **Página nueva Panel (`/panel`)** en la SPA, solo para el personal municipal (`OPERATOR`, `TECHNICIAN` y `ADMIN`), que reutiliza los componentes del mapa y de los filtros.
  - **Tres zonas con los mismos filtros:** indicadores arriba, mapa con las incidencias y lista de trabajo paginada. Al cambiar un filtro se actualizan las tres, porque el backend aplica la misma consulta a la lista, al mapa y a los indicadores (D-F1-02).
  - **Valores por defecto según el rol:**
    - **`OPERATOR` y `ADMIN`:** todas las incidencias activas, con accesos directos a "pendientes de validar" y "con sugerencias de agrupación" (F3, ADR-26).
    - **`TECHNICIAN`:** filtro "asignadas a mí" activado por defecto; puede quitarlo para ver el resto.
  - **Roles sin panel:** `ANALYST`, `AUDITOR` y `CITIZEN` no ven el panel; tienen `/analitica`, el dashboard de auditoría (D-F5-06) y `ExplorePage`, respectivamente.
  - **Sin roles nuevos:** se añade una ruta y una entrada de menú para `IS_STAFF` (`AuthContext.jsx`) y las reglas correspondientes en `SecurityConfiguration`.
  - `ExplorePage` sigue siendo la vista pública del ciudadano y `/analitica`, el análisis territorial e histórico del analista; ninguna de las dos cambia de propósito.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Frontend / Seguridad.

- **Supuestos (Assumptions):** 
  - El panel solo usa datos del monolito: no llama a la auditoría ni al contexto externo para pintarse (D-RA3-02).
  - Los filtros comunes, los indicadores y su endpoint los fija D-F1-02, que no requiere ADR propio y se recoge en este.
  - El número de reportes de cada incidencia (`reportCount`) lo aporta la unificación de reportes de F3 (ADR-25), que se implementa antes que el panel.

- **Restricciones (Constraints):** 
  - Separación entre lo público y lo interno: los endpoints públicos no deben acabar devolviendo datos internos del personal municipal.
  - El panel solo muestra datos que ya ve el personal municipal, y el filtro "asignadas a mí" usa el usuario de la sesión, no un identificador enviado por el cliente (sección 7.6 del documento de diseño).
  - Cualquier endpoint nuevo necesita su regla en `SecurityConfiguration` y su control de visibilidad por rol en `AuthContext.jsx` (ADR-12).

- **Posiciones (Positions):** 
  1. **Ampliar `ExplorePage` con bloques que solo ve el personal municipal:** reutiliza la página que ya existe, pero mezcla la vista pública con la interna, llena la página de condiciones por rol y los endpoints públicos acabarían devolviendo datos internos. Rechazada.
  2. **Página nueva `/panel` para el personal municipal, que reutiliza los componentes del mapa y de los filtros, con valores por defecto según el rol (Seleccionada):** separa con claridad lo público de lo interno, con permisos explícitos, y cada rol ve primero su trabajo. A cambio, es una página más que mantener.
  3. **Ampliar `/analitica` con el mapa y los filtros:** ya tiene indicadores, pero la analítica es histórica y para `ANALYST`, que no gestiona incidencias, y habría que abrirla a `TECHNICIAN`. Rechazada.
  4. **Dashboard en Grafana:** da gráficos sin programar, pero Grafana es para la observabilidad técnica (D-RA4-01), no tiene los roles de la aplicación ni permite actuar sobre las incidencias. Rechazada.

- **Argumento (Argument):** 
  Una página propia para el personal municipal mantiene separadas la vista pública del ciudadano, el análisis histórico del analista y el trabajo diario de operadores y técnicos, con permisos explícitos para cada una. Reutilizar los componentes del mapa y de los filtros limita el coste de mantener una página más, y los valores por defecto por rol hacen que cada persona vea primero su trabajo: el operador, lo pendiente de validar y agrupar; el técnico, lo que tiene asignado.

- **Implicaciones (Implications):** 
  - Nueva ruta `/panel` (`DashboardPage`), entrada de menú para `IS_STAFF` en `AuthContext.jsx`, servicio en `frontend/src/services/` y nuevas reglas en `SecurityConfiguration`, sin roles nuevos.
  - **Indicadores y filtros (D-F1-02, sin ADR propio):**
    - Endpoint nuevo `GET /api/dashboard/summary` (`OPERATOR`, `TECHNICIAN` y `ADMIN`), con los mismos filtros que la lista y el mapa, calculado en la base de datos con `GROUP BY`. No se amplía `GET /api/analytics/summary`, cuyos permisos incluyen a `ANALYST` y no a `TECHNICIAN`. DTO nuevo `DashboardSummaryResponse`.
    - Indicadores: incidencias por estado activo (pendientes de validar, sin asignar, asignadas, en curso y reabiertas); altas y resoluciones en el periodo filtrado; tiempo medio hasta la validación y hasta la resolución, calculado con `StatusChange` en el propio monolito; reparto por categoría y por distrito; incidencias con más reportes y sugerencias de agrupación pendientes (F3). Para el técnico, sus asignaciones por estado.
    - Filtros comunes a la lista, el mapa y los indicadores: estado (varios), categoría (varias), distrito, rango de fechas, texto, "asignadas a mí" (asignación activa con `technicianId` igual al usuario) y "con varios reportes". Las incidencias sin distrito aparecen como "Sin distrito".
    - Una clase de filtros y una `Specification` JPA compartidas por `GET /api/incidents`, `GET /api/incidents/map` (ADR-24) y `GET /api/dashboard/summary`, para que los números coincidan siempre con lo que se ve. `GET /api/incidents` añade los filtros `district`, `assignedToMe` (exige sesión y solo lo usa el personal municipal), `minReports` y estado y categoría múltiples.
    - Los tiempos entre estados no se piden a la auditoría (D-F5-06): el panel operativo no depende de un servicio restringido y con consistencia eventual.
    - Si las consultas de agregados resultan lentas, se valorará una caché corta, siempre a partir de una medición con k6 (D-RA4-02). Medido y resuelto en [ADR-38](ADR-38-cache-indicadores-panel-redis.md): caché en Redis de 60 s.
  - Los indicadores son una zona independiente: si `GET /api/dashboard/summary` es lento o falla, el mapa y la lista siguen funcionando y los indicadores muestran "no disponible" (sección 7.4 del documento de diseño).
  - La lista de trabajo va paginada con el formato común de RA1 (D-RA1-01); el mapa no, por ser una consulta acotada por área y límite (ADR-24).
  - No se usa CQRS ni réplica de lectura por ahora: el volumen actual no lo justifica y se reevaluará con mediciones de k6.

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-01](ADR-01-seleccion-react-frontend.md):* Selección de React para el frontend. El panel es una página más de la SPA; ADR-01 sigue vigente.
  - *[ADR-08](ADR-08-busqueda-filtrado-paginado-mapas.md):* Paginación en servidor y filtros de búsqueda para mapas. La lista de trabajo es paginada y los filtros se aplican en el servidor.
  - *[ADR-12](ADR-12-autenticacion-multirol-bcrypt-rbac.md):* Autenticación multirol y RBAC. Sin roles nuevos; `TECHNICIAN` accede al panel y a sus indicadores.
  - *[ADR-24](ADR-24-carga-incidencias-mapa-area-visible.md):* Carga de muchas incidencias en el mapa. Fija cómo pide y pinta el panel las incidencias del mapa con los filtros comunes.
  - *[ADR-25](ADR-25-reporte-ciudadano-incidencia-normalizada.md):* Modelo de reporte ciudadano frente a incidencia normalizada. Origen de `reportCount`, que usan el filtro "con varios reportes" y el indicador de incidencias con más reportes.
  - *[ADR-26](ADR-26-criterio-modo-agrupacion-reportes.md):* Criterio y modo de agrupación de reportes. Origen del acceso directo "con sugerencias de agrupación" del operador.
  - *[ADR-37](ADR-37-rol-auditor-autorizacion-microservicio.md):* Rol AUDITOR. `AUDITOR` no ve el panel: tiene el dashboard de auditoría.
  - *[ADR-20](ADR-20-formato-comun-paginacion.md):* Formato común de paginación; la lista de trabajo del panel se pagina.
  - *[ADR-38](ADR-38-cache-indicadores-panel-redis.md):* Caché en Redis de los indicadores del panel.

- **Requisitos relacionados (Related requirements):** 
  - **F1:** Dashboard para los operadores municipales y técnicos con un mapa de incidencias, indicadores generales y filtrado.
  - **RF02:** Permisos por rol.
  - **RF07:** Búsqueda y filtrado.
  - **RF08:** Mapa y capas urbanas.
  - **RF21:** Identificación por barrio y distrito (filtro y reparto por distrito).

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación (las notas del final indican lo que ya está hecho):
  - Página `DashboardPage` (`/panel`) y entrada de menú para `IS_STAFF` en `frontend/src/context/AuthContext.jsx`.
  - Servicio del panel en `frontend/src/services/`.
  - `GET /api/dashboard/summary` y `DashboardSummaryResponse` en el monolito.
  - Clase de filtros y `Specification` compartidas por `GET /api/incidents`, `GET /api/incidents/map` y `GET /api/dashboard/summary`.
  - Reglas nuevas en `SecurityConfiguration`.
  - `docs/api/acuerdo-api.md` (endpoints y permisos del panel).

- **Principios relacionados (Related principles):** 
  - **Mínimo privilegio:** cada rol accede solo a las vistas que necesita y lo público no recibe datos internos.
  - **Separación de responsabilidades:** vista pública, análisis histórico y trabajo diario son páginas distintas.
  - **Evolución incremental:** sin CQRS, réplicas ni cachés hasta que una medición lo justifique.

- **Notas (Notes):** 
  Registrado en la Issue #101. Decisión de origen: [D-F1-01](../design-docs/documento-diseno.md#d-f1-01-alcance-del-dashboard-frente-a-explorar-y-analítica-y-vista-por-rol), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)). Incluye los indicadores y el endpoint de agregados de [D-F1-02](../design-docs/documento-diseno.md#d-f1-02-indicadores-y-endpoint-de-agregados), que no requiere ADR propio.
  Prioridad (Q-3, [sección 11.1](../design-docs/documento-diseno.md#111-problemas-resueltos)): no se añade campo de prioridad a la incidencia; el panel filtra por número de reportes y antigüedad.
  Cuestiones abiertas de la sección 6.2 que afectan a este ADR:
  - Si basta con actualizar el panel al cambiar filtros o mover el mapa, o se necesita refresco periódico. La decisión no incluye actualizaciones en tiempo real.
  - Qué indicadores considera imprescindibles el cliente para operadores y para técnicos.

- **Nota de implementación (Issue #120):** los filtros comunes son `IncidentFilterRequest`, `IncidentFilterResolver` e `IncidentSpecifications`, y ya los usan `GET /api/incidents` y `GET /api/incidents/map`. «Sin distrito» se pide con `district=NONE`.

- **Nota de implementación (Issue #121):** `GET /api/dashboard/summary` usa la misma `Specification` que la lista y el mapa, así que los números coinciden con lo que se ve. Los hechos del periodo (altas, resoluciones y tiempos medios) usan la fecha de cada hecho y no aplican el filtro de estado. Las sugerencias de agrupación pendientes se añadirán cuando existan sus endpoints ([#118](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/118)).

- **Nota de implementación (Issue #122):** el panel está en `DashboardPage` (`/panel`).
  - Los filtros viajan en la URL, así que se conservan al volver de una incidencia y se pueden compartir. Sin parámetros se aplica la vista por defecto del rol.
  - El operador tiene los accesos directos «Activas», «Pendientes de validar» y «Todas»; el técnico, «Asignadas a mí», «Activas» y «Todas». Falta «con sugerencias de agrupación», que depende de [#118](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/118).
  - Se actualiza al cambiar un filtro, al mover el mapa (solo el mapa) y con el botón «Actualizar»; no hay refresco periódico.

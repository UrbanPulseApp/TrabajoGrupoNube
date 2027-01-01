# ADR-24: Carga de muchas incidencias en el mapa por área visible

- **Asunto (Issue):** 
  Hoy el mapa (`getMapIncidents` en `IncidentService.js`) pide `GET /api/incidents/map` con un *bounding box* de todo el mundo y `limit=5000`; el backend devuelve como máximo las 5000 más recientes, con la descripción completa, e `IncidentMarkersLayer` pinta un marcador por incidencia, sin agrupación. Con más datos, el mapa se recorta sin avisar, la respuesta pesa más y el navegador se ralentiza; además, los filtros y contadores de `ExplorePage`, calculados en el navegador sobre esa lista, serían incorrectos sin avisar.
  RA1 exige paginación en las lecturas masivas, pero paginar un mapa ("página 1 de 20") no tiene sentido para quien lo mira. Hay que decidir cómo carga el panel de F1 (ADR-23) muchas incidencias en el mapa.

- **Decisión (Decision):** 
  - **Área visible con los filtros comunes:** el panel pide `GET /api/incidents/map` con el *bounding box* del área visible y los filtros comunes de la lista y los indicadores (D-F1-02), y vuelve a pedir al mover el mapa, cancelando la petición anterior con `AbortController`, como ya se hace en `ExplorePage`.
  - **Límite con aviso de recorte:** la respuesta pasa de lista a objeto (`MapIncidentsResponse`, que envuelve a `MapIncidentResponse`) con `items`, `totalInBounds` (cuántas incidencias hay en el área) y `truncated` (si se ha recortado). Si se recorta, se devuelven las más recientes y el mapa avisa de que hay que acercarse o filtrar.
  - **DTO mínimo:** el DTO del mapa queda en lo mínimo para pintar: identificador, título, categoría, estado, coordenadas, fecha y `reportCount` (ADR-25). Se quita `description`, que se pide al abrir la vista previa.
  - **Solo activas por defecto:** el mapa muestra por defecto las incidencias activas.
  - **Agrupación en el cliente:** los marcadores se agrupan en el frontend con una librería de agrupación para Leaflet.
  - **Fuera de la paginación común:** el endpoint es una lectura acotada (área y límite), no masiva, y por eso no se pagina; la lista de trabajo del panel sí va paginada (D-RA1-01).
  - La agregación en el servidor por cuadrícula según el zoom queda como evolución si las mediciones lo justifican.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Integración / Rendimiento.

- **Supuestos (Assumptions):** 
  - El endpoint con *bounding box* de ADR-08 se reutiliza: solo cambian los filtros, el formato de respuesta y el uso que hace el frontend.
  - `GET /api/incidents/map` solo lo usa nuestro frontend, así que el cambio de formato de su respuesta no rompe a otros consumidores.
  - Con zoom suficiente o con filtros, el número de incidencias del área visible queda por debajo del límite en el uso normal del panel.

- **Restricciones (Constraints):** 
  - RA1: las lecturas masivas se paginan con el formato común; D-RA1-01 recoge el mapa como excepción explícita (bbox y `truncated`).
  - Un mapa no puede mostrar una parte de los puntos sin avisar: el recorte debe ser visible para el usuario.
  - No se incorpora PostGIS ni otra infraestructura sin un problema observable (principio de evolución incremental, ADR-11).
  - El endpoint sigue siendo público, así que su DTO no incluye datos internos.

- **Posiciones (Positions):** 
  1. **Mantener la carga actual (todo el mundo, límite 5000):** no requiere cambios, pero se recorta sin avisar, no escala e incumple el espíritu de RA1. Rechazada.
  2. **Pedir solo el área visible con los filtros, con un límite y un aviso de recorte, y agrupar los marcadores en el cliente (Seleccionada):** reutiliza el endpoint con *bounding box* (ADR-08), requiere poco desarrollo y la respuesta depende de lo que se ve. A cambio, con poco zoom sobre toda la ciudad puede alcanzarse el límite y se añade una librería de agrupación al frontend.
  3. **Agregación en el servidor por cuadrícula según el zoom (recuentos por celda) y puntos individuales con zoom alto:** da una respuesta de tamaño constante con cualquier volumen, pero las consultas son más complejas y probablemente requiere PostGIS, que hoy no se usa. Pospuesta como evolución si las mediciones lo justifican.
  4. **Mapa paginado:** cumple RA1 al pie de la letra, pero un mapa con una parte de los puntos engaña al usuario. Rechazada.

- **Argumento (Argument):** 
  Pedir solo lo que se ve, con los mismos filtros que la lista y los indicadores, acota el tamaño de la respuesta sin engañar al usuario: si hay más incidencias que el límite, `totalInBounds` y `truncated` lo dicen y el mapa pide acercarse o filtrar. Agrupar los marcadores en el cliente mantiene el mapa legible con cientos de incidencias en la misma zona, y todo se consigue reutilizando el *bounding box* de ADR-08, sin PostGIS ni consultas por cuadrícula mientras el volumen no lo exija.

- **Implicaciones (Implications):** 
  - Cambia el formato de respuesta de `GET /api/incidents/map` (de lista a objeto con `items`); el endpoint, que hoy no figura en `acuerdo-api.md`, se documenta por fin en el contrato.
  - DTO nuevo `MapIncidentsResponse`; `MapIncidentResponse` pierde `description` y añade `reportCount` (ADR-25).
  - El endpoint comparte la clase de filtros y la `Specification` de `GET /api/incidents` y `GET /api/dashboard/summary` (D-F1-02, ADR-23), así que el mapa, la lista y los indicadores muestran los mismos datos.
  - Los filtros de estado y el mapa excluyen por defecto las incidencias fusionadas (`MERGED`, ADR-27).
  - El frontend añade una librería de agrupación de marcadores para Leaflet; ADR-01 sigue vigente.
  - ADR-08 sigue vigente y se amplía: conserva el tratamiento espacial por *bounding box* y queda fuera de la paginación común de RA1.
  - Prueba prevista (sección 7.4 del documento de diseño): test de integración con datos por encima del límite que comprueba que se devuelven las más recientes con `truncated = true`.

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-08](ADR-08-busqueda-filtrado-paginado-mapas.md):* Paginación en servidor y filtros de búsqueda para mapas. Amplía ADR-08: el mapa pide solo el área visible con los filtros comunes, avisa del recorte y queda fuera de la paginación común.
  - *[ADR-01](ADR-01-seleccion-react-frontend.md):* Selección de React para el frontend. Añade una librería de agrupación de marcadores para Leaflet; ADR-01 sigue vigente.
  - *[ADR-11](ADR-11-deteccion-preventiva-incidencias-duplicadas.md):* Detección preventiva de duplicados. Mismo criterio de no incorporar PostGIS sin un problema observable.
  - *[ADR-23](ADR-23-alcance-dashboard-vista-por-rol.md):* Alcance del dashboard y vista por rol. El panel es el principal consumidor de este mapa.
  - *[ADR-25](ADR-25-reporte-ciudadano-incidencia-normalizada.md):* Modelo de reporte ciudadano frente a incidencia normalizada. Origen de `reportCount` en el DTO del mapa.
  - *[ADR-27](ADR-27-fusion-separacion-incidencias.md):* Fusionar y separar incidencias. El mapa excluye `MERGED` por defecto.
  - *[ADR-20](ADR-20-formato-comun-paginacion.md):* Formato común de paginación; recoge `GET /api/incidents/map` como excepción por bbox y truncamiento.

- **Requisitos relacionados (Related requirements):** 
  - **F1:** Dashboard con un mapa que incluya, al menos, las incidencias.
  - **RA1:** Paginación de los servicios REST de lectura masiva (el mapa es una excepción acotada por área y límite).
  - **RF07:** Búsqueda y filtrado.
  - **RF08:** Mapa y capas urbanas.

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación (las notas del final indican lo que ya está hecho):
  - `GET /api/incidents/map` con los filtros comunes y la respuesta `MapIncidentsResponse` (`items`, `totalInBounds` y `truncated`).
  - `MapIncidentResponse` sin `description` y con `reportCount`.
  - `getMapIncidents` en `frontend/src/services/IncidentService.js` e `IncidentMarkersLayer`, con la librería de agrupación de marcadores para Leaflet.
  - `docs/api/acuerdo-api.md` (documentación del endpoint del mapa).
  - Test de integración con datos por encima del límite.

- **Principios relacionados (Related principles):** 
  - **Eficiencia y escalabilidad:** el cliente recibe solo lo que necesita para la vista activa.
  - **Transparencia con el usuario:** el mapa nunca presenta una parte de los datos como si fuera el total.
  - **Evolución incremental:** la agregación por cuadrícula y PostGIS se posponen hasta que las mediciones lo justifiquen.

- **Notas (Notes):** 
  Registrado en la Issue #101. Decisión de origen: [D-F1-03](../design-docs/documento-diseno.md#d-f1-03-carga-de-muchas-incidencias-en-el-mapa), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  D-F1-03 no fija un valor nuevo para el límite del mapa; hoy es de 5000 incidencias.
  Cuestión abierta de la sección 6.2 que afecta a este ADR: si basta con actualizar el mapa al cambiar filtros o moverlo, o se necesita refresco periódico. La decisión no incluye actualizaciones en tiempo real.

- **Nota de implementación (Issue #120):**
  - **Hecho:** `GET /api/incidents/map` con los filtros comunes, `items`, `totalInBounds` y `truncated`, sin `description`. `ExplorePage` pide el área visible, vuelve a pedir al mover el mapa y avisa si hay recorte; la descripción se pide al abrir la ficha.
  - **Solo activas por defecto:** lo aplica el frontend. La API sin `status` devuelve todos los estados menos `MERGED` en la lista y en el mapa, para que con los mismos parámetros seleccionen siempre lo mismo.
  - **Orden del recorte:** por `createdAt` y después por `id`, para que con la misma fecha se recorten siempre las mismas incidencias.
  - **Agrupación de marcadores (Issue #122):** `leaflet.markercluster` 1.5.3, en `IncidentMarkersLayer`, para el panel y Explorar. El histórico municipal mantiene su propia agrupación por cuadrícula.

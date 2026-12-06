# ADR-28: Datasets de Open Data Málaga seleccionados

- **Asunto (Issue):**
  El contexto urbano del monolito utiliza adaptadores simulados y activos de ejemplo. F4 exige seleccionar datos abiertos reales para identificar la zona de una incidencia y los activos próximos, sin ampliar innecesariamente el alcance de la iteración.

- **Decisión (Decision):**
  - **Cartografía municipal:** [barrios](https://datosabiertos.malaga.eu/dataset/sistema-de-informacion-cartografica-barrio) y [distritos municipales](https://datosabiertos.malaga.eu/dataset/sistema-de-informacion-cartografica-distrito-municipal), con GeoJSON EPSG:4326 como formato de partida. Identificar la zona mediante punto en polígono.
  - **Activos urbanos:** [paradas EMT](https://datosabiertos.malaga.eu/es/dataset/lineas-y-horarios-bus-paradas) (CSV) y [semáforos acústicos](https://datosabiertos.malaga.eu/es/dataset/semaforos/resource/d37c6784-ebf3-4728-9694-c1e61ebf4cd5) (GeoJSON EPSG:4326). Conservar identificadores, nombre cuando exista y coordenadas; localizar los activos incluidos en el inventario publicado.
  - **Normalización y procedencia:** coordenadas WGS84 (EPSG:4326; longitud/latitud en GeoJSON), geometrías válidas, fuente, recurso, fecha y licencia.
  - **GECOR:** mantener el histórico separado en el monolito (ADR-32). No utilizarlo como inventario de activos ni como fuente de tráfico en tiempo real.
  - **Límites:** `trafficStatus` y `address` pueden quedar no disponibles hasta integrar una fuente fiable. Un semáforo inventariado no informa de congestión ni de su estado de funcionamiento.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Integración / Datos abiertos.

- **Supuestos (Assumptions):**
  - El catálogo municipal ofrece los recursos seleccionados; los ficheros, campos efectivos, cobertura y frecuencia real se comprobarán antes de implementar.
  - La ubicación de la incidencia permite consultar polígonos y activos próximos sin enviar el reporte al proveedor.

- **Restricciones (Constraints):**
  - Verificar la licencia específica y atribuir los datos al Ayuntamiento conforme a las condiciones de reutilización (sección 7.6).
  - No presuponer cobertura completa del recurso de semáforos acústicos ni inventar direcciones o tráfico.
  - F4 almacena y consulta los datos normalizados en su propia BD (ADR-30).

- **Posiciones (Positions):**
  1. **Cartografía y activos de transporte, con GECOR separado (Seleccionada):** aporta contexto espacial útil con un alcance asumible; requiere adaptar varios formatos y revisar vigencia.
  2. **Solo GECOR:** reutiliza el CSV existente, pero no identifica límites administrativos ni activos actuales. Rechazada.
  3. **Todos los datasets municipales:** mayor cobertura potencial, pero aumenta coste de integración y añade información sin utilidad demostrada. Rechazada.

- **Argumento (Argument):**
  La selección resuelve necesidades concretas del operador (localización administrativa y activos próximos) y evita incorporar datos que no aportan contexto verificable. La normalización permite consultar diferentes fuentes con un modelo común.

- **Implicaciones (Implications):**
  - Crear adaptadores para CSV y GeoJSON, validación de geometrías y conservación de procedencia.
  - Probar puntos dentro, fuera y en límites de barrios/distritos; validar coordenadas y proximidad de activos.
  - La frecuencia de extracción y vigencia se rigen por D-F4-04 y ADR-33: barrios/distritos cada 7 días (vigencia 30 días desde comprobación correcta); paradas/semáforos cada 24 horas (vigencia 7 días), como valores iniciales ajustables.

- **Decisiones relacionadas (Related decisions):**
  - *[ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md):* Modelo normalizado y BD propia.
  - *[ADR-31](ADR-31-api-contexto-externo-monolito.md):* Consulta interna de contexto.
  - *[ADR-32](ADR-32-destino-contexto-mocks-gecor.md):* Separación del histórico GECOR y de los datos canónicos.
  - *[ADR-33](ADR-33-degradacion-controlada-contexto-externo.md):* Vigencia, actualización y degradación.

- **Requisitos relacionados (Related requirements):**
  - **RF21:** Contexto urbano y activos cercanos.
  - **RF23:** Contexto externo.
  - **F4:** Selección, extracción y normalización de Open Data.

- **Artefactos relacionados (Related artifacts):**
  Previstos para la implementación; los cambios descritos aún no están implementados:
  - Adaptadores de Open Data Málaga y entidades `UrbanArea`, `UrbanAsset` y `SourceSyncState`.
  - Fixtures CSV/GeoJSON y pruebas de consultas espaciales.
  - `UrbanContextPanel` y contrato de contexto.

- **Principios relacionados (Related principles):**
  - **Simplicidad operativa:** integrar solo fuentes útiles para el alcance aprobado.
  - **Procedencia y calidad del dato:** distinguir observaciones reales de datos ausentes o simulados.

- **Notas (Notes):**
  Registrado en la Issue #103. Decisión de origen: [D-F4-01](../design-docs/documento-diseno.md#d-f4-01-datasets-de-open-data-málaga-seleccionados), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  Queda pendiente comprobar los recursos reales, sus licencias, formatos, cobertura y necesidad de callejero/tráfico adicional. No se afirma que la descarga o los parsers hayan sido probados.

# ADR-32: Destino de UrbanContext, ExternalObservation, los adaptadores mock y GECOR

- **Asunto (Issue):**
  El monolito mezcla adquisición de datos externos, captura de contexto y consulta histórica. Extraer F4 no debe eliminar información existente ni hacer depender las fichas antiguas de un servicio remoto.

- **Decisión (Decision):**
  - **F4:** adquiere y normaliza los datos externos canónicos, incluidos `UrbanAsset` y sus consultas espaciales, con entidades y BD propias (ADR-30).
  - **Monolito:** conserva `UrbanContext` y sus `ExternalObservation` como instantánea local por UUID; añade procedencia, disponibilidad y activos seleccionados en el momento de captura. Sustituye `ExternalContextService` y las consultas locales de `UrbanAssetRepository` por un cliente REST y mapeo de DTO.
  - **Mocks y legado:** conservar adaptadores simulados únicamente en tests/desarrollo explícito; etiquetar capturas antiguas como legado/simulado o procedencia desconocida según lo verificable. No borrar históricos ni presentarlos como reales. Retirar activos de ejemplo de producción después de verificar cliente y datos reales.
  - **GECOR:** `OpenDataIncidentService`, CSV `data/gecor/gecor-2026.csv` y `GET /api/opendata/incidents` permanecen en el monolito durante esta iteración para el mapa histórico, sin convertir expedientes en reportes operativos. Coordinar traslado/paginación con RA1 si aumenta el volumen.
  - No recalcular una instantánea histórica con datos actuales. Si falló la captura original, una consulta posterior debe quedar etiquetada como actual y separada de la original, o no realizarse en el MVP. F3 conserva la relación de contexto en fusiones/separaciones sin modificar automáticamente contextos históricos.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Datos / Evolución del dominio.

- **Supuestos (Assumptions):**
  - La ficha de incidencia utiliza el contexto capturado y debe poder consultarse aunque F4 no responda.
  - El histórico GECOR cumple una finalidad distinta de los activos y observaciones actuales.

- **Restricciones (Constraints):**
  - Migración aditiva; no destruir capturas previas.
  - No compartir entidades JPA ni repositorios entre servicios.
  - El cálculo de duplicados del monolito (ADR-11) es independiente de la consulta de activos en F4; la extensión espacial de ADR-30 se aplica solo al servicio de contexto si se valida.

- **Posiciones (Positions):**
  1. **Trasladar adquisición y datos canónicos a F4, conservar instantáneas y GECOR en el monolito (Seleccionada):** mantiene evidencia histórica y API existente; requiere una copia acotada y distinguirla del dato actual.
  2. **Trasladar todos los modelos y datos, incluido el contexto por incidencia y GECOR, a F4:** centraliza información externa, pero obliga a migrar el histórico y acopla la consulta de incidencias antiguas a F4. Rechazada.

- **Argumento (Argument):**
  Los datos externos evolucionan, mientras que el contexto de una incidencia representa una captura en un momento determinado. Separar dato canónico de snapshot protege el histórico y permite mantener la API pública y las operaciones principales sin depender de F4 para cada consulta.

- **Implicaciones (Implications):**
  - Migrar de forma aditiva `UrbanContext` y observaciones asociadas; conservar activos capturados y procedencia.
  - Adaptar `IncidentService`, el cliente REST y `UrbanContextPanel`; no usar mocks como fallback silencioso.
  - Revisar ADR-11: se mantiene para duplicados; la búsqueda de activos pasa a F4. No imponer PostGIS al monolito ni cambiar decisiones de F3.
  - Probar fichas históricas, etiquetas de legado y ausencia de cambios automáticos del contexto tras actualizaciones externas.

- **Decisiones relacionadas (Related decisions):**
  - *[ADR-11](ADR-11-deteccion-preventiva-incidencias-duplicadas.md):* Detección preventiva de duplicados; el uso del cálculo de proximidad para activos se traslada a F4.
  - *[ADR-28](ADR-28-datasets-open-data-malaga.md):* GECOR separado de las fuentes de contexto.
  - *[ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md):* Propiedad de datos externos canónicos.
  - *[ADR-31](ADR-31-api-contexto-externo-monolito.md):* API interna y DTO.
  - *[ADR-33](ADR-33-degradacion-controlada-contexto-externo.md):* Captura posterior al commit e independencia de fallos.

- **Requisitos relacionados (Related requirements):**
  - **RF06:** Consulta y seguimiento.
  - **RF21:** Contexto urbano.
  - **RF23:** Contexto externo.
  - **F4:** Extracción y gestión del contexto.
  - **RA2:** UUID de incidencia.

- **Artefactos relacionados (Related artifacts):**
  Previstos para la implementación; los cambios descritos aún no están implementados:
  - `UrbanContext`, `ExternalObservation`, `UrbanAssetRepository`, `ExternalContextService`, `IncidentService` y `DatabaseDataLoader`.
  - Adaptadores `MockGeoLocationAdapter`, `MockWeatherAdapter` y `MockTrafficAdapter`.
  - `OpenDataIncidentService`, CSV GECOR, `GET /api/opendata/incidents` y `UrbanContextPanel`.

- **Principios relacionados (Related principles):**
  - **Evolución incremental:** migración aditiva sin pérdida de históricos.
  - **Separación de responsabilidades:** contexto canónico frente a instantánea operativa.
  - **Independencia de fallos:** la ficha histórica no depende de la disponibilidad de F4.

- **Notas (Notes):**
  Registrado en la Issue #103. Decisión de origen: [D-F4-06](../design-docs/documento-diseno.md#d-f4-06-destino-de-urbancontext-externalobservation-los-adaptadores-mock-y-gecor), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  El tratamiento concreto de capturas antiguas y de fusiones/separaciones se coordinará con F3. No se ha ejecutado ninguna migración ni se ha retirado código en esta PR documental.

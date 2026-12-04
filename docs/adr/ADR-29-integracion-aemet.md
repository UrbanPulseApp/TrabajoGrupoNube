# ADR-29: Integración con AEMET

- **Asunto (Issue):**
  El adaptador meteorológico actual simula observaciones. Se requieren mediciones reales para enriquecer incidencias sin depender de una consulta externa por cada alta.

- **Decisión (Decision):**
  - Usar [AEMET OpenData](https://opendata.aemet.es/) y su [API REST](https://opendata.aemet.es/dist/), con inventario de estaciones y `GET /api/observacion/convencional/datos/estacion/{idema}`. Obtener metadatos y descargar el recurso indicado en `datos`, validando origen HTTPS y formato.
  - Extraer periódicamente y persistir observaciones por estación, métrica e instante. Elegir la estación válida más cercana de las configuradas para Málaga y conservar código, distancia y fecha de observación.
  - Normalizar temperatura (°C), precipitación (mm, con intervalo de medida), humedad (%) y viento (m/s) si están disponibles y son válidos. Guardar `observedAt` e `ingestedAt` en UTC.
  - Los valores ausentes permanecen nulos, no cero; `weatherSummary` se deriva de datos disponibles, sin inventar fenómenos. La medición de estación no equivale a una medida exacta en la calle.
  - La clave `AEMET_API_KEY` es un secreto del backend F4; no se incluye en el repositorio, frontend, logs ni errores.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Integración / Meteorología.

- **Supuestos (Assumptions):**
  - Se dispondrá de una clave de AEMET y de estaciones configuradas para Málaga.
  - Las observaciones de estación son suficientes como contexto orientativo; no sustituyen mediciones locales.

- **Restricciones (Constraints):**
  - Comprobar estaciones, unidades, frecuencia real, cuotas y respuestas de prueba antes de implementar.
  - Atribuir los datos a AEMET y respetar sus condiciones de uso.
  - No enviar UUID ni coordenadas de incidencias a AEMET: la extracción se realiza independientemente de las altas.

- **Posiciones (Positions):**
  1. **Extracción periódica y persistencia por estación y fecha (Seleccionada):** permite reutilizar datos y controlar antigüedad y fallos; requiere planificador y normalización.
  2. **Consultar AEMET por incidencia:** sencillo inicialmente, pero añade latencia y consumo de cuota al flujo principal. Rechazada.
  3. **Solo predicciones municipales:** útiles para previsiones, pero no acreditan las condiciones observadas. Rechazada.

- **Argumento (Argument):**
  Separar la ingesta de la consulta de contexto reduce dependencia temporal y llamadas repetidas al proveedor. Las observaciones con fecha, unidad y procedencia permiten conservar un contexto histórico interpretable.

- **Implicaciones (Implications):**
  - D-F4-04 fija como valores iniciales una consulta de observaciones cada hora y vigencia de 3 horas desde la observación; inventario cada 7 días y vigencia de 30 días desde comprobación correcta. Ajustar según cuotas y pruebas reales.
  - La retención meteorológica propuesta para el MVP es de 30 días en F4, pendiente de acuerdo; no elimina snapshots del monolito.
  - Implementar parsers JSON, selección de estación, validación de unidades y pruebas de respuesta inválida, cuota agotada y recuperación.

- **Decisiones relacionadas (Related decisions):**
  - *[ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md):* Persistencia de `WeatherStation` y `ExternalObservation`.
  - *[ADR-31](ADR-31-api-contexto-externo-monolito.md):* Consulta de observaciones por ubicación.
  - *[ADR-32](ADR-32-destino-contexto-mocks-gecor.md):* Instantánea meteorológica de cada incidencia.
  - *[ADR-33](ADR-33-degradacion-controlada-contexto-externo.md):* Política de actualización, vigencia y fallos.

- **Requisitos relacionados (Related requirements):**
  - **RF23:** Contexto externo.
  - **RF26:** Degradación controlada.
  - **F4:** Integración meteorológica de AEMET y actualización periódica.

- **Artefactos relacionados (Related artifacts):**
  Previstos para la implementación; los cambios descritos aún no están implementados:
  - Adaptador AEMET, planificador Spring `@Scheduled`, configuración `AEMET_API_KEY`.
  - Entidades `WeatherStation`, `ExternalObservation` y `SourceSyncState`.
  - Fixtures de respuesta AEMET y pruebas de normalización.

- **Principios relacionados (Related principles):**
  - **Configuración externa:** separar secretos de código y frontend.
  - **Independencia de fallos:** no consultar AEMET en cada alta.

- **Notas (Notes):**
  Registrado en la Issue #103. Decisión de origen: [D-F4-02](../design-docs/documento-diseno.md#d-f4-02-integración-con-aemet), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  La política de planificación procede de [D-F4-04](../design-docs/documento-diseno.md#d-f4-04-planificación-de-la-extracción-y-frecuencia-por-fuente), aceptada sin ADR independiente. La clave, las estaciones concretas, las cuotas, unidades y respuestas reales están pendientes de verificación.

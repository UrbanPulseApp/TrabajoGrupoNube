# ADR-33: Comportamiento ante fallos de las fuentes externas

- **Asunto (Issue):**
  AEMET, Open Data y F4 pueden fallar, responder lentamente o devolver datos inválidos. ADR-04 establece que el enriquecimiento nunca debe impedir el registro de incidencias.

- **Decisión (Decision):**
  - **Disponibilidad por fuente:** `AVAILABLE` para dato válido disponible; `STALE` si falla la actualización y se conserva el último válido dentro de su vigencia; `UNAVAILABLE` si no hay dato válido o se supera la vigencia. El estado agregado distingue contexto completo, parcial y no disponible. No presentar valores vencidos como actuales ni devolver datos ficticios.
  - **Planificación (D-F4-04):** carga inicial en segundo plano si no hay datos y Spring `@Scheduled` con `fixedDelay` configurable desde el final de la ejecución anterior. Barrios/distritos e inventario de estaciones: cada 7 días, vigencia 30 días desde comprobación correcta; paradas/semáforos: cada 24 horas, vigencia 7 días; observaciones AEMET: cada hora, vigencia 3 horas desde observación. Valores iniciales ajustables a cuotas y pruebas.
  - **Ingesta segura:** usar `ETag`/`Last-Modified` cuando existan o huella; validar antes de publicar, reemplazar inventarios en una transacción y conservar el último válido si falla. Una comprobación correcta sin cambios actualiza la fecha de comprobación, no la fecha de publicación de origen. Actualizar observaciones por clave natural; impedir solapamientos por fuente y usar exclusión compartida si hay réplicas.
  - **Resiliencia:** timeout acotado, circuit breaker y aislamiento en cliente REST según D-RA3-01 (ADR-22). Reintentos de ingesta limitados con backoff para fallos transitorios; respetar `Retry-After` si se facilita.
  - **Transacciones:** confirmar primero la incidencia en el monolito; intentar enriquecimiento después y guardar el snapshot en otra transacción. No realizar llamadas remotas dentro de una transacción de alta abierta. Un fallo de F4 o de la escritura del contexto no revierte la incidencia.
  - **Salud y observabilidad:** liveness del proceso, readiness de la BD y métricas de éxito/error de ingesta, antigüedad por fuente, latencia y respuestas degradadas. Un fallo de proveedor no retira F4 si puede servir datos persistidos, ni retira el monolito.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Integración / Resiliencia.

- **Supuestos (Assumptions):**
  - El contexto es enriquecimiento opcional (ADR-04).
  - Los proveedores pueden fallar independientemente; las demás fuentes válidas siguen disponibles.

- **Restricciones (Constraints):**
  - No bloquear el alta por fallos del contexto ni confirmar escrituras de incidencia si falla la BD principal.
  - No registrar secretos o información personal innecesaria; indicar procedencia, antigüedad y disponibilidad en la interfaz.
  - Acordar tiempos de espera y umbrales con RA3/RA4 antes de implementar; no fijar cifras de rendimiento no medidas.

- **Posiciones (Positions):**
  1. **Último dato válido con vigencia, respuesta parcial y alta aislada (Seleccionada):** conserva el flujo operativo y hace visible la calidad; exige estados y pruebas de recuperación.
  2. **Fallar el alta o utilizar mocks sin indicar su procedencia:** menos estados, pero incumple degradación o proporciona información engañosa. Rechazada.

- **Argumento (Argument):**
  La disponibilidad del registro de incidencias no debe depender de AEMET, Open Data o F4. La persistencia del último dato válido y el aislamiento de la transacción permiten mantener el servicio sin ocultar fallos ni ofrecer información falsa.

- **Implicaciones (Implications):**
  - Adaptar el cliente REST y la captura de contexto, con transacción independiente del alta; indicar contexto no disponible cuando F4 no responda.
  - Implementar planificación y estado por fuente, métricas y health/readiness según RA3/RA4. Registrar intentos y resultados sin secretos.
  - Probar timeout, cuota agotada, JSON/CSV/GeoJSON inválidos, ingesta parcial fallida, vencimiento de datos, caída de F4 y de su BD y recuperación. Comprobar que la incidencia queda guardada y que no se muestra contexto ficticio.
  - La retención meteorológica inicial propuesta es 30 días en F4, pendiente de acuerdo, sin borrar instantáneas del monolito.

- **Decisiones relacionadas (Related decisions):**
  - *[ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md):* Degradación controlada; se complementa para F4 sin perder el principio de continuidad del alta.
  - *[ADR-22](ADR-22-patrones-resiliencia-componentes.md):* Patrones de resiliencia por componente; coordina timeout, circuit breaker y aislamiento.
  - *[ADR-13](ADR-13-observabilidad-local-actuator-prometheus.md):* Observabilidad y salud; coordinar métricas con RA4.
  - *[ADR-29](ADR-29-integracion-aemet.md):* Ingesta de observaciones AEMET.
  - *[ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md):* Persistencia propia y estado de sincronización.
  - *[ADR-31](ADR-31-api-contexto-externo-monolito.md):* Contrato de disponibilidad y errores.
  - *[ADR-32](ADR-32-destino-contexto-mocks-gecor.md):* Instantáneas y retirada de mocks como fallback de producción.

- **Requisitos relacionados (Related requirements):**
  - **RF03:** Registrar incidencia.
  - **RF23:** Contexto externo.
  - **RF26:** Degradación controlada.
  - **F4:** Actualización periódica y gestión de fuentes externas.
  - **RA3:** Fiabilidad y resiliencia.
  - **RA4:** Observabilidad.

- **Artefactos relacionados (Related artifacts):**
  Previstos para la implementación; los cambios descritos aún no están implementados:
  - Planificador F4, adaptadores, `SourceSyncState` y configuración por fuente.
  - Cliente REST del monolito, captura `UrbanContext` y `UrbanContextPanel`.
  - Health/readiness, Micrometer, Prometheus y pruebas de fallo en Compose.

- **Principios relacionados (Related principles):**
  - **Alta disponibilidad e independencia de fallos:** el enriquecimiento no bloquea la incidencia.
  - **Degradación transparente:** distinguir dato válido, antiguo y no disponible.
  - **Idempotencia:** repetir ingestas sin duplicar registros ni perder datos válidos.

- **Notas (Notes):**
  Registrado en la Issue #103. Decisión de origen: [D-F4-07](../design-docs/documento-diseno.md#d-f4-07-comportamiento-ante-fallos-de-las-fuentes-externas), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  Incluye la política de [D-F4-04](../design-docs/documento-diseno.md#d-f4-04-planificación-de-la-extracción-y-frecuencia-por-fuente), que no requiere ADR independiente. Los intervalos, retención y umbrales siguen sujetos a las comprobaciones y acuerdos indicados en el diseño. No se han ejecutado pruebas de implementación.

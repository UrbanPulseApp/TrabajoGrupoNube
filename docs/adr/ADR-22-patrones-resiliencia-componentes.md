# ADR-22: Patrones de resiliencia por componente

- **Asunto (Issue):**
  Una llamada remota lenta o fallida puede bloquear hilos, duplicar operaciones o impedir una escritura central. Las políticas deben adecuarse a la idempotencia y criticidad de cada flujo, preservando la creación de incidencias y la entrega eventual de auditoría.

- **Decisión (Decision):**
  Aplicar resiliencia específica por flujo, con límites explícitos y recuperación observable:
  - **Cloudinary/F2:** un fallo no confirma una imagen inexistente; la carga se informa como recuperable y el usuario puede guardar el reporte sin adjunto.
  - **Fuentes externas y F4:** usar límites de espera, reintentos acotados con *backoff* solo ante errores transitorios e idempotentes, y circuit breaker/bulkhead para aislar dependencias remotas. Contexto ausente o datos anteriores solo se ofrecen con disponibilidad y vigencia explícitas; no se presentan datos ficticios como reales.
  - **Auditoría/F5 y broker:** la caída no revierte el cambio del monolito; los eventos permanecen en el *outbox* y se reintentan según ADR-35.
  - **Base de datos principal:** si la escritura no se confirma, la API no debe simular un éxito.
  Evaluar Resilience4j como candidata, sin seleccionar una biblioteca ni fijar valores de timeout, reintentos, umbrales o SLO hasta medir y acordar con RA4.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Fiabilidad / Resiliencia.

- **Supuestos (Assumptions):**
  - La información de contexto y auditoría es complementaria al cambio operativo y puede estar temporalmente degradada.
  - Cloudinary y fuentes externas fallan de forma independiente y sus errores deben poder distinguirse.
  - Los reintentos seguros dependen de operaciones idempotentes o de una protección contra duplicados.

- **Restricciones (Constraints):**
  - No bloquear la creación de incidencias por caída de proveedores de contexto, F4, F5 o broker.
  - No devolver éxito si la imagen no se guardó ni si falló la escritura de la base principal.
  - Reintentar de forma acotada y solo fallos transitorios; no repetir escrituras no idempotentes sin deduplicación.
  - Usar circuit breaker/bulkhead para dependencias remotas cuando proceda y dejar visible el estado degradado.
  - No fijar umbrales ni tiempos sin mediciones; coordinar métricas/alertas con RA4.
  - No usar mocks como fallback silencioso de producción para sustituir datos externos no disponibles.

- **Posiciones (Positions):**
  1. **Timeouts, reintentos acotados, circuit breaker/bulkhead, fallback específico y outbox (Seleccionada):** limita la propagación de fallos y conserva operaciones centrales; requiere clasificar fallos, medir y observar la recuperación.
  2. **Capturar errores con un fallback genérico sin límites ni clasificación:** es rápida de añadir, pero puede ocultar fallos, duplicar escrituras o dejar recursos bloqueados indefinidamente.

- **Argumento (Argument):**
  Un patrón único no es adecuado para todos los fallos. Las imágenes no deben aparentar éxito si no se almacenaron; el contexto puede quedar explícitamente no disponible; la auditoría debe recuperar eventos persistidos; una escritura de negocio central solo puede confirmarse si su base de datos confirmó la transacción. Aplicar políticas por componente mantiene el servicio operativo sin falsear resultados.

- **Implicaciones (Implications):**
  - Definir timeouts, políticas de reintento, umbrales de circuit breaker y límites de aislamiento mediante pruebas y mediciones de RA4.
  - Instrumentar latencia, tasa de errores, estado de circuit breakers, retraso/outbox y respuestas degradadas.
  - Mostrar en la interfaz la indisponibilidad de la función afectada sin retirar el resto del sistema.
  - Probar fallos transitorios y persistentes, recuperación, duplicados y datos vencidos; comprobar que no se confirma una escritura fallida.
  - Coordinar la indisponibilidad de F4 con ADR-33 y la entrega durable de F5 con ADR-35.

- **Decisiones relacionadas (Related decisions):**
  - [D-RA3-01](../design-docs/documento-diseno.md#d-ra3-01-patrones-de-resiliencia-por-componente): patrones específicos por flujo.
  - [ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md): degradación controlada del contexto; complementada para F4 por ADR-33.
  - [ADR-15](ADR-15-imagenes-incidencias-cloudinary.md): comportamiento ante fallos de almacenamiento de imágenes.
  - [ADR-33](ADR-33-degradacion-controlada-contexto-externo.md): vigencia del contexto externo y degradación de F4.
  - [ADR-35](ADR-35-envio-eventos-sin-perdidas-outbox-broker.md): reintento durable de eventos de auditoría.
  - [ADR-13](ADR-13-observabilidad-local-actuator-prometheus.md): observabilidad y métricas, coordinadas con RA4.

- **Requisitos relacionados (Related requirements):**
  - **RF26:** degradación controlada.
  - **RA3:** fiabilidad y resiliencia.
  - **F2/F4/F5:** aislamiento de fallos de proveedor, contexto y auditoría.
  - **RA4:** medición, alertas y verificación de recuperación.

- **Artefactos relacionados (Related artifacts):**
  - Clientes remotos de Cloudinary y F4; adaptadores y planificador de fuentes.
  - *Outbox*, publicador, broker y consumidor de auditoría.
  - Configuración de límites de espera/reintentos/circuit breaker y estado de degradación de la interfaz.
  - Pruebas de fallos y paneles/alertas de RA4.

- **Principios relacionados (Related principles):**
  - **Degradación controlada:** un componente opcional no bloquea el núcleo.
  - **Veracidad:** no presentar fallback ficticio ni éxito de una escritura fallida.
  - **Idempotencia:** reintentar solo cuando se evita duplicar efectos.
  - **Evolución basada en evidencia:** establecer umbrales tras pruebas, no por conjetura.

- **Notas (Notes):**
  Registrado en la Issue #100. Decisión de origen: [D-RA3-01](../design-docs/documento-diseno.md#d-ra3-01-patrones-de-resiliencia-por-componente), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  Resilience4j es una opción a evaluar; no se seleccionan biblioteca ni valores concretos en esta decisión.

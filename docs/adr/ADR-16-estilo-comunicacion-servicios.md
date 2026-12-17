# ADR-16: Estilo de comunicación entre servicios

- **Asunto (Issue):**
  La iteración 2 mantiene el monolito como núcleo y añade F4 (contexto) y F5 (auditoría). F4 debe responder a una consulta necesaria para enriquecer una incidencia; F5 debe recibir cambios sin que una caída del auditor impida guardar la operación principal.

- **Decisión (Decision):**
  Usar un estilo mixto según el propósito de cada interacción:
  - **Monolito → F4:** REST síncrono para consultar el contexto urbano que se necesita como respuesta de una operación.
  - **Monolito → F5:** publicación asíncrona de eventos de dominio mediante una tabla de salida transaccional (*outbox*), de modo que el cambio de negocio y el evento se confirmen juntos; F5 los consume mediante una suscripción durable. La entrega es al menos una vez; F5 deduplica por `eventId`.
  - **Broker:** RabbitMQ es una candidata coherente con la propuesta de F5, pero esta decisión no selecciona definitivamente la tecnología, la topología ni la configuración del broker. Se acuerdan con los responsables antes de implementar.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Arquitectura / Comunicación entre servicios.

- **Supuestos (Assumptions):**
  - La consulta de contexto F4 necesita respuesta inmediata para el flujo que la solicita.
  - La vista de auditoría F5 puede tener consistencia eventual; no necesita actualizarse en la misma respuesta que cambia una incidencia.
  - Las operaciones de negocio del monolito deben continuar aunque F5 o el broker no estén disponibles.

- **Restricciones (Constraints):**
  - No hacer depender la persistencia de una incidencia de una llamada REST síncrona a F5.
  - Conservar eventos pendientes en el *outbox* mientras el broker no esté disponible; no usar una cola solo en memoria como garantía de entrega.
  - Diseñar consumidores idempotentes porque la entrega al menos una vez puede producir duplicados.
  - No fijar broker, rutas REST internas ni detalles de despliegue que D-ARQ-01 deja pendientes.

- **Posiciones (Positions):**
  1. **Estilo mixto: REST síncrono para F4 y eventos durables para F5 (Seleccionada):** responde a la consulta de contexto y desacopla la auditoría; exige mantener dos contratos de integración.
  2. **REST síncrono para todas las interacciones:** es directo de observar, pero hace depender la disponibilidad y latencia del monolito de F5 y puede perder eventos ante fallos.
  3. **Eventos asíncronos para todas las interacciones:** desacopla a los servicios, pero no resuelve por sí solo las consultas de contexto que requieren respuesta inmediata.

- **Argumento (Argument):**
  Los dos flujos tienen necesidades distintas. REST es adecuado para consultar F4, mientras que el *outbox* y la suscripción durable permiten que el monolito confirme cambios aunque F5 o el broker estén caídos, sin perder el evento. La entrega al menos una vez con deduplicación es más simple de operar que intentar una garantía de exactamente una vez.

- **Implicaciones (Implications):**
  - Definir y versionar los contratos REST de F4 y de eventos F5 antes de implementarlos.
  - El consumidor de eventos debe tolerar duplicados y el retraso eventual respecto al monolito.
  - Coordinar la tecnología/topología del broker con F5 y el despliegue de servicios con D-ARQ-05, que no requiere ADR propio.
  - Aplicar límites de espera y degradación a las llamadas REST según ADR-22.

- **Decisiones relacionadas (Related decisions):**
  - [D-ARQ-01](../design-docs/documento-diseno.md#d-arq-01-estilo-de-comunicación-entre-servicios): REST síncrono para F4 y eventos durables para F5.
  - [ADR-31](ADR-31-api-contexto-externo-monolito.md): contrato REST interno para consultar F4.
  - [ADR-35](ADR-35-envio-eventos-sin-perdidas-outbox-broker.md): *outbox*, suscripciones durables, entrega y deduplicación para F5.
  - [ADR-22](ADR-22-patrones-resiliencia-componentes.md): límites de espera y resiliencia por componente.

- **Requisitos relacionados (Related requirements):**
  - **F4:** consulta de contexto externo por el monolito.
  - **F5:** recepción durable de eventos de auditoría.
  - **RA3:** independencia ante fallos de componentes.

- **Artefactos relacionados (Related artifacts):**
  - Cliente REST del monolito hacia F4 y API interna de F4.
  - Tabla `outbox_events`, publicador y contratos de eventos de F5.
  - Temas y suscripciones durables definidos por F5 tras acordar el broker.

- **Principios relacionados (Related principles):**
  - **Bajo acoplamiento:** la caída de auditoría no debe bloquear el dominio operativo.
  - **Entrega confiable:** persistir el evento junto al cambio que lo origina.
  - **Evolución incremental:** elegir tecnologías de infraestructura solo cuando el contrato y la operación estén acordados.

- **Notas (Notes):**
  Registrado en la Issue #100. Decisión de origen: [D-ARQ-01](../design-docs/documento-diseno.md#d-arq-01-estilo-de-comunicación-entre-servicios), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  RabbitMQ se mantiene como candidata en la propuesta de F5; su selección final queda pendiente de coordinación.

  **Nota de implementación (Issue #109): broker seleccionado.**
  - **RabbitMQ 4** (`rabbitmq:4-management`), propuesto por el responsable de F5 en #109; la PR de #109 lo somete a revisión del equipo. Cubre lo que pide ADR-35: colas duraderas, mensajes persistentes, confirmación manual y cola de cartas muertas (DLX) nativa. Se descarta Kafka: añade más infraestructura y está pensado para volúmenes y retención de eventos que el proyecto no necesita.
  - **Topología:** los *exchanges* de tipo *topic* `urbanpulse.incident-events` y `urbanpulse.user-events`, sus colas y la DLX los declaran el monolito y audit-service al arrancar; Compose solo levanta el broker.
  - **Compose:** servicio `rabbitmq` en los perfiles `audit` y `full`, con volumen propio (los mensajes persistentes sobreviven a un reinicio), puertos solo en `127.0.0.1` (5672 AMQP y 15672 consola) y usuario `RABBIT_USER`. El usuario `guest` de RabbitMQ solo admite conexiones locales al contenedor, así que no sirve para los servicios.
  - El monolito no depende del broker para arrancar: el *outbox* guarda los eventos mientras no esté disponible (ADR-35, RA3).

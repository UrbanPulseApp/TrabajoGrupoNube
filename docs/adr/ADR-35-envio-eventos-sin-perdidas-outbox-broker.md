# ADR-35: Envío de eventos sin pérdidas con tabla de salida y broker

- **Asunto (Issue):** 
  El enunciado pide que la auditoría recoja *todos* los estados de una incidencia, y RA3, que la caída de un componente no bloquee el resto. Con llamadas REST síncronas, la disponibilidad de "cambiar el estado" sería el producto de la del monolito y la de la auditoría, y cada servicio tendría que esperar al otro (acoplamiento temporal).
  Hay que cubrir dos fallos: que caiga la auditoría y que caiga el broker justo después de guardar el cambio y antes de publicar el evento.

- **Decisión (Decision):** 
  - **Publicación/suscripción con suscripción duradera, publicando desde una tabla de salida** (*transactional outbox*) en la BD del monolito.
  - **Tabla `outbox_events`:** el evento (sobre de ADR-34) se guarda en la misma transacción local que el cambio de la incidencia: se guardan los dos o ninguno.
  - **Publicador:** lee los eventos pendientes en orden de inserción, los publica y los marca como enviados; si el broker no responde, reintenta con espera creciente. Los eventos ya publicados se purgan periódicamente.
  - **Broker:** temas `urbanpulse.incident-events` y `urbanpulse.user-events`. La auditoría tiene una suscripción duradera a cada uno, con mensajes persistentes y confirmación manual después de guardar el evento en su BD.
  - **Entrega al menos una vez e idempotencia:** un mensaje puede llegar dos veces; la auditoría lo detecta por `eventId` (clave única) y lo descarta.
  - **Orden:** el publicador envía en orden de inserción y las consultas ordenan por `occurredAt`, así que un mensaje reentregado no desordena el historial.
  - **Cola de cartas muertas:** los mensajes que fallan siempre (por ejemplo, con una `schemaVersion` desconocida) pasan a ella tras varios reintentos, con métrica y alerta, para no bloquear la cola principal.
  - **Relación con `StatusChange` (D-F5-04):** `StatusChange` se mantiene en el monolito; `actorId` se rellena con el usuario autenticado en `IncidentService.create`, `IncidentService.transition` y `AssignmentService.registerStatusChange`, y el evento `IncidentStatusChanged` se guarda en `outbox_events` en la misma transacción que el `StatusChange`. `GET /api/incidents/{id}/status-changes` sigue siendo público y sin actor.
  - **Dependencia:** la tecnología del broker la fija D-ARQ-01 (ADR-16). Se propone RabbitMQ, donde la suscripción duradera es una cola durable enlazada al tema.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Integración / Resiliencia.

- **Supuestos (Assumptions):** 
  - `outbox_events` está en la misma base de datos PostgreSQL que las tablas de incidencias, de modo que basta una transacción local para guardar el cambio y el evento.
  - Un registro histórico puede ir unos segundos por detrás del estado real de la incidencia.
  - El consumidor de la auditoría es idempotente por `eventId` (ADR-36).

- **Restricciones (Constraints):** 
  - La caída de la auditoría o del broker no puede bloquear el flujo de incidencias ni hacer perder eventos (F5 y RA3).
  - El monolito no debe conocer a sus suscriptores: añadir un consumidor nuevo no puede exigir cambios en el monolito.
  - El despliegue local incorpora un broker y el publicador (D-ARQ-05, sin ADR).
  - La tecnología del broker y su topología dependen de D-ARQ-01 (ADR-16), y los patrones de resiliencia por componente, de D-RA3-01 (ADR-22).

- **Posiciones (Positions):** 
  1. **Pub/sub con suscripción duradera, publicando desde una tabla de salida (Seleccionada):** el monolito no conoce a sus suscriptores, el broker guarda los mensajes mientras la auditoría no está y la tabla de salida cubre la caída del broker justo después del commit.
  2. **REST síncrono del monolito a la auditoría en cada cambio:** si la auditoría cae, o se bloquea el cambio de estado o se pierde el evento; obliga a añadir apertura de circuitos y reintentos, y el monolito sigue conociendo a la auditoría. Rechazada.
  3. **REST asíncrono con reintentos desde una cola en memoria del monolito:** los eventos en memoria se pierden si el monolito se reinicia, y el monolito sigue acoplado a la auditoría. Rechazada.
  4. **Pub/sub con suscripción duradera, publicando directamente después del commit:** si el broker no responde después del commit, el evento se pierde, porque son dos escrituras sin atomicidad. Rechazada.

- **Argumento (Argument):** 
  La suscripción duradera cubre la caída de la auditoría y la tabla de salida cubre la caída del broker justo después del commit: juntas garantizan que ningún cambio de una incidencia se quede sin su evento y que ningún fallo de la auditoría o del broker bloquee al monolito. La entrega al menos una vez con idempotencia por `eventId` es más sencilla y robusta que intentar una entrega exactamente una vez, y la publicación por temas deja el monolito sin conocer a quién escucha.

- **Implicaciones (Implications):** 
  - *Si cae temporalmente la auditoría:* el monolito sigue cambiando incidencias sin enterarse. Los eventos se acumulan en la cola durable (o en `outbox_events`, si el que cae es el broker) y se entregan cuando la auditoría vuelve, sin perder ninguno. Mientras tanto, el dashboard de auditoría avisa de que no está disponible y el resto de la aplicación funciona con normalidad.
  - *Si se añade un servicio de estadísticas:* no hay que cambiar nada en el monolito ni en la auditoría; el nuevo servicio crea su propia suscripción duradera a los mismos temas y construye su propia vista.
  - Concesión: consistencia eventual; la auditoría va unos segundos por detrás del monolito.
  - Concesión: un broker y un publicador más que operar, y la purga periódica de `outbox_events`.
  - El estado de la incidencia queda en dos almacenes con propósitos distintos (`StatusChange` y la auditoría); la fuente de verdad del estado actual es el monolito.
  - Si hace falta más capacidad, varias instancias de la auditoría consumen de la misma cola, que reparte los mensajes entre ellas.
  - Se vigilan con métricas los mensajes pendientes, los de la cola de cartas muertas, los duplicados descartados y el retardo entre `occurredAt` y el momento en que se guarda el evento.

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md):* Degradación controlada. Se aplica el mismo principio a la auditoría: su caída no bloquea el flujo de incidencias.
  - *[ADR-05](ADR-05-maquina-estados-ciclo-vida-incidencias.md):* Máquina de estados. `StatusChange` se mantiene, rellena `actorId` y cada transición guarda su evento en `outbox_events` en la misma transacción (D-F5-04).
  - *[ADR-16](ADR-16-estilo-comunicacion-servicios.md):* Estilo de comunicación entre servicios. El broker y su topología siguen pendientes de selección.
  - *[ADR-22](ADR-22-patrones-resiliencia-componentes.md):* Patrones de resiliencia por componente.
  - *[ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md):* Catálogo y esquema de los eventos de auditoría. Define el sobre que se guarda y se publica.
  - *[ADR-36](ADR-36-base-datos-auditoria-solo-insercion.md):* Base de datos de auditoría de solo inserción. Descarta duplicados por `eventId` y confirma el mensaje después de guardarlo.

- **Requisitos relacionados (Related requirements):** 
  - **RF18:** Auditoría (ningún cambio se queda sin registrar).
  - **RF12:** Ciclo de vida (cada transición genera su `StatusChange` y su evento).
  - **F5:** La auditoría recoge todos los estados por los que pasa una incidencia.
  - **RA3:** La caída de la auditoría o del broker no bloquea el resto del sistema.

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación; ninguno está implementado todavía:
  - Tabla `outbox_events` y publicador de eventos en el monolito.
  - Temas `urbanpulse.incident-events` y `urbanpulse.user-events`, colas durables de la auditoría y sus colas de cartas muertas.
  - Broker en `docker-compose.yml`.
  - Cambios en `StatusChange` (`actorId`), `IncidentService.create`, `IncidentService.transition` y `AssignmentService.registerStatusChange`.

- **Principios relacionados (Related principles):** 
  - **Degradación controlada:** un componente caído no bloquea el flujo principal de incidencias.
  - **Atomicidad local:** el cambio y su evento se guardan en la misma transacción.
  - **Idempotencia:** el consumidor tolera mensajes repetidos.
  - **Bajo acoplamiento temporal:** el monolito no espera a la auditoría para responder.

- **Notas (Notes):** 
  Registrado en la Issue #104. Decisión de origen: [D-F5-02](../design-docs/documento-diseno.md#d-f5-02-envío-de-eventos-sin-pérdidas), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)). Incluye la relación con `StatusChange` de [D-F5-04](../design-docs/documento-diseno.md#d-f5-04-relación-con-statuschange), que no requiere ADR propio.
  Cuestiones abiertas de la sección 6.6 que afectan a este ADR:
  - Importación del historial de `StatusChange` existente: la propuesta es una tarea única del monolito que lo vuelque en `outbox_events` como eventos `IncidentStatusChanged` sin actor, porque los registros actuales no tienen `actorId`. Falta confirmar si se importa.
  - Tecnología del broker (D-ARQ-01).

  **Nota de implementación (Issue #115, monolito):**
  - **Tabla `outbox_events`** (migración `V4__create_outbox_events.sql`): `id`, `event_id` (único, el `eventId` del sobre), `event_type`, `exchange`, `routing_key`, `payload` (`jsonb`, el sobre completo de ADR-34), `created_at`, `published_at` (`NULL` mientras está pendiente), `attempts`, `next_attempt_at` y `last_error`. Un índice parcial cubre solo los pendientes.
  - **Escritura:** `AuditEventPublisher.record` exige una transacción abierta (`Propagation.MANDATORY`) y nunca llama al broker. Por ahora se guardan `IncidentReported` e `IncidentStatusChanged`; el resto del catálogo de ADR-34 queda pendiente.
  - **Publicador (`OutboxRelay`):** cada segundo (`urbanpulse.outbox.relay.delay-ms`) lee hasta 50 eventos pendientes por `created_at` con `FOR UPDATE SKIP LOCKED`, de modo que dos instancias no publican a la vez el mismo evento. Se detiene en el primer fallo, y los eventos más recientes esperan a que se reintente el que falló. Entre varias instancias el orden no está garantizado; las consultas de la auditoría ordenan por `occurredAt`. Se desactiva con `OUTBOX_RELAY_ENABLED=false`: los eventos se siguen guardando, sin enviarse.
  - **Confirmaciones:** un evento se marca como publicado solo si el broker lo confirma (*publisher confirms*, 5 s de espera) y al menos una cola lo recibe (`mandatory` y *publisher returns*). Hasta que la auditoría crea su cola, los eventos esperan en la tabla. Si la confirmación se pierde, el evento se envía otra vez.
  - **Reintentos:** espera de min(2^intentos segundos, 5 minutos) con un *jitter* de ±25 %, sin límite de intentos. El motivo del último fallo queda en `last_error`.
  - **Purga (`OutboxPurgeJob`):** cada día a las 03:30 borra los eventos publicados hace más de 7 días (`urbanpulse.outbox.purge.cron` y `urbanpulse.outbox.retention-days`). Los pendientes no se borran nunca.
  - **Métrica:** `outbox.events.pending` (`outbox_events_pending` en Prometheus) cuenta los eventos sin publicar. Solo se expone con el perfil `k6` (ADR-13).
  - **Health:** `management.health.rabbit.enabled=false`; `/actuator/health` del monolito no depende de RabbitMQ, así que sigue en `UP` con el broker caído.
  - **Prueba de caída:** `OutboxBrokerOutageTest` pausa un RabbitMQ real, comprueba que el cambio de estado se confirma y que el evento se publica al volver el broker.

# ADR-21: Identificador de correlación en respuestas y logs

- **Asunto (Issue):**
  Actualmente `X-Request-ID` se devuelve en errores, pero las respuestas correctas, llamadas entre servicios, eventos y logs no comparten necesariamente un identificador. Esto dificulta seguir una operación distribuida sin confundir la petición con la incidencia o el evento.

- **Decisión (Decision):**
  Propagar un identificador de correlación de extremo a extremo:
  - En la entrada, aceptar `X-Request-ID` solo si cumple el formato y la longitud que acuerde la implementación; si falta o no es válido, generar un UUID nuevo.
  - Devolver el mismo valor en la cabecera `X-Request-ID` de todas las respuestas, tanto correctas como de error.
  - En errores, hacer que `ApiError.requestId` coincida con la cabecera.
  - Propagar el valor en llamadas internas, en el campo `correlationId` del sobre de eventos y en el contexto de logging (MDC).
  `incidentId` identifica la incidencia, `eventId` identifica un evento y `X-Request-ID`/`correlationId` identifica una petición o flujo; no son intercambiables.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Observabilidad / Trazabilidad.

- **Supuestos (Assumptions):**
  - Los servicios pueden propagar una cabecera común y el sobre F5 puede transportar `correlationId`.
  - El identificador se usa para soporte y diagnóstico, no como identidad ni como autorización.
  - El formato definitivo de valores recibidos de clientes se valida antes de implementar el filtro común.

- **Restricciones (Constraints):**
  - No confiar sin validar en un ID arbitrario recibido del cliente; limitar formato y longitud para prevenir abuso de logs.
  - No registrar tokens, credenciales, payloads de reportes, emails ni datos personales innecesarios.
  - No usar el identificador de correlación como etiqueta de métricas de alta cardinalidad.
  - Respetar las restricciones de privacidad de ubicación: F4 no registra UUID ni coordenadas de incidencias en logs de acceso.

- **Posiciones (Positions):**
  1. **Propagar un ID y devolverlo siempre (Seleccionada):** permite correlacionar respuestas correctas y errores, llamadas internas, eventos y logs; requiere filtros/interceptores consistentes y validación del ID entrante.
  2. **Generar IDs diferentes por servicio y correlacionar por timestamps:** evita propagar cabeceras, pero no reconstruye de forma fiable una operación distribuida.

- **Argumento (Argument):**
  Un identificador uniforme permite seguir una petición a través de servicios incluso si termina con éxito o si falla en un componente intermedio. Mantener separados los identificadores de petición, incidencia y evento evita usar un dato de trazabilidad como credencial o clave de negocio.

- **Implicaciones (Implications):**
  - Añadir un filtro/interceptor que genere o valide el ID y lo devuelva en todas las respuestas HTTP.
  - Mantener `ApiError.requestId` y la cabecera sincronizados en el manejador global y en los errores de seguridad.
  - Propagar el ID en clientes REST, publicadores/consumidores de eventos y MDC, coordinándolo con el formato de logs de RA4.
  - Alinear ADR-06 con el DTO `ApiError` real: `type`, `title`, `status`, `code`, `detail`, `instance`, `requestId` y `errors` opcional. El campo `timestamp` no forma parte del DTO actual.

- **Decisiones relacionadas (Related decisions):**
  - [D-RA2-02](../design-docs/documento-diseno.md#d-ra2-02-identificador-de-correlación-en-respuestas-y-logs): propagación y uso de correlación.
  - [ADR-06](ADR-06-manejador-global-excepciones-api.md): formato de error y coincidencia de `requestId`.
  - [ADR-10](ADR-10-estandarizacion-identificadores-uuid-idor.md): UUID de dominio distinto de la correlación y no equivalente a autorización.
  - [ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md): `correlationId` en el sobre de auditoría.
  - [ADR-13](ADR-13-observabilidad-local-actuator-prometheus.md): métricas/logs operativos, coordinados con RA4.

- **Requisitos relacionados (Related requirements):**
  - **RA2:** trazabilidad entre servicios.
  - **RA4:** logs estructurados y observabilidad.
  - **F5:** correlación de eventos de auditoría.

- **Artefactos relacionados (Related artifacts):**
  - Filtro/interceptor HTTP del monolito y de los microservicios.
  - `ApiError`, `GlobalExceptionHandler`, `SecurityConfiguration` y `docs/api/acuerdo-api.md`.
  - Cliente REST, sobre de eventos F5 y configuración MDC de logs.

- **Principios relacionados (Related principles):**
  - **Trazabilidad:** conservar una referencia común durante el flujo distribuido.
  - **Privacidad:** no incluir datos personales o payloads sensibles en logs.
  - **Separación de responsabilidades:** correlación no autentica ni autoriza.

- **Notas (Notes):**
  Registrado en la Issue #100. Decisión de origen: [D-RA2-02](../design-docs/documento-diseno.md#d-ra2-02-identificador-de-correlación-en-respuestas-y-logs), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  El formato/longitud de IDs de entrada y la estructura de logs se coordinan con RA4 antes de la implementación.

  **Nota de implementación (Issue #112, monolito):**
  - **Formato aceptado:** `^[A-Za-z0-9._-]{1,64}$`, el mismo que ya usa audit-service. Cubre UUID e IDs de proxies o de k6, y deja fuera saltos de línea, espacios y cadenas largas (inyección en cabeceras y logs). Un valor no válido no da error: se sustituye por un UUID nuevo.
  - **Dónde se resuelve:** `RequestIdFilter` (`com.urbanpulse.tracing`), primer filtro de la cadena (`Ordered.HIGHEST_PRECEDENCE`), antes de Spring Security, para que también los 401/403 lleven el mismo valor. Pone la cabecera antes de ejecutar el resto de la cadena, porque cuando el cuerpo empieza a escribirse ya no se pueden añadir cabeceras.
  - **Dónde queda disponible:** en la cabecera de la respuesta, en un atributo de la petición (`RequestId.from(request)`) y en el MDC con la clave `requestId` (`RequestId.current()`). El MDC se limpia al terminar la petición, porque los hilos del servidor se reutilizan.
  - **Errores:** `GlobalExceptionHandler` y los manejadores 401/403 de `SecurityConfiguration` reutilizan ese valor en lugar de generar otro, así que `ApiError.requestId` coincide con la cabecera.
  - **Llamadas salientes:** un `RestTemplateCustomizer` añade `RequestIdPropagationInterceptor` a todo `RestTemplate` creado con `RestTemplateBuilder`. El cliente de F4 (#127) debe crearse así para reenviar la cabecera sin código adicional.
  - **Eventos:** el *outbox* de F5 (#115) copia `RequestId.current()` en `correlationId`. Fuera de una petición (tareas programadas) el valor está vacío.
  - **Logs:** `logging.pattern.level` añade `[requestId=...]` a cada línea. Es un formato provisional de texto; el formato JSON definitivo lo fija RA4 (#133) reutilizando la clave `requestId` del MDC.
  - **Microservicios:** cada servicio replica el filtro con este mismo contrato (cabecera, patrón, clave de MDC) en vez de compartir una librería común, para no acoplar sus builds. Se aplica en audit-service y en el servicio de contexto cuando se integren en `main`.

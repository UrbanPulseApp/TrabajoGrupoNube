# 🏗️ Arquitectura del Sistema - UrbanPulse

## Visión General

UrbanPulse evoluciona de un monolito modular a un **monolito más microservicios**. Este documento distingue dos arquitecturas:

- **Implementada:** un **monolito modular** en capas (Layered Architecture), con un Backend REST en Java con Spring Boot, un Frontend Single Page Application (SPA) en React y una base de datos relacional PostgreSQL ejecutada en Docker Compose. Se le ha añadido el primer microservicio, el de **auditoría** (`audit-service`), con su propia base de datos. En desarrollo, el backend y el frontend se ejecutan fuera de contenedores y Docker Compose levanta PostgreSQL; con perfiles, Compose ejecuta también el resto ([development.md §2.6](development.md#26-arquitectura-completa-con-docker-compose-iteración-2)). La describen las secciones siguientes.
- **Aceptada para la iteración 2:** el monolito se mantiene como núcleo de incidencias y se añaden un microservicio de contexto externo y otro de auditoría (este ya implementado). La resume la sección [Arquitectura de la iteración 2](#arquitectura-de-la-iteración-2) y se implementa en la épica [#135](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/135).

---

## Componentes Principales

| Componente | Tecnología | Responsabilidad |
|-|-|-|
| **Frontend Web** | React + Vite | Interfaz de usuario interactiva para ciudadanos, operadores, técnicos y analistas. |
| **API REST Backend** | Java 11 + Spring Boot | Exposición de endpoints REST, validaciones y lógica de negocio. |
| **Lógica de negocio** | Servicios (`*Service`) | Reglas de dominio: ciclo de vida de incidencias, asignaciones, evidencias, notificaciones y analítica. |
| **Capa de Persistencia** | Spring Data JPA / Hibernate | Mapeo objeto-relacional y consultas a la base de datos. |
| **Migraciones** | Flyway | Esquema definido por migraciones SQL versionadas (`db/migration`); Hibernate solo lo valida ([ADR-19](adr/ADR-19-base-datos-por-servicio-migraciones.md)). |
| **Base de Datos** | PostgreSQL 16 | Persistencia relacional de usuarios, incidencias, asignaciones, adjuntos, notificaciones y roles. |
| **Caché** | Redis 7 | Guarda 60 s los indicadores del panel. Es prescindible: sin ella se calculan en PostgreSQL ([ADR-38](adr/ADR-38-cache-indicadores-panel-redis.md)). |
| **Seguridad** | Spring Security | Autenticación, autorización por rol, contraseñas con BCrypt, sesiones `HttpOnly` y protección CSRF ([ADR-12](adr/ADR-12-autenticacion-multirol-bcrypt-rbac.md)); identificadores `UUID` opacos contra IDOR ([ADR-10](adr/ADR-10-estandarizacion-identificadores-uuid-idor.md)). |
| **Documentación de la API** | springdoc-openapi (OpenAPI 3 / Swagger UI) | Genera y expone la especificación OpenAPI del contrato REST. |
| **Evidencias** | Cloudinary (SDK de Java) y disco local | Imágenes nuevas en Cloudinary, con reserva de cupo y conciliación de cargas fallidas; PDF y adjuntos antiguos en disco ([ADR-15](adr/ADR-15-imagenes-incidencias-cloudinary.md) y [ADR-07](adr/ADR-07-almacenamiento-adjuntos-evidencias.md)). |
| **Integraciones Externas** | Adapter Pattern | Comunicación resiliente con servicios de geolocalización y entorno urbano (clima, tráfico). |
| **Observabilidad** | Spring Boot Actuator + Micrometer Prometheus | `health` público en todos los entornos; métricas para Prometheus y Grafana solo con el perfil local `k6` ([ADR-13](adr/ADR-13-observabilidad-local-actuator-prometheus.md)). |
| **Microservicio de auditoría** | Java 11 + Spring Boot (`audit-service`) | Consume los eventos de dominio y ofrece su consulta a `AUDITOR` y `ADMIN` ([ADR-36](adr/ADR-36-base-datos-auditoria-solo-insercion.md) y [ADR-37](adr/ADR-37-rol-auditor-autorizacion-microservicio.md)). |
| **Base de datos de auditoría** | PostgreSQL 16 (contenedor propio) | Registro inmutable `audit_events` y proyección `incident_status_history`. |
| **Broker** | RabbitMQ 4 | Colas durables de la auditoría, con sus colas de mensajes fallidos ([ADR-35](adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md)). Recibe del monolito los eventos `IncidentReported` e `IncidentStatusChanged`. |
| **Tabla de salida** | PostgreSQL (`outbox_events`) + Spring AMQP | Guarda cada evento de auditoría en la misma transacción que el cambio y lo publica después en el broker, con confirmación y reintentos: si el broker cae, el evento espera ([ADR-35](adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md)). |
| **Proxy de entrada** | Nginx | Origen único del navegador: sirve la SPA y envía `/api/audit/**` a la auditoría y el resto de `/api/**` al monolito ([ADR-18](adr/ADR-18-proxy-entrada-servicios.md)). |

---

## Estructura en capas del Backend

El backend sigue una separación clara por responsabilidades:

- **`controller`** — exponen los endpoints REST y delegan en los servicios.
- **`service`** — contienen la lógica de negocio y orquestan las operaciones.
- **`repository`** — acceden a la base de datos mediante Spring Data JPA.
- **`entity`** — entidades de persistencia del dominio (`Incident`, `Report`, `User`, `Assignment`, `Attachment`, `AttachmentUploadReservation`, `StatusChange`, `GroupingDismissal`, `Notification`, `UrbanAsset`, `UrbanContext`, `ExternalObservation`).
- **`dto`** — objetos de transferencia que desacoplan la API de las entidades.
- **`exception`** — manejo centralizado de errores mediante `@RestControllerAdvice` y el DTO `ApiError`.
- **`cache`** — caché de los indicadores del panel en Redis: clave, caducidad e invalidación.
- **`external`** — integraciones con fuentes externas mediante el patrón Adapter.
- **`outbox`** — eventos de auditoría: los guarda en la tabla de salida, los publica en el broker, purga los antiguos y mide los pendientes.

---

## Microservicio de auditoría

`audit-service` es un proyecto Maven independiente, sin código ni tablas compartidos con el monolito. Su arranque está en su [README](../audit-service/README.md) y su API, en el [acuerdo de API](api/acuerdo-api.md#api-del-microservicio-de-auditoría-apiaudit).

- **`messaging`** — consume las colas de incidencias y de cuentas. Los fallos transitorios de la base de datos se reintentan y devuelven el mensaje a la cola; los mensajes no válidos van a la cola de mensajes fallidos.
- **`service`** — guarda cada evento una sola vez (por `eventId`) y, en la misma transacción, actualiza el tiempo que pasa la incidencia en cada estado.
- **`repository`** — SQL directo sobre `audit_events`, en la que el usuario de la aplicación solo puede insertar y leer.
- **`api`** — consulta paginada y de solo lectura.
- **`security`** — valida los tokens del monolito con su clave pública, sin llamarlo en cada petición.
- **`maintenance`** — tarea que reconstruye las proyecciones a partir de los eventos.

---

## Integraciones Externas

Las fuentes externas enriquecen cada incidencia con contexto urbano (geolocalización, clima y tráfico). En esta versión las integraciones están implementadas como **adaptadores mock** (`MockGeoLocationAdapter`, `MockTrafficAdapter`, `MockWeatherAdapter`), por lo que no dependen de servicios reales.

Siguen una **degradación controlada**: si una fuente externa falla o no está disponible, el registro y la consulta de la incidencia nunca se bloquean; se asignan valores de *fallback* documentados.

---

## Arquitectura de la iteración 2

El cliente aprobó el [documento de diseño](design-docs/documento-diseno.md) el 2026-12-01. De lo que sigue, están implementados el almacenamiento de imágenes en Cloudinary, la emisión de tokens del monolito, los reportes ciudadanos con su alta (`POST /api/reports`), el proxy de entrada, el broker y el microservicio de auditoría con los eventos `IncidentReported` e `IncidentStatusChanged` que publica el monolito (faltan los demás eventos del catálogo de [ADR-34](adr/ADR-34-catalogo-esquema-eventos-auditoria.md) y el dashboard, [#131](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/131)); el resto es el objetivo de la épica [#135](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/135).

| Elemento | Responsabilidad | Datos propios | Decisiones |
|-|-|-|-|
| **Monolito (núcleo)** | Dominio de incidencias, reportes ciudadanos, usuarios y sesión. Emite los tokens y publica los eventos de dominio. | PostgreSQL actual, con la tabla de salida `outbox_events` | [ADR-02](adr/ADR-02-uso-springboot-api-rest-backend.md), [ADR-25](adr/ADR-25-reporte-ciudadano-incidencia-normalizada.md) y [ADR-35](adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md) |
| **Microservicio de contexto externo (F4)** | Extrae y normaliza datos de Open Data Málaga y AEMET y los sirve al monolito. | PostgreSQL propio | [ADR-28](adr/ADR-28-datasets-open-data-malaga.md) a [ADR-33](adr/ADR-33-degradacion-controlada-contexto-externo.md) |
| **Microservicio de auditoría (F5)** | Recibe los eventos y ofrece su consulta a `AUDITOR` y `ADMIN`. | PostgreSQL propio, de solo inserción | [ADR-34](adr/ADR-34-catalogo-esquema-eventos-auditoria.md) a [ADR-37](adr/ADR-37-rol-auditor-autorizacion-microservicio.md) |
| **Broker** | Entrega durable de los eventos del monolito a la auditoría. **RabbitMQ 4** ([#109](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/109)). | Colas persistentes | [ADR-16](adr/ADR-16-estilo-comunicacion-servicios.md) |
| **Proxy de entrada** | Enruta por prefijo las peticiones del frontend, sin lógica de negocio, y sirve la SPA. **Nginx** ([#109](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/109)). | Ninguno | [ADR-18](adr/ADR-18-proxy-entrada-servicios.md) |

Reglas comunes a todos los servicios:

- **Comunicación:** REST síncrono del monolito a F4 y eventos hacia F5. La caída de F4, F5 o el broker no impide registrar ni gestionar incidencias ([ADR-16](adr/ADR-16-estilo-comunicacion-servicios.md) y [ADR-22](adr/ADR-22-patrones-resiliencia-componentes.md)).
- **Datos:** una base de datos por servicio, sin consultas ni claves foráneas cruzadas, y con migraciones versionadas ([ADR-19](adr/ADR-19-base-datos-por-servicio-migraciones.md)). Las referencias entre servicios usan el `UUID` de la incidencia.
- **Seguridad:** la sesión permanece en el monolito y cada microservicio valida tokens firmados y autoriza sus recursos ([ADR-17](adr/ADR-17-autenticacion-entre-servicios.md)).
- **API:** paginación común en los listados masivos ([ADR-20](adr/ADR-20-formato-comun-paginacion.md)) y `X-Request-ID` propagado en respuestas, llamadas, eventos y logs ([ADR-21](adr/ADR-21-identificador-correlacion-peticiones.md)).

---

## Diagramas C4 y Decisiones de Arquitectura

- [**Diagramas de Arquitectura C4**](diagrama-C4/README.md): vistas de Contexto (Nivel 1), Contenedores (Nivel 2, implementado y aceptado para la iteración 2) y Componentes (Nivel 3).
- [**Acuerdo y Diseño de API REST**](api/acuerdo-api.md): especificación de endpoints, códigos HTTP y estructura de respuesta.
- [**Registro de Decisiones de Arquitectura (ADRs)**](adr/README.md): índice con el estado y el origen de cada decisión.
- [**Documento de Diseño**](design-docs/): diseño de la iteración 2, aprobado por el cliente, y acta de validación. Cada PR que implemente una decisión actualiza esta página y mueve lo que corresponda a la arquitectura implementada.

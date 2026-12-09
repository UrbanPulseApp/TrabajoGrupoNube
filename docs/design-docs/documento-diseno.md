# Documento de diseño de UrbanPulse: iteración 2

| Metadato | Valor |
|---|---|
| Estado | Aprobado por el cliente |
| Versión | 1.0 (versión 0.1 entregada el 2026-11-30 y aprobada sin cambios el 2026-12-01) |
| Autoría | Equipo UrbanPulse (ver responsables por sección) |
| Fecha de creación / última revisión | 2026-11-26 / 2026-12-01 |
| Iteración | 2: evolución a monolito más microservicios |
| Revisores | @GregorioMerchan y @JavierSantiburcio (Reviewers del repositorio); cliente: profesor de la asignatura |
| Aprobación del cliente | Aprobado el 2026-12-01 (ver [acta](validacion-cliente.md)) |
| Enlaces | Épica [#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80), [C4](../diagrama-C4/), [acuerdo-api](../api/acuerdo-api.md), [ADRs](../adr/) |

## Responsables por sección

| Sección | Contenido | Responsables | Issue |
|---|---|---|---|
| 1, 2, 3, 11, 12 y 13 | Partes comunes e integración del documento | @NachoGarcia15 | [#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80) |
| 5, 6.1, 6.7, 6.8, 6.9 y 7.1 a 7.5 | Arquitectura, paginación, trazabilidad y resiliencia | @JavierSantiburcio | [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83) |
| 4, 6.10, 7.7 y 10 | Requisitos de calidad, observabilidad y verificación | @MarioMerZap | [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83) |
| 6.2 y 6.4 | Dashboard y unificación de reportes | @NachoGarcia15 | [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86) |
| 6.3 | Imágenes en un servicio externo | @MarioMerZap | [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86) |
| 6.5 | Microservicio de contexto externo | @GregorioMerchan | [#84](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/84) |
| 6.6 | Microservicio de auditoría | @IvanPDcode | [#85](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/85) |
| 7.6, 8 y 9 | Privacidad, registro de decisiones y plan | Cada responsable añade lo de su área | |

## 1. Resumen ejecutivo

**Objetivo (una frase):** Que el personal municipal trabaje sobre incidencias sin duplicados, con contexto real de la ciudad y un registro completo de quién hizo cada cambio, sin que la caída de un componente detenga la gestión de incidencias.

UrbanPulse es hoy un monolito modular (Spring Boot, PostgreSQL y React) en el que cada aviso crea una incidencia, el contexto urbano sale de adaptadores simulados, las imágenes se guardan en el disco del servidor y el historial de estados no registra quién hizo cada cambio. Para la iteración 2 se propone pasar a **un monolito más dos microservicios con base de datos propia**: uno de contexto externo (Open Data Málaga y AEMET, actualizado periódicamente) y otro de auditoría (eventos de dominio, rol `AUDITOR` y dashboard). El monolito incorpora la unificación de reportes en incidencias normalizadas, un panel para operadores y técnicos y el almacenamiento de imágenes en un servicio externo. La razón principal de esta división es que el enunciado exige bases de datos independientes para el contexto y la auditoría, mientras que el resto del dominio sigue siendo cohesionado y no se beneficia de separarse. El principal riesgo es la complejidad que añade la comunicación entre servicios (broker, entrega sin pérdidas, autenticación entre servicios y consistencia eventual) para un equipo de cinco personas y una iteración corta; se mitiga con entregas incrementales y con la degradación controlada que el proyecto ya aplica (ADR-04).

## 2. Contexto y problema

- **Situación actual:**
  - Monolito modular con Java 11, Spring Boot 2.6, Spring Data JPA y Spring Security, una sola base de datos PostgreSQL 16 en Docker y una SPA con React, Vite y React Leaflet (ADR-01 a ADR-03). Detalle en [architecture.md](../architecture.md) y en los [diagramas C4](../diagrama-C4/).
  - Cada envío de un ciudadano crea una incidencia; solo hay detección preventiva de duplicados en el formulario (ADR-11) y no se guarda quién reporta (6.4).
  - El contexto urbano (barrio, tráfico y meteorología) sale de adaptadores simulados (`MockGeoLocationAdapter`, `MockTrafficAdapter` y `MockWeatherAdapter`) con valores de reserva si fallan (ADR-04). Los datos históricos de GECOR se cargan desde un CSV local.
  - Las evidencias se guardan en el disco del servidor (ADR-07).
  - `StatusChange` guarda cada transición, pero no el usuario que la hizo; hay cinco roles y ninguno de auditoría (ADR-05 y ADR-12, 6.6).
  - El mapa descarga hasta 5000 incidencias de una vez y no hay una vista de trabajo para operadores y técnicos (6.2).
  - Actuator, Prometheus y Grafana existen solo con el perfil `k6` (ADR-13). La línea base medida sostiene 500 peticiones por segundo y se degrada a partir de 600, cuando se agota el pool de conexiones a la base de datos ([resultados-k6.md](../resultados-k6.md)).
- **Problema:**
  - Los duplicados multiplican el trabajo del operador, llenan el mapa e inflan los totales.
  - Sin el usuario de cada cambio no se puede auditar quién validó, asignó o cerró una incidencia.
  - El contexto simulado no aporta información real ni se actualiza.
  - Guardar ficheros en el disco del servidor impide tener varias instancias del backend y complica el despliegue en la nube.
  - Operadores y técnicos no tienen indicadores ni filtros de trabajo, y algunas lecturas masivas no están paginadas.
  - Solo hay identificador de petición (`X-Request-ID`) en las respuestas de error, así que no se puede seguir una petición entre componentes.
- **Motivación:** El enunciado de la iteración 2 pide cinco funcionalidades (F1 a F5) y cuatro requisitos adicionales (RA1 a RA4), y exige que las propuestas se recojan en un documento de diseño validado por el cliente antes de refactorizar. La versión 0.1 se entregó como versión preliminar el 2026-11-30 y el cliente la aprobó sin cambios en la sesión de laboratorio del 2026-12-01 ([acta](validacion-cliente.md)).
- **Documentos relacionados:** [ADR-01 a ADR-14](../adr/), [acuerdo-api.md](../api/acuerdo-api.md), [resultados-k6.md](../resultados-k6.md), épica [#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80) e issues de área [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83) a [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).

## 3. Objetivos, no objetivos y alcance

**Objetivos**
- O1. **Panel (F1):** operadores y técnicos tienen una página con mapa de incidencias, indicadores y filtros, y los indicadores coinciden con los filtros aplicados (6.2).
- O2. **Imágenes (F2):** las imágenes de las incidencias se suben a un servicio externo y el alta de la incidencia no depende de que ese servicio responda (6.3).
- O3. **Unificación (F3):** los reportes de varios ciudadanos sobre el mismo problema quedan en una sola incidencia normalizada, y cada reporte se puede seguir hasta ella aunque se fusione o se separe (6.4).
- O4. **Contexto externo (F4):** un microservicio con base de datos propia extrae, normaliza y actualiza periódicamente datos de Open Data Málaga y de la AEMET, y el monolito los usa para dar contexto a las incidencias (6.5).
- O5. **Auditoría (F5):** un microservicio con base de datos propia registra cada estado y cambio de una incidencia con el usuario que lo hizo, con un dashboard al que solo acceden `AUDITOR` y `ADMIN` (6.6).
- O6. **Paginación (RA1):** todas las lecturas masivas de la API están paginadas con un formato común (6.7).
- O7. **Trazabilidad (RA2):** el UUID de la incidencia identifica la misma incidencia en todos los servicios y una petición se puede seguir de un servicio a otro (6.8).
- O8. **Resiliencia (RA3):** para cada componente está definido qué ocurre si no está disponible, y se comprueba parándolo (6.9 y 7.4).
- O9. **Observabilidad (RA4):** k6, Micrometer, logs estructurados, Prometheus y Grafana permiten medir los atributos de calidad de todos los servicios (6.10).

**No objetivos**
- N1. Separar en microservicios el resto del dominio (incidencias, usuarios, asignaciones y notificaciones): sigue en el monolito.
- N2. Agrupar reportes automáticamente sin confirmación humana (D-F3-02).
- N3. Notificaciones en tiempo real (WebSocket o *push*) y aplicación móvil.
- N4. Asistencia con IA o RAG, documentos normativos y modelos predictivos, previstos para fases posteriores (ia-contexto, §7).
- N5. Orquestación con Kubernetes o malla de servicios: el entorno de esta iteración es Docker Compose.
- N6. Rediseño visual de las páginas existentes.

**Dentro del alcance:** el monolito (incidencias, reportes, usuarios, asignaciones, notificaciones y metadatos de adjuntos); los microservicios nuevos de contexto externo y de auditoría con sus bases de datos; la comunicación entre servicios (D-ARQ-01); el proveedor externo de imágenes; las páginas nuevas del frontend (panel y auditoría); `acuerdo-api.md`, los diagramas C4, los ADR, `docker-compose.yml` y la pila de observabilidad.

**Fuera del alcance:** el despliegue en un proveedor cloud real, que esta fase del enunciado no pide (se mantiene la configuración externa para no impedirlo); la migración de los datos históricos de GECOR más allá de lo que decida D-F4-06; la gestión de identidades externa (proveedor OAuth o SSO).

### 3.1. Escenarios de uso

1. **Un vecino se suma a un aviso (F3).** Un ciudadano reporta un bache; el formulario le muestra que ya hay uno a pocos metros y elige "es el mismo". Su reporte se añade a esa incidencia, que pasa a tener dos reportes, y recibe las notificaciones de sus cambios de estado.
2. **El operador unifica duplicados (F3 y F5).** Al validar una incidencia, el operador ve una sugerencia de agrupación con otra cercana, las fusiona indicando el motivo y quienes reportaron reciben un aviso. La auditoría registra la fusión con el operador que la hizo.
3. **Un técnico organiza su jornada (F1).** El técnico abre el panel, que muestra por defecto sus incidencias asignadas en el mapa con sus indicadores, y actualiza el progreso de una de ellas.
4. **El operador analiza una zona (F1).** El operador filtra el panel por distrito y categoría; el mapa, la lista y los indicadores muestran los mismos datos.
5. **Una foto con el proveedor caído (F2 y RA3).** Un ciudadano adjunta una foto mientras el servicio de imágenes no responde; la incidencia se registra igualmente y el comportamiento con la foto es el que fija D-F2-03.
6. **Contexto de una incidencia (F4 y RA3).** Al registrar una incidencia, el monolito obtiene del microservicio de contexto el barrio, los activos cercanos y la meteorología de la AEMET. Si el microservicio no responde, la incidencia se registra sin contexto (D-F4-07).
7. **Revisión de auditoría de una incidencia (F5).** Una persona con rol `AUDITOR` consulta el historial completo de una incidencia: cada estado, quién lo cambió, con qué rol y cuándo, de forma paginada.
8. **El equipo mide la calidad (RA4).** El equipo lanza un escenario de k6 y sigue en Grafana la latencia, los errores y los mensajes pendientes de cada servicio, y localiza una petición concreta en los logs por su identificador.

## 4. Requisitos y drivers arquitectónicos

| ID | Tipo | Necesidad o escenario | Criterio de aceptación y evidencia | Prioridad |
|---|---|---|---|---|
| RQ-RA4-01 | Calidad | Medir latencia, errores y saturación del monolito y microservicios en pruebas reproducibles | k6 registra p95, errores y `dropped_iterations`; Prometheus/Grafana correlacionan con JVM, HTTP, BD y consumidor de eventos; logs JSON se correlacionan con `X-Request-ID` | Alta |
| RQ-RA4-02 | Calidad | Sostener la carga acordada en el entorno de referencia | En escenario de referencia, 500 req/s durante 1 min: p95 < 500 ms, errores HTTP < 1 % y cero iteraciones descartadas; repetir tres veces y conservar informe | Alta |
| RQ-RA4-03 | Calidad | Diagnosticar degradación sin publicar métricas sensibles | Por defecto solo `/actuator/health` sin detalles; métricas y dashboards accesibles solo en perfil local de prueba o canal de gestión autenticado; ningún secreto/dato personal en logs | Alta |
| RC-RA4-01 | Restricción | Reutilizar la pila ya presente en el repositorio | Actuator, Micrometer, Prometheus, Grafana y escenarios k6; demostrar en Compose local | Media |

Los criterios de carga se basan en mediciones, no garantizan capacidad de producción: [resultados-k6.md](../resultados-k6.md) señala 500 req/s sostenibles en su entorno local y una zona inestable a 600 req/s. Toda comparación debe acompañarse del hardware y configuración de referencia.

### 4.1. Objetivos de nivel de servicio (SLOs)

| Dimensión | Indicador | Umbral | Origen del umbral |
|---|---|---|---|
| Rendimiento | Latencia HTTP p95 en el escenario k6 de referencia | < 500 ms a 500 req/s durante 1 min | Medición de `resultados-k6.md`; no es garantía de producción |
| Fiabilidad | Respuestas HTTP fallidas en el mismo escenario | < 1 % | SLO ya usado en `resultados-k6.md` |
| Carga | Iteraciones descartadas en escenario de tasa de llegada | 0 | Criterio de `resultados-k6.md` |
| Diagnóstico | Petición de prueba correlacionada entre componentes | 100 % de saltos instrumentados llevan el mismo `X-Request-ID` | Criterio propuesto para RA2/RA4; validar con el equipo |

Estos SLOs se aplican a pruebas reproducibles de la iteración. No se fija disponibilidad mensual hasta disponer de despliegue y telemetría representativos.

## 5. Arquitectura actual y dependencias

- **C4 vigente:** [diagramas C4](../diagrama-C4/) (niveles 1 a 3): navegador, SPA React, API Spring Boot y PostgreSQL. El nivel 2 todavía describe la arquitectura implementada, no los microservicios propuestos.
- **Flujo actual:** el frontend usa la API REST del monolito y una sesión HTTP. El monolito contiene el dominio de incidencias, usuarios, asignaciones, adjuntos, notificaciones, cambios de estado y contexto urbano, persistidos en PostgreSQL. El contexto se obtiene de adaptadores mock; el histórico GECOR se lee de un CSV local. No existen llamadas entre microservicios ni broker.
- **Dependencias y restricciones:** Java 11, Spring Boot 2.6, Spring Security, Spring Data JPA/Hibernate, PostgreSQL 16, React + Vite y Docker Compose. La autenticación actual es por sesión con cookie `HttpOnly`, CSRF y RBAC (ADR-12); la API usa DTOs y UUID (ADR-10). El contrato vigente es [acuerdo-api.md](../api/acuerdo-api.md). Las propuestas de F4/F5 añaden servicios con bases propias, sin cambiar la propiedad del dominio de incidencias en el monolito.

### 5.1. ADRs existentes afectados

| ADR | Título | Áreas que pueden afectarlo | Qué cambia | Propuesta |
|---|---|---|---|---|
| ADR-01 | React para el frontend | F1, F5 | F5: el dashboard de auditoría es una página más de la SPA. F1: el panel (`/panel`) es otra página de la SPA y añade una librería de agrupación de marcadores para Leaflet. | F5: Sigue vigente. F1: Sigue vigente. |
| ADR-02 | Spring Boot, monolito modular | ARQ | El monolito sigue siendo el núcleo de incidencias; F4 y F5 se proponen como servicios independientes, no como sustitución completa del monolito. | Tras validar, conservar ADR-02 para el núcleo y complementarlo si se aprueban los servicios. |
| ADR-03 | PostgreSQL en Docker con JPA | ARQ, F4, F5 | F4 y F5 proponen bases propias; F5 propone PostgreSQL en un contenedor separado. La gestión del esquema de cada servicio se decide en D-ARQ-04. | Tras validar, conservar para el monolito y crear decisiones complementarias para motores/esquemas independientes. |
| ADR-04 | Degradación controlada de fuentes externas | RA3, F2, F4 | Mantener el principio de no bloquear el registro de incidencias por fallos de enriquecimiento; precisar el comportamiento por dependencia en RA3 y F4. | Propuesta: complementar tras validar la estrategia por dependencia; no marcar obsoleto ahora. |
| ADR-05 | Máquina de estados y StatusChange | F3, F5 | F5: `StatusChange` se mantiene, rellena `actorId` y publica un evento por transición (D-F5-04). F3: nuevo estado terminal `MERGED` desde `REPORTED` y `VALIDATED` (D-F3-03), y `ia-contexto.md` se alinea con el código y `acuerdo-api.md` (D-F3-05). | F5: Sigue vigente. F3: Sigue vigente, ampliada por el ADR de F3. |
| ADR-06 | Manejador global de excepciones y ApiError | RA2 | Conservar el formato de errores; añadir correlación uniforme entre respuestas, llamadas internas y logs sin sustituir el DTO de error. | Propuesta: conservar y complementar tras validar RA2. |
| ADR-07 | Almacenamiento de adjuntos en disco | F2 | F2 propone conservar el acceso a adjuntos antiguos y PDF, y almacenar nuevas imágenes en Cloudinary detrás de `ImageStorage` (D-F2-01/03). | F2: ampliada; ADR-07 sigue para legado/PDF y la parte de imágenes requerirá ADR propio si el cliente lo acepta. |
| ADR-08 | Paginación y filtrado para mapas | RA1, F1 | F1: el mapa pide solo el área visible con filtros, avisa si se recorta y agrupa marcadores (D-F1-03); queda fuera de la paginación común por ser una consulta espacial acotada. RA1: aplicar paginación a los listados masivos y a los nuevos listados de F3/F5. | Propuesta: conservar el tratamiento espacial de F1 y complementar con RA1 tras acordar excepciones y formato. |
| ADR-10 | Identificadores UUID contra IDOR | RA2, F3, F5 | F5: el UUID de la incidencia viaja en los eventos como `incidentId`. F3: `Report` usa UUID y `GET /api/reports/{id}` comprueba que el reporte sea del usuario o que consulte personal municipal. RA2: reutilizar el UUID de `Incident` entre servicios; no sustituye autorización. | Propuesta: ADR-10 sigue vigente; citarlo desde las decisiones nuevas, sin sustituirlo. |
| ADR-11 | Detección preventiva de duplicados | F3, F4 | F3: la detección preventiva pasa a ser el momento en que el ciudadano se suma a una incidencia existente; incluye `REOPENED` y usa un radio configurable único (D-F3-02). | F3: Sigue vigente; el ADR de F3 la amplía y la cita. |
| ADR-12 | Autenticación multirol y RBAC | ARQ, F1, F5 | F5: se añade el rol `AUDITOR` (seis roles) (D-F5-05). F1: sin roles nuevos; `TECHNICIAN` accede al panel y a sus indicadores (D-F1-01). ARQ: la sesión del usuario permanece en el monolito; la autenticación de llamadas entre servicios se define en D-ARQ-02. | Propuesta: mantener la sesión/RBAC del monolito y, tras validar, añadir ADR complementario para servicios; coordinar `AUDITOR` con F5. |
| ADR-13 | Observabilidad local con el perfil k6 | RA4 | RA4 propone añadir logs JSON correlacionados y métricas/paneles para los microservicios manteniendo la seguridad por perfil (D-RA4-01). | Sigue vigente y se amplía; solo se sustituye si la observabilidad de producción cambia el modelo. |
| ADR-14 | Aislamiento de la base de datos de tests | ARQ | Extender el principio de aislamiento a los tests de F4 y F5; cada servicio no debe escribir en los datos operativos de otro servicio. | Propuesta: mantener ADR-14 y replicar su aislamiento por servicio. |

## 6. Decisiones y diseño por área

Cada decisión se numera con el código de su área. El estado puede ser Propuesta, Aceptada, Rechazada o Modificada por el cliente, y lo actualiza la validación.

### 6.1. Arquitectura y comunicación entre servicios (ARQ)

Responsables: @JavierSantiburcio. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "Paso de monolito a monolito más microservicios. Los microservicios de contexto externo y de auditoría deben tener base de datos independiente."

#### Situación actual

La aplicación es un monolito modular Spring Boot con PostgreSQL y un frontend React. El monolito expone la API REST y conserva la propiedad de las incidencias. F4 propone extraer el enriquecimiento de contexto externo y F5 una proyección de auditoría con almacenamiento propio; todavía no hay comunicación entre servicios, autenticación interservicios ni un gateway. El C4 vigente describe únicamente lo implementado.

#### Cambios propuestos

Mantener el monolito como núcleo del dominio y añadir F4/F5 como servicios con persistencia independiente. Usar REST para consultas que necesitan respuesta inmediata y eventos durables para propagar cambios de dominio a auditoría. La topología, credenciales, rutas y tecnologías quedan sujetas a validación; estas propuestas no describen componentes ya desplegados.

#### Decisiones

##### D-ARQ-01: Estilo de comunicación entre servicios

- **Contexto:** el enriquecimiento de F4 se consulta dentro del flujo de la incidencia, mientras F5 necesita recibir cambios sin que una caída del auditor impida guardar la incidencia. Un único patrón no cubre ambos casos.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | REST síncrono para todas las llamadas, incluidas las notificaciones de auditoría. | Sencillo de observar y depurar; respuesta inmediata. | Acopla disponibilidad y latencia del monolito a F5; puede perder la notificación si el destino no está disponible. |
| B | Comunicación asíncrona por eventos para todas las interacciones. | Desacopla disponibilidad y permite absorber picos. | No sirve por sí sola para consultas de contexto que necesitan respuesta; añade consistencia eventual. |
| C | Mixto: REST síncrono para la consulta de contexto F4 y eventos durables para F5. | Ajusta el patrón al flujo y desacopla la auditoría. | Requiere contratos REST y de eventos, y operar un broker. |

- **Propuesta:** C. El monolito consulta el contexto de F4 por REST síncrona; para auditoría, publica cambios mediante outbox transaccional y pub/sub durable, con entrega al menos una vez y deduplicación por `eventId`, como propone F5. RabbitMQ es una candidata de F5, no una selección cerrada; confirmar broker, topología y contrato de F4 con los responsables antes de implementar.
- **Consecuencias:** los eventos pueden llegar con retraso o repetidos y los consumidores deben ser idempotentes. Si el broker no está disponible, el outbox debe conservar los eventos sin bloquear la transacción de negocio. El contrato de eventos y su versionado se acuerdan con F5; no se garantiza consistencia inmediata en la vista de auditoría.
- **Estado:** Aceptada

##### D-ARQ-02: Autenticación entre servicios y de los usuarios en los microservicios

- **Contexto:** hoy hay una sesión de usuario en el monolito y cinco roles (ADR-12); F5 propone el rol `AUDITOR`. Los microservicios deben autorizar al usuario y autenticar llamadas de servicio sin compartir sesiones ni confundir una identidad de usuario con una identidad técnica.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Compartir la sesión y la cookie del monolito con todos los servicios. | Reutiliza el inicio de sesión existente. | Acopla servicios a la sesión y a la configuración del monolito; amplía la frontera de confianza y la complejidad CSRF/CORS. |
| B | JWT firmados de vida limitada emitidos por el monolito para usuarios y tokens con identidad técnica para llamadas entre servicios. Cada servicio valida firma, emisor, audiencia y permisos. | Aísla sesiones, limita privilegios por servicio y permite validar usuarios sin consultar la sesión en cada petición. | Requiere emisión, rotación y validación seguras de claves y definir expiración, audiencias y revocación. |
| C | Claves compartidas estáticas para usuarios y servicios. | Implementación inicial sencilla. | Sin identidad de usuario verificable, rotación difícil y alto impacto si una clave se filtra. |

- **Propuesta:** B, usando JWT como formato candidato coherente con la propuesta de F5 de emitir desde el monolito un token de acceso para los servicios. Mantener la sesión/cookie actual para el frontend del monolito; no compartir sesiones. El token de usuario debe transportar solo identidad y roles necesarios (`AUDITOR`/`ADMIN` en F5), y el de servicio una identidad técnica y permisos mínimos. Algoritmo, expiración y mecanismo de rotación quedan pendientes de validación.
- **Consecuencias:** F4/F5 necesitan validación local de tokens y autorización explícita en cada endpoint. La emisión y custodia de claves, TLS, expiración y tratamiento de revocación deben acordarse antes de exponer APIs; UUID no equivale a autorización. Evitar almacenar tokens de usuario persistentes en el navegador.
- **Estado:** Aceptada

##### D-ARQ-03: Acceso del frontend a los servicios (API Gateway)

- **Contexto:** la SPA debe acceder a las funciones de F5 sin acoplarse a direcciones internas de contenedores. El camino de acceso afecta autenticación, CORS, exposición de servicios y la integración del panel F5.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | El navegador llama directamente a cada API usando una URL configurable. | Menos infraestructura y ruta explícita a cada servicio. | Expone cada servicio al navegador; requiere coordinar CORS, TLS y credenciales en cada uno. |
| B | Un punto de entrada/reverse proxy enruta por prefijo hacia monolito y microservicios, sin agregar lógica de negocio. | Origen único, rutas estables y menor acoplamiento del frontend al despliegue. | Añade un componente que configurar y mantener; debe evitar convertirse en un segundo backend de negocio. |

- **Propuesta:** B, con proxy de entrada mínimo y sin lógica de negocio. La SPA usa rutas del mismo origen para monolito y F5; el servicio sigue validando token y permisos. La tecnología, rutas concretas y si el proxy se despliega localmente o en infraestructura quedan pendientes de validar; no se presupone que hoy exista un API Gateway.
- **Consecuencias:** habrá que configurar en despliegue el enrutamiento y TLS, y acordar las rutas públicas con F5. El proxy no reemplaza autenticación ni autorización de cada servicio. Evitar dependencias del frontend en nombres DNS internos de Docker.
- **Estado:** Aceptada

##### D-ARQ-04: Base de datos por servicio y gestión del esquema

- **Contexto:** F4 y F5 requieren bases independientes. Separar también su propiedad lógica evita consultas cruzadas y claves foráneas que acoplen los ciclos de despliegue; el esquema debe evolucionar de forma reproducible.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Una instancia PostgreSQL compartida en desarrollo, con una base lógica independiente por servicio y migraciones versionadas propiedad de cada servicio. | Menor consumo local; conserva separación de datos y cambios repetibles. | La instancia sigue siendo un punto común de fallo y ofrece menos aislamiento operativo que instancias separadas. |
| B | Un contenedor PostgreSQL independiente para cada servicio con persistencia propia y migraciones versionadas propiedad de cada servicio. | Mayor aislamiento operativo y ciclos de despliegue independientes; coincide con la propuesta de contenedor propio de F5. | Más recursos y configuración, especialmente en desarrollo local y pruebas. |

- **Propuesta:** B para el entorno local: mantener el PostgreSQL actual del monolito y añadir contenedores PostgreSQL independientes para F4 y F5, con persistencia y credenciales propias. Cada servicio gestiona sus migraciones versionadas y solo accede a su base; el monolito conserva la autoridad sobre incidencias y F4/F5 guardan sus datos y referencias `incidentId`, sin FK entre bases. La topología de producción queda por validar con el equipo.
- **Consecuencias:** cada servicio obtiene aislamiento operativo y control sobre su esquema, a cambio de más recursos y configuración local. Replicar el aislamiento de tests de ADR-14 por servicio. No implica replicar tablas de negocio ni migrar globalmente el esquema actual.
- **Estado:** Aceptada

##### D-ARQ-05: Despliegue local, configuración externa y descubrimiento de servicios

- **Contexto:** el Compose actual levanta PostgreSQL y servicios del perfil de observabilidad, pero no los microservicios. La topología de desarrollo debe ser reproducible sin incrustar credenciales o direcciones de entorno en el código.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Configurar direcciones IP/hosts fijos y valores por entorno en archivos versionados. | Fácil de entender en una instalación pequeña. | Frágil ante cambios de red y puede filtrar secretos o causar diferencias entre entornos. |
| B | Compose para servicios/dependencias locales, variables de entorno para configuración y DNS interno de Compose para llamadas entre contenedores. | Reproducible, sin registro de servicios adicional y compatible con despliegue independiente. | Requiere documentar variables, dependencias y perfiles de arranque; las variables sensibles deben inyectarse localmente. |

- **Propuesta:** B. Extender Compose solo con los servicios y bases aprobados; usar nombres DNS de servicio para tráfico interno y variables externas para URLs, configuración y credenciales. Incluir health checks según RA3. No incluir secretos reales en el repositorio ni seleccionar aquí un mecanismo de secretos de producción.
- **Consecuencias:** se actualizan instrucciones de arranque y configuración de cada servicio. Compose DNS resuelve nombres, no sustituye autenticación ni define el descubrimiento para producción; ese entorno permanece fuera de alcance de esta propuesta.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

- F4 expone una API de contexto para consumo autenticado del monolito; rutas y DTOs se coordinan en #84.
- F5 añade las APIs de consulta y los eventos descritos en su sección; las rutas frontend quedan sujetas a D-ARQ-03.
- El monolito mantiene la autoridad de `Incident`; F4/F5 guardan referencias UUID, sin claves foráneas entre bases. La paginación y `X-Request-ID` comunes se especifican en RA1/RA2.

#### Cuestiones abiertas

- Validar con F4/F5 el patrón mixto, esquema de eventos, broker, token y contrato de errores antes de implementar sus interfaces.
- Acordar emisión/renovación de JWT, audiencias, caducidad, rotación de claves y credenciales técnicas sin compartir sesión.
- Acordar con el cliente proxy, rutas externas y límites de infraestructura local frente a producción.
- Acordar con F4/F5 una herramienta de migraciones y confirmar si producción mantiene la instancia compartida o separa instancias; reservar ADRs solo tras la validación.

### 6.2. Dashboard para operadores municipales y técnicos (F1)

Responsables: @NachoGarcia15. Issue: [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).

Enunciado: "Dashboard para los operadores municipales y técnicos con un mapa que incluya, al menos, las incidencias, indicadores generales con datos y posibilidades de filtrado de incidencias."

#### Situación actual

- **Páginas:** `/` (`ExplorePage`, pública: mapa y lista con panel superior), `/incidencias/:id`, `/reportar`, `/historico` y `/analitica` (`AnalyticsPage`, solo `OPERATOR`, `ADMIN` y `ANALYST` según `CAN_ANALYTICS` en `AuthContext.jsx`). No hay una vista de trabajo para el personal municipal.
- **Mapa:** `getMapIncidents` (`IncidentService.js`) pide `GET /api/incidents/map` con un *bounding box* de todo el mundo y `limit=5000`, y el backend devuelve como máximo las 5000 más recientes. `MapIncidentResponse` incluye la descripción completa. `IncidentMarkersLayer` pinta un marcador por incidencia, sin agrupación (solo hay `leaflet` y `react-leaflet` en `package.json`). El endpoint no está documentado en `acuerdo-api.md`.
- **Filtros:** `ExplorePage` filtra en el navegador (estado, categoría y texto) sobre las incidencias ya descargadas, y sus contadores se calculan con esa misma lista. Si hubiera más de 5000 incidencias, los filtros y los contadores serían incorrectos sin avisar.
- **Indicadores:** `GET /api/analytics/summary` (`OPERATOR`, `ADMIN`, `ANALYST`) devuelve totales por estado, categoría y distrito y altas en 7 y 30 días, siempre sobre toda la tabla y sin filtros. El distrito sale de `UrbanContext`, que puede faltar si falló el enriquecimiento.
- **Técnicos:** `Assignment` guarda `technicianId`, pero ningún endpoint lista las incidencias asignadas a un técnico; solo se consultan las asignaciones de una incidencia concreta. `TECHNICIAN` no tiene acceso a la analítica.
- **Prioridad:** `Incident` no tiene campo de prioridad.

#### Cambios propuestos

Una página nueva, **Panel** (`/panel`), solo para `OPERATOR`, `TECHNICIAN` y `ADMIN`, con tres zonas que comparten los mismos filtros: indicadores arriba, mapa con las incidencias y lista paginada de trabajo. Al cambiar un filtro se actualizan las tres, porque el backend aplica la misma consulta a la lista, al mapa y a los indicadores. `ExplorePage` sigue siendo la vista pública del ciudadano y `/analitica`, el análisis territorial e histórico del analista.

Esquema de la página (orientativo):

```
┌──────────────────────────────────────────────────────────────────┐
│ Filtros: estado · categoría · distrito · fechas · asignadas a mí │
├────────────┬────────────┬────────────┬────────────┬──────────────┤
│ Pendientes │ Sin asignar│ En curso   │ Resueltas  │ Tiempo medio │
│ de validar │            │            │ (periodo)  │ de resolución│
├────────────┴────────────┴────────────┴─┬──────────┴──────────────┤
│                                        │ Lista de trabajo        │
│   Mapa: marcadores agrupados por zona  │ (paginada, ordenable)   │
│   y color por estado                   │ · incidencia, estado,   │
│                                        │   reportes, antigüedad  │
└────────────────────────────────────────┴─────────────────────────┘
```

Patrones y técnicas evaluados:

| Patrón o técnica | ¿Se usa? | Motivo |
|---|---|---|
| Especificación de consulta compartida (JPA `Specification`) | Sí | Un único objeto de filtros genera la consulta de la lista, del mapa y de los indicadores, así que los números siempre coinciden con lo que se ve. |
| Agregación en la base de datos | Sí | Los indicadores se calculan con `GROUP BY` y no descargando incidencias al navegador. |
| Agrupación de marcadores en el cliente | Sí | Mantiene el mapa legible con cientos de incidencias en la misma zona. |
| Composición de APIs o pasarela | No | El panel solo usa datos del monolito; no llama a la auditoría ni al contexto externo para pintarse (D-RA3-02). |
| CQRS o réplica de lectura | No por ahora | El volumen actual no lo justifica; se reevaluará con mediciones de k6 (D-RA4-02). |

#### Decisiones

##### D-F1-01: Alcance del dashboard frente a Explorar y Analítica, y vista por rol

- **Contexto:** Ya hay un mapa público (`ExplorePage`) y una página de indicadores (`/analitica`). Hay que decidir si el dashboard es una página nueva o una ampliación de alguna de ellas, y qué ve cada rol. Afecta a la seguridad (qué datos internos llegan a vistas públicas) y a la estructura del frontend.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Ampliar `ExplorePage` con bloques que solo ve el personal municipal | Reutiliza la página que ya existe. | Mezcla la vista pública con la interna; llena la página de condiciones por rol; los endpoints públicos acabarían devolviendo datos internos. |
| B | Página nueva `/panel` para el personal municipal, que reutiliza los componentes del mapa y de los filtros, con valores por defecto según el rol | Separa con claridad lo público de lo interno; permisos explícitos; cada rol ve primero su trabajo. | Una página más que mantener. |
| C | Ampliar `/analitica` con el mapa y los filtros | Ya tiene indicadores. | La analítica es histórica y para `ANALYST`, que no gestiona incidencias; habría que abrirla a `TECHNICIAN`. |
| D | Dashboard en Grafana | Gráficos sin programar. | Grafana es para la observabilidad técnica (D-RA4-01); no tiene los roles de la aplicación ni permite actuar sobre las incidencias. |

- **Propuesta:** B.
  - **`OPERATOR` y `ADMIN`:** todas las incidencias activas por defecto, con accesos directos a "pendientes de validar" y "con sugerencias de agrupación" (F3).
  - **`TECHNICIAN`:** por defecto, filtro "asignadas a mí" activado; puede quitarlo para ver el resto.
  - `ANALYST`, `AUDITOR` y `CITIZEN` no ven el panel: tienen `/analitica`, el dashboard de auditoría (D-F5-06) y `ExplorePage`, respectivamente.
- **Consecuencias:** Nueva ruta y entrada de menú para `IS_STAFF` (`AuthContext.jsx`), nuevas reglas en `SecurityConfiguration` y sin roles nuevos. `ExplorePage` y `/analitica` no cambian de propósito.
- **Estado:** Aceptada

##### D-F1-02: Indicadores y endpoint de agregados

- **Contexto:** El enunciado pide "indicadores generales con datos" y filtrado. Si los indicadores no usan los mismos filtros que el mapa, el operador ve números que no cuadran con lo que tiene delante. Con la paginación de RA1, ya no se pueden calcular en el navegador.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Ampliar `GET /api/analytics/summary` con parámetros de filtro | Reutiliza el endpoint. | Sus permisos incluyen a `ANALYST` y no a `TECHNICIAN`; mezcla el análisis histórico con el trabajo diario; la respuesta crece con datos que la analítica no usa. |
| B | Endpoint nuevo `GET /api/dashboard/summary` con los mismos filtros que la lista y el mapa, calculado en la base de datos | Indicadores coherentes con el mapa; permisos propios del panel. | Solapa en parte con la analítica (se comparte el repositorio de consultas). |
| C | Calcular los indicadores en el navegador con las incidencias descargadas | Sin backend nuevo. | Incorrecto en cuanto la lista se pagina o se trunca; carga innecesaria en el cliente. |

- **Propuesta:** B.
  - **Indicadores:** incidencias por estado activo (pendientes de validar, sin asignar, asignadas, en curso y reabiertas); altas y resoluciones en el periodo filtrado; tiempo medio hasta la validación y hasta la resolución en el periodo, calculado con `StatusChange` en el propio monolito; reparto por categoría y por distrito; incidencias con más reportes y sugerencias de agrupación pendientes (F3). Para el técnico, sus asignaciones por estado.
  - **Filtros comunes** (lista, mapa e indicadores): estado (varios), categoría (varias), distrito, rango de fechas, texto, "asignadas a mí" (asignación activa con `technicianId` igual al usuario) y "con varios reportes". Las incidencias sin distrito aparecen como "Sin distrito".
  - **Prioridad:** el enunciado no la pide. Si el cliente la quiere como filtro, se añade `Incident.priority` (`LOW`, `MEDIUM`, `HIGH`), opcional y fijada por el operador al validar. Queda como cuestión abierta.
  - Los tiempos entre estados no se piden a la auditoría (D-F5-06): el panel operativo no debe depender de un servicio restringido y con consistencia eventual.
- **Consecuencias:** Una clase de filtros y una `Specification` compartidas por `GET /api/incidents`, `GET /api/incidents/map` y `GET /api/dashboard/summary`. Si las consultas de agregados resultan lentas, se valorará una caché corta, siempre a partir de una medición con k6.
- **Estado:** Aceptada

##### D-F1-03: Carga de muchas incidencias en el mapa

- **Contexto:** Hoy el mapa descarga hasta 5000 incidencias de golpe, con descripción incluida, y pinta un marcador por cada una. Con más datos, el mapa se recorta sin avisar, la respuesta pesa más y el navegador se ralentiza. RA1 exige paginación en las lecturas masivas, pero paginar un mapa ("página 1 de 20") no tiene sentido para quien lo mira.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Mantener la carga actual (todo el mundo, límite 5000) | Sin cambios. | Se recorta sin avisar; no escala; incumple el espíritu de RA1. |
| B | Pedir solo el área visible (*bounding box* del mapa) con los filtros, con un límite y un aviso de recorte, y agrupar los marcadores en el cliente | Reutiliza el endpoint con *bounding box* (ADR-08); poco desarrollo; la respuesta depende de lo que se ve. | Con poco zoom sobre toda la ciudad puede alcanzarse el límite; añade una librería de agrupación al frontend. |
| C | Agregación en el servidor por cuadrícula según el zoom (recuentos por celda) y puntos individuales con zoom alto | Respuesta de tamaño constante con cualquier volumen. | Consultas más complejas; probablemente requiere PostGIS, que hoy no se usa. |
| D | Mapa paginado | Cumple RA1 al pie de la letra. | Un mapa con una parte de los puntos engaña al usuario. |

- **Propuesta:** B, dejando C como evolución si las mediciones lo justifican.
  - El panel pide `GET /api/incidents/map` con el área visible y los filtros comunes, y vuelve a pedir al mover el mapa (cancelando la petición anterior con `AbortController`, como ya se hace en `ExplorePage`).
  - La respuesta indica cuántas incidencias hay en el área y si se ha recortado (`totalInBounds` y `truncated`); si se recorta, el mapa avisa de que hay que acercarse o filtrar.
  - El DTO del mapa queda en lo mínimo para pintar (identificador, título, categoría, estado, coordenadas, fecha y `reportCount`); la descripción se pide al abrir la vista previa.
  - Por defecto se muestran solo las incidencias activas.
  - Los marcadores se agrupan en el cliente con una librería de agrupación para Leaflet.
  - Se propone a D-RA1-01 considerar este endpoint una lectura acotada (límite y área), no masiva, y por eso no paginada. La lista de trabajo sí va paginada.
- **Consecuencias:** Cambia el formato de respuesta de `GET /api/incidents/map` (de lista a objeto con `items`), que solo usa nuestro frontend; se documenta por fin en `acuerdo-api.md`. ADR-08 sigue vigente y se amplía.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

| Método y ruta | Cambio | Permisos | Paginado |
|---|---|---|---|
| `GET /api/dashboard/summary` | Nuevo. Indicadores del panel con los filtros comunes | `OPERATOR`, `TECHNICIAN`, `ADMIN` | No (agregados) |
| `GET /api/incidents` | Modificado. Añade los filtros `district`, `assignedToMe`, `minReports` y estado y categoría múltiples. `assignedToMe` exige sesión | Público; `assignedToMe`, solo personal municipal | Sí |
| `GET /api/incidents/map` | Modificado. Añade los filtros comunes; devuelve `items`, `totalInBounds` y `truncated`; quita `description` | Público | No (acotado por área y límite) |

- **DTOs:** `DashboardSummaryResponse` (nuevo) y `MapIncidentsResponse` (nuevo, envuelve a `MapIncidentResponse`).
- **Datos:** sin tablas nuevas. `Incident.priority` solo si el cliente lo pide. `reportCount` viene de F3.
- **Frontend:** `DashboardPage` (`/panel`), entrada de menú para `IS_STAFF`, servicio en `frontend/src/services/` y librería de agrupación de marcadores.

#### Cuestiones abiertas

- ¿Quiere el cliente un campo de prioridad para filtrar, o bastan el número de reportes y la antigüedad?
- ¿Basta con actualizar el panel al cambiar filtros o mover el mapa, o se necesita refresco periódico? La propuesta no incluye actualizaciones en tiempo real.
- ¿Qué indicadores considera imprescindibles el cliente para operadores y para técnicos?

### 6.3. Imágenes en un servicio externo (F2)

Responsables: @MarioMerZap. Issue: [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).

Enunciado: "Servicio externo para subir las imágenes de las incidencias (por ejemplo, Cloudinary)."

#### Situación actual

El backend guarda los adjuntos en el sistema de archivos configurado por `ATTACHMENTS_DIRECTORY` y conserva en PostgreSQL sus metadatos (`filename`, tipo, tamaño, ruta, fecha, incidencia y usuario que lo subió). La descarga pasa por endpoints protegidos. La configuración actual admite imágenes y documentos PDF; el frontend limita la selección a cuatro archivos de hasta 10 MB cada uno. Este diseño sigue ADR-07, pero una carpeta local no se comparte automáticamente entre réplicas y los PDF no son imágenes para una CDN.

#### Cambios propuestos

Usar Cloudinary para las imágenes nuevas de incidencias, manteniendo en PostgreSQL los metadatos y referencias del proveedor. No se guardarán credenciales privadas en React ni en el repositorio. Las fotos se asociarán a la incidencia/reporte y se entregarán mediante HTTPS; miniaturas y variantes optimizadas se generarán bajo demanda. Los PDF seguirán en el almacenamiento de ficheros actual hasta que el cliente confirme que también deben migrarse. El acceso público o privado queda pendiente de validación de privacidad (7.6).

#### Decisiones

##### D-F2-01: Proveedor externo de imágenes

- **Contexto:** F2 solicita un servicio externo y cita Cloudinary como ejemplo. Elegir proveedor y persistir su modelo de identificadores afecta al coste, portabilidad, retención y entrega de imágenes.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Cloudinary detrás de una interfaz propia de almacenamiento de imágenes | CDN y transformaciones gestionadas; coincide con el ejemplo del enunciado; poca operación | Dependencia del proveedor, cuotas/coste y URLs/transformaciones específicas |
| B | Almacenamiento de objetos compatible con S3 y CDN separada | Más control y portabilidad | Hay que operar bucket, permisos, CDN y generación de miniaturas |

- **Propuesta:** A para esta iteración, detrás de una interfaz `ImageStorage` para no propagar SDK ni lógica Cloudinary por el dominio. Mantener los PDF en el proveedor de ficheros existente.
- **Consecuencias:** Añadir configuración externa (`CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`), implementación de proveedor y metadatos de referencia. El secreto solo existe en backend. Esta decisión ampliaría ADR-07 una vez aceptada; hay que verificar límites y condiciones de la cuenta elegida antes de desplegar.
- **Estado:** Aceptada

##### D-F2-02: Flujo de subida, validación, miniaturas y borrado

- **Contexto:** Una subida directa evita transportar bytes de imagen por el monolito; sin firma controlada, el cliente podría cargar activos arbitrarios o abusar del servicio. PostgreSQL y el proveedor externo no comparten transacción.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Backend emite parámetros de firma de corta duración; navegador sube directamente con petición firmada | Secreto y autorización permanecen en backend; reduce memoria y ancho de banda del monolito | Añade endpoint de firma, verificación posterior y compensación ante fallos |
| B | Navegador envía el fichero al backend, que valida y lo reenvía a Cloudinary | Un único límite de confianza y validación antes de enviar | Duplica tráfico y carga del backend; el servidor recibe todos los bytes |

- **Propuesta:** A: endpoint autenticado que entrega firma de corta duración y parámetros acotados (carpeta UrbanPulse, tipo `image`, formatos permitidos y `public_id` único generado por servidor). La firma no sustituye la autorización ni los límites de tamaño/cantidad. Validar el contenido real, tamaño y dimensiones antes de asociar el activo; no confiar solo en el MIME del navegador. Persistir `asset_id` inmutable, `public_id`, formato, bytes, dimensiones y URL HTTPS; generar miniaturas con transformaciones. La [documentación de Cloudinary](https://cloudinary.com/documentation/client_side_uploading) recomienda generar la firma en servidor para casos sensibles, evitando exponer el API secret.
- **Consecuencias:** Crear la referencia en BD solo tras confirmar la carga y verificar el activo y su contexto. Si falla la escritura en BD, borrar el activo remoto como compensación. Las eliminaciones remotas fallidas requieren reintento y conciliación para no dejar huérfanos. No sobrescribir activos existentes; la URL no será la identidad primaria. [Cloudinary documenta](https://cloudinary.com/documentation/upload_parameters) `asset_id` como identificador inmutable y `public_id` como referencia de entrega.
- **Estado:** Aceptada

##### D-F2-03: Migración de los adjuntos actuales y comportamiento ante fallos del proveedor

- **Contexto:** Los adjuntos actuales viven en disco local y pueden incluir PDF. Una migración destructiva o caída del proveedor podría dejar incidencias sin evidencia; el registro de la incidencia debe poder continuar sin imagen.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Migrar todos los ficheros al corte y retirar el origen local | Un solo proveedor tras el corte | Operación larga y arriesgada; exige verificar objetos y rollback; puede incluir PDF |
| B | Mantener lectura de adjuntos antiguos y usar Cloudinary solo para nuevas imágenes | Sin migración masiva ni corte destructivo; transición incremental | Conviven dos rutas y se mantiene almacenamiento local para PDF/legado |

- **Propuesta:** B. No borrar ni mover en masa los ficheros actuales en esta iteración. Leer registros antiguos desde `filePath` y los nuevos mediante el proveedor; una migración posterior requiere checksum, recuento, verificación de descarga y reversión.
- **Consecuencias:** Si Cloudinary falla, no se confirma una imagen inexistente: se muestra un error recuperable y el usuario puede reintentar; el reporte/incidencia podrá guardarse sin imagen, conforme a RA3. Las evidencias ya guardadas siguen sirviéndose desde su referencia. Añadir métricas de éxito/error y conciliación periódica de activos huérfanos.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

- `POST /api/attachments/upload-signature` (autenticado): devuelve firma y parámetros acotados, nunca el API secret. Valida rol, usuario/incidencia, límite de imágenes y contexto.
- `POST /api/incidents/{incidentId}/attachments` (autenticado): recibe referencia de Cloudinary, comprueba datos con el proveedor y crea `Attachment`; no acepta una URL arbitraria como prueba de carga.
- `GET /api/incidents/{incidentId}/attachments` mantiene autorización y entrega URL HTTPS o URL firmada según política de acceso que decida el cliente. `DELETE /api/attachments/{id}` elimina o marca para borrado remoto y reintenta fallos.
- Ampliar `Attachment` con `storageProvider`, `assetId`, `publicId`, `secureUrl`, dimensiones y estado de borrado; conservar `filePath` para legado (`storageProvider=LOCAL`). La clave y firma efímera nunca se persisten.
- Límite propuesto: máximo actual de 4 evidencias por carga y 10 MB por archivo, sujeto a confirmación de cuenta; definir límite de píxeles y formatos JPEG/PNG/WEBP. PDF no entra en esta API de imágenes.

#### Cuestiones abiertas

- ¿Las fotos deben ser públicas mediante URL HTTPS o privadas y servidas con URL firmada? ¿Se permiten caras/matrículas u otros datos personales y cuál es la retención?
- ¿Se migran los PDF en una fase posterior? ¿Qué cuenta y presupuesto de Cloudinary se autoriza?
- ¿Se mantienen 4 archivos/10 MB y puede registrarse el reporte si falla la carga? Propuesta: sí.

### 6.4. Unificación de reportes en una incidencia normalizada (F3)

Responsables: @NachoGarcia15. Issue: [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).

Enunciado: "Unificación en una única incidencia normalizada de los reportes de incidencias procedentes de diferentes ciudadanos. Trazabilidad de los reportes con la incidencia normalizada."

#### Situación actual

- **`Incident` es una entidad plana** (`com.urbanpulse.entity`, tabla `incidents`): `id`, `title`, `description`, `category` (texto libre de hasta 80 caracteres), `latitude`, `longitude`, `status` y `createdAt`. No tiene reportes asociados, relación con otras incidencias, prioridad ni dirección.
- **No se guarda quién reporta.** `IncidentService.create` no registra al usuario autenticado, aunque `POST /api/incidents` exige `CITIZEN`, `OPERATOR` o `ADMIN`. Por eso hoy no se puede ofrecer "mis reportes" ni avisar a quien reportó. Solo `Attachment` guarda su `uploader`.
- **Cada envío crea una incidencia nueva.** Si dos vecinos avisan del mismo bache, hay dos incidencias, con dos historiales de `StatusChange`, dos posibles asignaciones y dos marcadores en el mapa, y los totales de `/api/analytics/summary` cuentan dos.
- **Solo existe la detección preventiva de duplicados** (ADR-11): `GET /api/incidents/duplicates` prefiltra por *bounding box* y calcula la distancia con Haversine (radio por defecto de 50 m, categoría opcional). Busca solo en `REPORTED`, `VALIDATED`, `ASSIGNED` e `IN_PROGRESS` (`ACTIVE_STATUSES` en `IncidentService`), así que no tiene en cuenta `REOPENED`, que el frontend sí considera abierta (`OPEN_STATUSES` en `incidentMeta.js`). `ReportPage` consulta con 60 m y muestra "Ya hay un aviso a menos de 60 m", pero no vincula nada: si el ciudadano continúa, se crea otra incidencia; si desiste, su aviso no queda registrado en ningún sitio.
- **No hay fusión ni separación** de incidencias, ni forma de deshacer un duplicado una vez creado.
- **Notificaciones:** existe la entidad `Notification` (destinatario e incidencia), pero ningún cambio del ciclo de vida la genera; solo se crean con `POST /api/notifications`. Además, `GET /api/notifications/user/{userId}` recibe el usuario en la ruta en lugar de tomarlo de la sesión.
- **Máquina de estados:** el código (`IncidentStatus.canTransitionTo`) y `acuerdo-api.md` coinciden e incluyen `ASSIGNED → VALIDATED` y `REOPENED → IN_PROGRESS`. `ia-contexto.md` describe otro conjunto de transiciones sin esas dos.
- **Esquema:** se genera con `spring.jpa.hibernate.ddl-auto=update`, sin herramienta de migraciones (lo trata D-ARQ-04).

#### Cambios propuestos

Se separan dos conceptos que hoy son el mismo: el **reporte ciudadano** (`Report`, lo que envía cada persona, inmutable) y la **incidencia normalizada** (`Incident`, la unidad de trabajo que valida, asigna y cierra el personal municipal). Cada reporte pertenece a una sola incidencia y una incidencia agrupa uno o más reportes (N:1). El ciclo de vida, las asignaciones y el historial de estados siguen en la incidencia.

Patrón principal: **Agregado** (*Aggregate*). `Incident` es la raíz del agregado y sus reportes forman parte de él: solo se añaden, se mueven o se cuentan a través de la incidencia, en una transacción local por agregado. Las referencias a otros agregados (el usuario que reporta, las asignaciones) son por UUID y no por relación de objetos, para que el modelo no dependa de dónde viva cada dato si más adelante se separa en servicios.

Flujo propuesto:

1. Al reportar, el ciudadano ve las incidencias cercanas de la misma categoría (la detección preventiva actual, ADR-11). Si elige una ("es la misma"), su reporte se añade a esa incidencia.
2. Si no elige ninguna, el reporte crea una incidencia nueva en `REPORTED` y el sistema calcula **sugerencias de agrupación** con el mismo criterio.
3. El operador revisa las incidencias en `REPORTED` con sus sugerencias y decide: fusionar, descartar la sugerencia o validar. Nada se fusiona sin una persona (*human-in-the-loop*).
4. Cada reporte conserva el historial de las incidencias a las que ha pertenecido, cada ciudadano consulta sus reportes y todos los que reportaron reciben las notificaciones de la incidencia. Los cambios se publican como eventos de dominio hacia la auditoría (D-F5-01).

Patrones evaluados:

| Patrón | ¿Se usa? | Motivo |
|---|---|---|
| Agregado | Sí, patrón principal | La incidencia y sus reportes cambian juntos y deben ser coherentes (por ejemplo, el número de reportes). Una transacción por agregado. |
| Referencia por identidad (UUID) | Sí | `Report.reporterId` y `Incident` se relacionan por UUID con `User`, igual que `Assignment.incidentId` hoy. Cumple RA2 y facilita separar servicios después. |
| Eventos de dominio | Sí | Reportar, fusionar y separar se publican con el sobre y la tabla de salida de la auditoría (D-F5-01 y D-F5-02); F3 no añade infraestructura. |
| Bloqueo optimista | Sí | Evita que una fusión y un reporte simultáneos sobre la misma incidencia se pisen (`@Version` en `Incident`). |
| *Human-in-the-loop* | Sí | Principio del proyecto (ia-contexto, §1): el sistema sugiere y el operador decide. |
| Saga | No | Todo ocurre en el monolito y en su base de datos; la fusión es una transacción local. |
| CQRS para F3 | No | Las lecturas de reportes salen del mismo modelo; no hay un volumen que justifique otra base de datos. |

#### Decisiones

##### D-F3-01: Modelo de reporte ciudadano frente a incidencia normalizada

- **Contexto:** El enunciado pide unificar los reportes de varios ciudadanos en una incidencia normalizada y poder seguir cada reporte hasta ella. Es un cambio del modelo de dominio: afecta a la creación de incidencias, al mapa, a los totales, a las notificaciones y a la auditoría, y equivocarse obliga a migrar datos otra vez.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Autorreferencia en `Incident`: los duplicados siguen siendo incidencias, con un campo `canonicalIncidentId` que apunta a la principal | Cambio mínimo; los endpoints actuales siguen igual. | Los duplicados conservan su propio ciclo de vida y aparecen en listados, mapa y totales salvo que se filtren en cada consulta; no distingue lo que dijo un ciudadano de la unidad de trabajo; permite cadenas de duplicados. |
| B | Entidad nueva `Report` (reporte ciudadano) con relación N:1 con `Incident` (incidencia normalizada), dentro del agregado de la incidencia | Separa lo que se reporta de lo que se gestiona; el ciclo de vida solo existe en la incidencia; permite contar reportes, "mis reportes" y notificar a todos. | Hay que migrar las incidencias actuales (D-F3-05) y cambiar el alta, el contrato REST y el frontend. |
| C | Tabla de agrupación muchos a muchos entre incidencias, o entre reportes e incidencias, con su historial | Muy flexible para reagrupar. | Un reporte podría estar en varias incidencias a la vez; complica las consultas y la propiedad de los datos sin que el enunciado lo pida. |

- **Propuesta:** B.
  - **`Report`** (tabla `reports`): `id` (UUID), `incidentId` (UUID de la incidencia actual), `reporterId` (UUID del usuario), `description`, `category`, `latitude`, `longitude`, `createdAt` (UTC) y `linkType` (cómo se vinculó: `ORIGINAL`, `CITIZEN_CONFIRMED`, `MERGED` o `SPLIT`). El texto, la categoría y la ubicación del reporte no se modifican nunca: son lo que dijo el ciudadano.
  - **`Incident`** pasa a ser la versión normalizada: `title`, `description`, `category` y la ubicación se copian del primer reporte y el operador puede corregirlas al validar. La ubicación no se recalcula como centroide de los reportes, para que el marcador no se desplace con cada reporte. Se añaden `reportCount` y `lastReportedAt` (se actualizan en la misma transacción que el reporte), `mergedIntoIncidentId` (D-F3-03) y `version` (bloqueo optimista).
  - **`Attachment`** gana `reportId`: cada evidencia sigue colgando de la incidencia, pero recuerda de qué reporte viene, para moverla con él si se separa.
- **Consecuencias:** El alta pasa a ser "crear un reporte"; la incidencia se crea como efecto de ese alta o ya existe. Las consultas de incidencias, el mapa y los totales dejan de contar duplicados sin filtros adicionales. Hay que migrar los datos (D-F3-05) y adaptar `ReportPage`, `IncidentDetailPage` y `acuerdo-api.md`.
- **Estado:** Aceptada

##### D-F3-02: Criterio y modo de agrupación de reportes

- **Contexto:** Hay que decidir cuándo dos reportes describen el mismo problema y quién lo decide. Un criterio demasiado amplio junta problemas distintos (dos farolas a 30 m) y uno demasiado estricto deja duplicados. La agrupación automática es irreversible para el ciudadano, que deja de ver "su" incidencia.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Agrupación automática: el backend vincula el reporte a la incidencia candidata más cercana si cumple el criterio | Sin trabajo para el operador; mapa limpio desde el primer momento. | Falsos positivos invisibles; contradice el principio *human-in-the-loop*; un error mezcla historiales y asignaciones. |
| B | Solo manual: cada reporte crea una incidencia y el operador fusiona cuando detecta duplicados | Ningún error automático. | Es casi la situación actual: depende de que el operador encuentre los duplicados sin ayuda. |
| C | Mixta: el ciudadano confirma al reportar y, si no, el sistema sugiere candidatas que el operador confirma o descarta | Aprovecha la detección preventiva que ya existe; nadie agrupa sin que una persona lo confirme; el operador decide en el momento de validar, que ya forma parte de su trabajo. | Hay que desarrollar las sugerencias y su revisión; los duplicados no confirmados siguen visibles hasta que el operador los revisa. |

- **Propuesta:** C.
  - **Criterio de candidata:** misma categoría, distancia menor o igual que el radio (prefiltro por *bounding box* y Haversine, como hoy) e incidencia en un estado activo: `REPORTED`, `VALIDATED`, `ASSIGNED`, `IN_PROGRESS` y, a diferencia de hoy, `REOPENED`. Mientras la incidencia está activa no hace falta ventana temporal; las incidencias resueltas o cerradas se tratan en D-F3-03.
  - **Radio:** un único valor configurable (`REPORT_GROUPING_RADIUS_METERS`), con 50 m como valor inicial, que usan tanto el backend como `ReportPage` (hoy son 50 y 60 m). El valor es una hipótesis que se calibrará con los datos históricos de GECOR (H-F3-1) y se valida con el cliente; queda abierto un radio por categoría.
  - **Confirmación del ciudadano:** si al reportar elige una candidata, el reporte se añade a ella (`CITIZEN_CONFIRMED`) y no se crea incidencia.
  - **Sugerencias al operador:** si el reporte crea una incidencia nueva, el backend calcula sus candidatas al consultarlas (no se guardan) y el operador las ve en la incidencia en `REPORTED`. Si descarta una, se guarda el descarte para no volver a sugerirla.
  - **Mismo ciudadano, misma incidencia:** se admite el reporte (puede aportar una foto nueva), pero `reportCount` cuenta personas distintas.
- **Consecuencias:** `GET /api/incidents/duplicates` (ADR-11) se mantiene como paso de la confirmación del ciudadano y amplía los estados activos. Nuevos endpoints de sugerencias y descartes. El operador tiene una tarea más al validar.
- **Estado:** Aceptada

##### D-F3-03: Reportes sobre incidencias resueltas o cerradas; fusionar y separar incidencias

- **Contexto:** Un reporte puede llegar cuando la incidencia cercana ya está resuelta o cerrada: puede ser que no se arregló bien o que es un problema nuevo en el mismo sitio. Además, el operador necesita fusionar duplicados que no se agruparon al reportar y separar reportes agrupados por error. Estas operaciones mueven reportes, adjuntos e historial entre incidencias y no se pueden deshacer sin dejar rastro.
- **Alternativas para los reportes sobre incidencias terminadas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Siempre se crea una incidencia nueva | Sencillo; no altera incidencias terminadas. | Se pierde la pista de que el problema puede ser el mismo y haberse resuelto mal. |
| B | Se reabre automáticamente la incidencia (`RESOLVED → REOPENED`) | Refleja enseguida que el problema sigue. | Un ciudadano reabre trabajo municipal sin revisión; si era otro problema, se mezclan historiales. |
| C | Según el estado: si está `RESOLVED`, se sugiere al operador, que decide reabrir o crear una incidencia nueva; si está `CLOSED` o `REJECTED`, se crea una incidencia nueva que referencia a la anterior | Respeta la máquina de estados (`CLOSED` y `REJECTED` son finales) y el principio *human-in-the-loop*; conserva la relación entre ambas. | Un caso más en la revisión del operador. |

- **Alternativas para fusionar:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | La incidencia absorbida pasa a `REJECTED` con el motivo "duplicada de X" | No añade estados. | Mezcla rechazos reales con duplicados en los totales y en la auditoría; no hay enlace navegable a la incidencia principal. |
| B | Estado terminal nuevo `MERGED`, con `mergedIntoIncidentId` apuntando a la incidencia principal | Semántica clara; los enlaces antiguos siguen funcionando y llevan a la principal; los totales excluyen las fusionadas. | Cambia la máquina de estados (ADR-05) y los filtros por estado. |

- **Propuesta:** C para incidencias terminadas y B para fusionar.
  - **Fusionar** (`POST /api/incidents/{targetId}/merge`, `OPERATOR` o `ADMIN`): los reportes y adjuntos de las incidencias absorbidas pasan a la principal (`linkType = MERGED`) y las absorbidas pasan a `MERGED`, con su historial de `StatusChange` intacto. Solo se pueden absorber incidencias en `REPORTED` o `VALIDATED`, para no cancelar trabajo en curso: si tiene una asignación activa, el operador la devuelve antes a `VALIDATED` (la transición `ASSIGNED → VALIDATED` ya existe). La principal debe estar en un estado activo. El motivo es obligatorio.
  - **Separar** (`POST /api/incidents/{id}/split`, `OPERATOR` o `ADMIN`): el operador elige reportes de una incidencia y los mueve a una incidencia nueva (en `REPORTED`, con los datos del primero de ellos) o a otra existente activa (`linkType = SPLIT`). Sus adjuntos se mueven con ellos. La incidencia de origen conserva al menos un reporte. Deshacer una fusión es separar los reportes que llegaron con ella.
  - **Concurrencia:** las dos operaciones modifican varias incidencias en una sola transacción local; es la excepción a "una transacción por agregado", aceptable porque todo vive en la misma base de datos y es una acción poco frecuente de un operador. El bloqueo optimista (`version`) devuelve `409 Conflict` si otra operación cambió alguna de las incidencias, y el operador repite la acción. Si llega un reporte confirmado para una incidencia que acaba de pasar a `MERGED`, se añade a la indicada en `mergedIntoIncidentId`.
- **Consecuencias:** ADR-05 se amplía con `MERGED` (desde `REPORTED` y `VALIDATED`). Los filtros de estado, el mapa y los totales excluyen `MERGED` por defecto. `GET /api/incidents/{id}` de una incidencia fusionada devuelve `mergedIntoIncidentId` y el frontend redirige a la principal.
- **Estado:** Aceptada

##### D-F3-04: Trazabilidad, notificaciones y eventos de auditoría

- **Contexto:** El enunciado pide trazabilidad entre los reportes y la incidencia normalizada. El ciudadano quiere saber qué pasa con lo que reportó aunque se haya unificado con otros, el operador necesita ver de dónde sale cada incidencia y la auditoría debe registrar quién fusionó o separó qué (D-F5-01).
- **Alternativas para guardar el historial de vínculos:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | El monolito solo guarda el vínculo actual (`Report.incidentId`) y el historial queda en el microservicio de auditoría | Una sola fuente del historial. | La ficha de la incidencia y "mis reportes" dependerían de un servicio restringido a `AUDITOR` y `ADMIN`, con consistencia eventual; si la auditoría cae, se pierde la trazabilidad operativa. |
| B | El monolito guarda el vínculo actual y su propio historial (`report_incident_links`) y además publica los eventos a la auditoría | La trazabilidad operativa no depende de otro servicio; mismo criterio que `StatusChange` en D-F5-04. | El historial queda en dos sitios, con propósitos distintos. |

- **Propuesta:** B.
  - **Historial de vínculos** (`report_incident_links`): `reportId`, `fromIncidentId` (nulo en el alta), `toIncidentId`, `linkType`, `actorId`, `reason` y `linkedAt`. Se escribe en la misma transacción que el cambio.
  - **Consulta:** el personal municipal ve los reportes de una incidencia (paginados, D-RA1-01); cada ciudadano ve sus reportes con el estado actual de la incidencia a la que pertenecen, aunque haya cambiado por una fusión. El público solo ve `reportCount`, nunca quién reportó (7.6).
  - **Notificaciones:** cada cambio de estado de la incidencia, y cada fusión o separación que mueva un reporte, genera una notificación para cada persona distinta que reportó. Se generan con un *listener* del propio monolito después del *commit*: si falla, se registra en el log y no se deshace el cambio de estado (degradación controlada). Las notificaciones del usuario se consultan con la sesión (`/api/users/me/notifications`) y no con el `userId` en la ruta.
  - **Eventos para la auditoría** (catálogo de D-F5-01, tema `urbanpulse.incident-events`, mismo sobre y misma tabla de salida):

| Evento | Cuándo se publica | `incidentId` | `payload` |
|---|---|---|---|
| `ReportSubmitted` | Alta de un reporte | Incidencia a la que queda vinculado | `reportId`, `linkType` (`ORIGINAL` o `CITIZEN_CONFIRMED`) y categoría |
| `IncidentsMerged` | Fusión | Incidencia principal | `sourceIncidentIds`, `movedReportIds` y `reason` |
| `IncidentSplit` | Separación | Incidencia de origen | `targetIncidentId`, si es nueva, `movedReportIds` y `reason` |
| `GroupingSuggestionDismissed` | El operador descarta una sugerencia | Incidencia revisada | `candidateIncidentId` |
| `IncidentStatusChanged` (ya definido) | Paso de cada incidencia absorbida a `MERGED` | Incidencia absorbida | `previousStatus`, `newStatus = MERGED` y `reason` |

  El actor es el usuario autenticado (UUID y rol); en `ReportSubmitted` es quien reporta. No se envían el texto del reporte ni datos personales.
- **Consecuencias:** Tabla nueva en el monolito, notificaciones automáticas que hoy no existen y cuatro eventos más en el catálogo de F5. La auditoría puede reconstruir el historial completo de cualquier reporte.
- **Estado:** Aceptada

##### D-F3-05: Migración de las incidencias existentes

- **Contexto:** Las incidencias actuales (semilla `initial-data.json` y las creadas en pruebas) no tienen reportes ni quién las reportó. Además, la documentación describe dos máquinas de estados distintas. Hay que pasar al modelo nuevo sin perder datos ni dejar incidencias sin reporte.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Crear un reporte por cada incidencia existente (1:1) con sus mismos datos, sin agrupar las existentes | Todas las incidencias cumplen el invariante "al menos un reporte"; migración simple e idempotente. | `reporterId` queda vacío en los reportes migrados, porque hoy no se guarda; los duplicados existentes siguen ahí hasta que se fusionen. |
| B | Crear los reportes y además ejecutar la agrupación sobre las existentes y fusionar automáticamente | Limpia los duplicados de golpe. | Fusiones sin revisión humana, contrarias a D-F3-02. |
| C | No migrar: las incidencias antiguas quedan sin reportes | Sin trabajo de migración. | El código tendría que tratar dos tipos de incidencia para siempre. |

- **Propuesta:** A.
  - Un proceso único e idempotente crea un `Report` (`linkType = ORIGINAL`, `reporterId` nulo) y su primera fila de `report_incident_links` para cada incidencia que no tenga reportes, y fija `reportCount = 1`. Los duplicados existentes aparecen como sugerencias de agrupación para que el operador decida.
  - Se actualizan la carga inicial (`DatabaseDataLoader` e `initial-data.json`) y los guiones de k6 que usan `POST /api/incidents`.
  - **Conciliación de la máquina de estados:** la fuente de verdad es `IncidentStatus.canTransitionTo`, que coincide con `acuerdo-api.md`. Se corrige `ia-contexto.md` y se añade `MERGED` en los tres sitios.
  - Los datos abiertos históricos de GECOR no se tocan: no son reportes de usuarios de UrbanPulse.
  - Cómo se aplican los cambios de esquema (hoy `ddl-auto=update`) lo decide D-ARQ-04.
- **Consecuencias:** Los reportes migrados no tienen autor y no generan notificaciones. La migración se puede ejecutar varias veces sin duplicar reportes.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

**Monolito, endpoints:**

| Método y ruta | Descripción | Permisos | Paginado |
|---|---|---|---|
| `POST /api/reports` | Nuevo. Crea un reporte; con `targetIncidentId` se añade a esa incidencia (confirmación del ciudadano) y sin él crea una incidencia nueva. Devuelve `reportId` e `incidentId` | `CITIZEN`, `OPERATOR`, `ADMIN` | No |
| `POST /api/incidents` | Se mantiene durante la transición (frontend y k6) y crea internamente un reporte con su incidencia; se marca como obsoleto | `CITIZEN`, `OPERATOR`, `ADMIN` | No |
| `GET /api/incidents/{id}/reports` | Reportes de una incidencia | `OPERATOR`, `TECHNICIAN`, `ADMIN` | Sí |
| `GET /api/users/me/reports` | Reportes del usuario autenticado con el estado de su incidencia | Autenticado | Sí |
| `GET /api/reports/{id}` | Detalle de un reporte con su historial de vínculos. Comprueba que sea del usuario o que quien consulta sea personal municipal (IDOR) | Autor, `OPERATOR`, `TECHNICIAN`, `ADMIN` | No |
| `GET /api/incidents/{id}/grouping-suggestions` | Incidencias candidatas con su distancia, como máximo 10 | `OPERATOR`, `ADMIN` | No (acotado) |
| `POST /api/incidents/{id}/grouping-suggestions/{candidateId}/dismiss` | Descarta una sugerencia | `OPERATOR`, `ADMIN` | No |
| `POST /api/incidents/{targetId}/merge` | Fusiona `sourceIncidentIds` en la incidencia principal, con `reason` | `OPERATOR`, `ADMIN` | No |
| `POST /api/incidents/{id}/split` | Mueve `reportIds` a una incidencia nueva o a `targetIncidentId`, con `reason` | `OPERATOR`, `ADMIN` | No |
| `GET /api/users/me/notifications` | Notificaciones del usuario autenticado; sustituye a `GET /api/notifications/user/{userId}` | Autenticado | Sí |

- **Modificados:** `IncidentResponse` y `MapIncidentResponse` añaden `reportCount`; `IncidentResponse` añade `mergedIntoIncidentId`. `IncidentStatus` añade `MERGED`. `GET /api/incidents/duplicates` incluye `REOPENED` y usa el radio configurable. En `SecurityConfiguration`, la regla pública `/api/users/**` (hoy solo cubre el registro, `POST /api/users`) se limita a ese `POST`, para que `/api/users/me/**` exija sesión.
- **Errores:** `409 Conflict` por versión desactualizada o por estado no permitido en una fusión o separación; `ApiError` con `X-Request-ID`, como el resto.
- **DTOs nuevos:** `CreateReportRequest`, `ReportResponse`, `ReportLinkResponse`, `GroupingSuggestionResponse`, `MergeIncidentsRequest` y `SplitIncidentRequest`.
- **Datos:** tablas `reports`, `report_incident_links` y `grouping_dismissals`; `incidents` añade `report_count`, `last_reported_at`, `merged_into_incident_id` y `version`; `attachments` añade `report_id`.

**Frontend:** `ReportPage` envía el reporte con la incidencia elegida; `IncidentDetailPage` muestra el número de reportes, las sugerencias y las acciones de fusionar y separar (operador) y redirige si la incidencia está fusionada; página "Mis reportes"; servicios en `frontend/src/services/`.

#### Cuestiones abiertas

- Radio de agrupación: ¿50 m para todas las categorías o uno por categoría (por ejemplo, mayor para árboles caídos que para farolas)? Se calibrará con GECOR y se valida con el cliente.
- ¿Se permite fusionar una incidencia ya asignada o en curso, o se mantiene la restricción a `REPORTED` y `VALIDATED`?
- ¿Debe el número de reportes influir en la prioridad de la incidencia? Depende de si se añade el campo de prioridad (D-F1-02).
- ¿Debe el ciudadano ver cuántas personas más han reportado su misma incidencia? La propuesta muestra solo el número.

### 6.5. Microservicio de contexto externo: Open Data y AEMET (F4)

Responsables: @GregorioMerchan. Issue: [#84](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/84).

Enunciado: "Microservicio de extracción, normalización y gestión de datos externos para dar contexto a las incidencias. Deben seleccionarse qué datos del open data se van a emplear y añadir además la información meteorológica a partir de la AEMET. Este microservicio debe tener su propia base de datos independiente. La extracción de la información deberá actualizarse también cada cierto tiempo."

#### Situación actual

- **Modelo y persistencia:** `UrbanContext` guarda el contexto asociado al UUID de una incidencia (distrito, barrio, dirección, meteorología, tráfico y fecha de captura); `ExternalObservation` guarda mediciones asociadas al contexto, con fuente, métrica, unidad, valor y fechas de observación e ingesta. `UrbanAsset` representa activos georreferenciados. Las entidades se encuentran en `backend/src/main/java/com/urbanpulse/entity/` y utilizan la BD del monolito.
- **Obtención del contexto:** `ExternalContextService` reúne la información de `GeoLocationService`, `WeatherService` y `TrafficService`, implementados por `MockGeoLocationAdapter`, `MockWeatherAdapter` y `MockTrafficAdapter`. Los datos son simulados. `IncidentService` intenta capturar el contexto al registrar la incidencia y aplica valores de reserva si falla (ADR-04). La proximidad de activos se calcula con un prefiltrado por *bounding box* y Haversine, con radio de 100 m; `DatabaseDataLoader` carga activos de ejemplo.
- **API y frontend:** `GET /api/incidents/{id}/context` devuelve `UrbanContextResponse` con observaciones y activos cercanos; `IncidentDetailPage` y `UrbanContextPanel` presentan esta información. El histórico público `GET /api/opendata/incidents` lo sirve `OpenDataIncidentService` desde `data/gecor/gecor-2026.csv`, separado de las incidencias operativas.
- **Limitaciones:** no existe un microservicio independiente, ni una BD propia de contexto, ni extracción periódica de AEMET/Open Data. El histórico GECOR no es un inventario de activos ni una fuente de tráfico en tiempo real.

#### Cambios propuestos

Extraer la adquisición, normalización y consulta de datos externos a un microservicio Spring Boot (F4) con PostgreSQL independiente. Cada fuente tendrá un adaptador y un proceso de actualización programado. El servicio consultará sus propios datos persistidos, no a los proveedores en cada alta de incidencia. Se seleccionan cartografía municipal, paradas EMT y semáforos, junto con observaciones meteorológicas de AEMET. El monolito seguirá siendo propietario de `Incident` y conservará una instantánea del contexto de cada incidencia; consultará F4 por REST interno según D-ARQ-01. El frontend continuará usando la API del monolito y mostrará la fuente, fecha y disponibilidad de los datos. No se introducirán datos simulados como si fueran reales ni se bloqueará el flujo operativo si falla F4.

#### Decisiones

##### D-F4-01: Datasets de Open Data Málaga seleccionados

- **Contexto:** necesitamos identificar la zona de la incidencia y activos próximos mediante datos reales, con formatos reutilizables y un alcance asumible para la iteración.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Incorporar solo el histórico GECOR. | Reutiliza el CSV y el código existente. | No identifica límites administrativos ni activos actuales; no sustituye los mocks. |
| B | Cartografía de barrios/distritos y activos de transporte (paradas EMT y semáforos), con GECOR separado. | Aporta contexto espacial directamente útil y reutiliza el cálculo de proximidad. | Exige adaptar varios formatos y revisar la vigencia de cada fuente. |
| C | Importar desde el inicio todos los datasets municipales disponibles. | Mayor cobertura potencial. | Aumenta el coste de integración y añade información sin utilidad demostrada. |

- **Propuesta:** B. Seleccionar estos recursos oficiales de Open Data Málaga:

| Dataset | Formato de partida | Uso en F4 |
|---|---|---|
| [Sistema de Información Cartográfica - Barrio](https://datosabiertos.malaga.eu/dataset/sistema-de-informacion-cartografica-barrio) | GeoJSON EPSG:4326 | Identificar el barrio mediante punto en polígono. |
| [Sistema de Información Cartográfica - Distrito Municipal](https://datosabiertos.malaga.eu/dataset/sistema-de-informacion-cartografica-distrito-municipal) | GeoJSON EPSG:4326 | Identificar el distrito de la incidencia y permitir su filtrado. |
| [Líneas y horarios bus - Paradas](https://datosabiertos.malaga.eu/es/dataset/lineas-y-horarios-bus-paradas) | CSV | Obtener identificador, nombre y coordenadas de las paradas EMT próximas. |
| [Semáforos](https://datosabiertos.malaga.eu/es/dataset/semaforos/resource/d37c6784-ebf3-4728-9694-c1e61ebf4cd5) | GeoJSON EPSG:4326 | Localizar los semáforos incluidos en el inventario publicado (recurso de semáforos acústicos), sin presuponer cobertura completa ni estado de funcionamiento. |

- **Consecuencias:** normalizar coordenadas WGS84 (EPSG:4326; longitud/latitud en GeoJSON), conservar identificadores y procedencia, validar geometrías y licencias. No deducir congestión de la existencia de semáforos ni inventar direcciones: `trafficStatus` y `address` podrán quedar no disponibles hasta integrar una fuente fiable. La existencia de los recursos está contrastada en el catálogo, pero falta comprobar sus ficheros, campos efectivos, cobertura y frecuencia real antes de implementar. GECOR mantiene su finalidad histórica (D-F4-06).
- **Estado:** Aceptada

##### D-F4-02: Integración con AEMET

- **Contexto:** el adaptador meteorológico actual simula observaciones; el nuevo servicio debe obtener mediciones reales sin depender de una consulta externa por cada incidencia.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Consultar AEMET directamente por cada incidencia. | Implementación inicial sencilla. | Latencia externa, consumo de cuota y acoplamiento a la disponibilidad del proveedor. |
| B | Extraer observaciones periódicamente y persistirlas por estación y fecha. | Reutiliza datos entre incidencias, permite controlar antigüedad y fallos. | Requiere planificador, normalización y selección de estación. |
| C | Utilizar únicamente predicciones municipales. | Útil para previsiones. | Una predicción no demuestra las condiciones observadas cuando ocurrió una incidencia. |

- **Propuesta:** B. Usar [AEMET OpenData](https://opendata.aemet.es/) y su [API REST](https://opendata.aemet.es/dist/), con inventario de estaciones y `GET /api/observacion/convencional/datos/estacion/{idema}`. Obtener la respuesta de metadatos y descargar el recurso indicado en `datos`, validando el origen HTTPS y el formato. Seleccionar la estación válida más cercana de las configuradas para Málaga, conservar su identificador, distancia y fecha de observación; no presentar una medida de estación como medición exacta en la calle. Normalizar temperatura (°C), precipitación (mm, indicando el intervalo de medida), humedad (%) y viento (m/s) cuando estén disponibles y sean válidos. La clave `AEMET_API_KEY` será un secreto de F4, nunca una clave de frontend.
- **Consecuencias:** se necesita una clave y comprobar estaciones, unidades, frecuencia real y cuotas con respuestas de prueba. Valores ausentes permanecen nulos, nunca cero por defecto; `weatherSummary` se deriva de datos disponibles, sin inventar fenómenos. Guardar instante de observación y de ingesta en UTC y atribuir los datos a AEMET.
- **Estado:** Aceptada

##### D-F4-03: Base de datos propia y modelo normalizado

- **Contexto:** el enunciado exige una BD independiente; las observaciones y activos se reutilizan entre incidencias y no deben depender de las entidades JPA del monolito.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | PostgreSQL independiente con JPA, geometrías y consultas espaciales mediante PostGIS. | Reutiliza el motor y conocimientos del equipo; índices espaciales y consultas punto en polígono. | Añade una extensión y migraciones propias. |
| B | PostgreSQL independiente sin extensión espacial; geometrías procesadas en Java. | Menos requisitos de infraestructura. | Más lógica y coste de carga en memoria para polígonos y búsquedas. |
| C | BD documental independiente con índices geoespaciales. | Facilita conservar formatos variables de origen. | Introduce otro motor y obliga a adaptar las herramientas y el modelo actual. |

- **Propuesta:** A, PostgreSQL 16 en contenedor y volumen propios (`context-db`), con PostGIS como extensión candidata a validar, migraciones según D-ARQ-04 y credenciales exclusivas. Separar el modelo canónico de los DTO del monolito:

| Entidad propuesta | Campos principales y restricciones |
|---|---|
| `UrbanArea` | `source`, `externalId`, `type` (BARRIO/DISTRITO), `name`, geometría EPSG:4326, fecha de ingesta; clave única por fuente, tipo e identificador. |
| `UrbanAsset` | `source`, `externalId`, `type`, `name`, coordenadas, metadatos permitidos y fecha de ingesta; clave única por fuente e identificador. |
| `WeatherStation` | Código AEMET único, nombre, coordenadas y fecha de actualización. |
| `ExternalObservation` | Estación, métrica, valor, unidad, `observedAt`, `ingestedAt`, calidad si la fuente la facilita; unicidad estación/métrica/instante. |
| `SourceSyncState` | Fuente, último intento, último éxito, versión o huella del recurso, resultado y número de registros válidos/rechazados. |

- **Consecuencias:** F4 es propietario de los datos externos; no comparte tablas, credenciales ni claves foráneas con el monolito. Se validarán SRID, coordenadas e índices espaciales. La importación repetida no debe duplicar registros. El contexto vinculado a una incidencia es una proyección propia del monolito (D-F4-06); no hace falta replicar `Incident` en F4. Si PostGIS no se aprueba, evaluar B manteniendo el contrato externo.
- **Estado:** Aceptada

##### D-F4-04: Planificación de la extracción y frecuencia por fuente

- **Contexto:** las fuentes cambian a ritmos distintos; la actualización debe realizarse automáticamente sin multiplicar peticiones ni sobrescribir datos válidos ante errores.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Un planificador interno con Spring `@Scheduled` y configuración por fuente. | Poco coste operativo en Compose; permite adaptar cada intervalo. | Debe impedir solapamientos y coordinar instancias si escala. |
| B | Orquestador externo de tareas o contenedor ETL independiente. | Control central de trabajos y escalado independiente. | Más infraestructura para un alcance reducido. |

- **Propuesta:** A. Ejecutar una carga inicial en segundo plano si no hay datos y programar la siguiente extracción al finalizar la anterior (`fixedDelay` configurable). Intervalos iniciales propuestos para consultar cambios y vigencias, no garantías de actualización del proveedor:

| Fuente | Intervalo de consulta propuesto | Vigencia operativa desde el último éxito (cartografía/activos) o la observación (AEMET) |
|---|---|---|
| Barrios y distritos | Cada 7 días | Hasta 30 días sin comprobar correctamente el recurso. |
| Paradas EMT y semáforos | Cada 24 horas | Hasta 7 días sin comprobar correctamente el recurso. |
| Observaciones AEMET | Cada hora | Hasta 3 horas desde la observación; después no se presenta como actual. |
| Inventario de estaciones | Cada 7 días | Hasta 30 días sin comprobación correcta. |

- **Consecuencias:** intervalos y vigencias se ajustarán con cuotas y pruebas reales. Usar `ETag`/`Last-Modified` cuando existan o huella del fichero, validar antes de publicar y sustituir cada instantánea de inventario en una transacción; si falla, conservar la última válida. Una comprobación correcta sin cambios actualiza la fecha de comprobación, no la fecha de publicación de origen. Las observaciones se insertan/actualizan por clave natural. Los trabajos no se solapan para una misma fuente; si hay varias réplicas, usar exclusión compartida. Registrar intentos y resultados sin secretos. Acordar la retención del histórico meteorológico con el cliente; para el MVP se propone 30 días en F4, sin borrar las instantáneas de incidencias del monolito por ese motivo.
- **Estado:** Aceptada

##### D-F4-05: API que el microservicio expone al monolito

- **Contexto:** el monolito necesita obtener datos de F4 en el flujo de enriquecimiento, sin compartir BD ni obligar al navegador a contactar con el nuevo servicio.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | REST interno con una consulta acotada por incidencia y ubicación. | Contrato sencillo, respuesta agregada y compatible con D-ARQ-01. | Requiere límites de espera y tratamiento de respuestas parciales. |
| B | Publicar eventos con todos los cambios de fuentes para replicarlos en el monolito. | Consultas locales sin espera de red. | Duplica datos externos, complica sincronización y difumina la titularidad. |

- **Propuesta:** A. `GET /internal/context/incidents/{incidentId}?latitude=...&longitude=...&radiusMeters=100` (ruta propuesta), con UUID del monolito, coordenadas válidas y radio acotado. Devuelve `ExternalContextResponse` con `incidentId`, `district`, `neighborhood`, `address`, `weatherSummary`, `trafficStatus`, `capturedAt`, `observations`, `nearbyAssets`, `availability` y estado/fecha por fuente. Consultar polígonos y activos en la BD local de F4, usar el último dato meteorológico válido no posterior a la consulta y limitar activos a los 50 más próximos, con `truncated` si se supera el límite (valores iniciales a validar). No es un listado masivo; otros listados nuevos seguirán D-RA1-01. El UUID correlaciona la petición, no autentica ni implica que F4 consulte la BD de incidencias.
- **Consecuencias:** validar token técnico de audiencia F4 y permiso de lectura de contexto según D-ARQ-02; propagar `X-Request-ID` (D-RA2-02). F4 no se publica al navegador; el monolito mantiene `GET /api/incidents/{id}/context` y adapta su DTO de forma aditiva. Una consulta válida sin datos devuelve disponibilidad explícita, no `404` de incidencia; `400` para coordenadas/radio inválidos, `401/403` para falta de autorización y `503` si F4 no puede consultar su BD. Definir contrato definitivo en `acuerdo-api.md` tras validar.
- **Estado:** Aceptada

##### D-F4-06: Destino de UrbanContext, ExternalObservation, los adaptadores mock y GECOR

- **Contexto:** el monolito mezcla adquisición de datos externos, captura de contexto y consulta histórica. Hay que separar responsabilidades preservando el contexto ya guardado y la experiencia del frontend.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Trasladar todos los modelos y datos, incluido el contexto por incidencia y GECOR, a F4. | Centraliza cualquier información externa. | Obliga a migrar el histórico y hace depender el detalle de incidencias antiguas de F4. |
| B | Trasladar adquisición y datos canónicos a F4, conservar instantáneas en el monolito y mantener GECOR separado. | Protege la evidencia histórica, mantiene la API existente y reduce migraciones. | Hay una copia acotada del contexto y hay que distinguirla del dato actual. |

- **Propuesta:** B. Mantener `UrbanContext` y sus `ExternalObservation` como instantánea local por UUID; F4 mantiene sus propios modelos normalizados, sin importar entidades del monolito. Sustituir `ExternalContextService` y las consultas locales de `UrbanAssetRepository` por un cliente REST y un mapeo de DTO; conservar los mocks solo en tests/desarrollo explícito, nunca como sustituto silencioso en producción. Añadir a la instantánea procedencia, disponibilidad y activos seleccionados en el momento de captura, evitando recalcular el contexto histórico con datos actuales. Etiquetar las capturas antiguas como legado/simulado o procedencia desconocida según lo que pueda verificarse; no presentarlas como datos reales ni eliminarlas. `OpenDataIncidentService`, el CSV GECOR y `GET /api/opendata/incidents` permanecen en el monolito para el mapa histórico durante esta iteración, sin convertir esos expedientes en reportes operativos. Su traslado/paginación se coordina con RA1 si se amplía el volumen.
- **Consecuencias:** migración aditiva de la instantánea; retirar la carga de activos de ejemplo de producción únicamente después de verificar el cliente real y los datos. No sobrescribir una instantánea histórica con meteorología actual: si falló la captura original, una consulta posterior debe quedar etiquetada como actual y separada de la captura original o no realizarse en el MVP. F3 debe conservar la relación del contexto con la incidencia correspondiente en fusiones y separaciones; no modificar automáticamente contextos históricos.
- **Estado:** Aceptada

##### D-F4-07: Comportamiento ante fallos de las fuentes externas

- **Contexto:** AEMET, Open Data y F4 pueden fallar, responder lentamente o contener registros inválidos; ADR-04 exige que el contexto no bloquee el registro de incidencias.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Fallar el alta si no se puede enriquecer o sustituir con mocks sin indicación. | Menos estados de disponibilidad que gestionar. | Incumple degradación o proporciona información engañosa. |
| B | Conservar el último conjunto válido con fecha y vigencia, devolver contexto parcial y aislar el fallo del alta. | Permite continuar el flujo operativo y conocer la calidad del contexto. | Requiere estados por fuente, límites y verificación de recuperación. |

- **Propuesta:** B. Para cada fuente, indicar `AVAILABLE`, `STALE` o `UNAVAILABLE`: si falla una actualización, usar el último dato válido dentro de la vigencia de D-F4-04 con aviso `STALE`; si supera la vigencia o nunca hubo datos, no devolver valores como actuales. El estado agregado distingue contexto completo, parcial y no disponible. El cliente REST aplica timeout acotado, circuit breaker y aislamiento según D-RA3-01; los reintentos de ingesta son limitados y con backoff para fallos transitorios (respetar `Retry-After` si se facilita). El monolito confirma la transacción de incidencia antes de intentar el enriquecimiento, y guarda la instantánea en una transacción independiente; un fallo de F4 o de la escritura del contexto no revierte la incidencia. No realizar llamadas remotas dentro de una transacción de alta abierta. Si F4 no responde, conservar la incidencia y mostrar contexto no disponible; no devolver datos ficticios. El contexto de otras fuentes sigue accesible si una sola falla.
- **Consecuencias:** exponer salud del proceso y readiness de la BD, y métricas de éxito/error de ingesta, antigüedad por fuente, latencia y respuestas degradadas, coordinadas con RA4. Probar timeout, cuota agotada, JSON/CSV inválido, caída de F4/BD y recuperación; acordar tiempos y umbrales con RA3/RA4 antes de implementar. Los fallos de proveedor no retiran el monolito ni F4 si este puede servir sus datos persistidos.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

| Método y ruta | Servicio | DTO / cambio | Permisos |
|---|---|---|---|
| `GET /internal/context/incidents/{incidentId}` | F4 | `ExternalContextResponse`; parámetros de ubicación y radio, fuentes, observaciones y activos acotados. | Identidad técnica del monolito, permiso de lectura de contexto. |
| `GET /api/incidents/{id}/context` | Monolito | Mantener `UrbanContextResponse` y añadir procedencia, fechas, disponibilidad por fuente y `truncated`. No cambiar campos existentes sin coordinar frontend. | Mantener política actual de lectura y revisar exposición de datos con D-ARQ-02/ADR-12. |
| `GET /api/opendata/incidents` | Monolito | Sin cambio funcional en F4; histórico GECOR separado. | Público, según contrato vigente. |

Los DTO externos no contienen objetos JPA, credenciales ni datos del ciudadano. F4 añade las tablas de D-F4-03 y su propia configuración de conexión; el monolito conserva la instantánea con el UUID original, sin FK entre servicios. El contrato de error y correlación sigue ADR-06 y RA2. `UrbanContextPanel` mostrará explícitamente cuándo un campo no está disponible o procede de una captura antigua.

**Verificación propuesta:** pruebas unitarias de parsers CSV/GeoJSON/JSON y selección espacial (incluidos puntos en límites y fuera de Málaga); pruebas de integración con BD aislada y fixtures de proveedores, segunda ingesta sin duplicados, actualización parcial fallida sin destruir datos válidos y vencimiento de caché; prueba del contrato REST y de autorización técnica; prueba de Compose parando F4 y su BD y comprobando que el alta de una incidencia sigue siendo correcta y no muestra contexto ficticio. Verificar `X-Request-ID`, métricas de antigüedad y latencia conforme a RA2/RA4. Las pruebas todavía no se han ejecutado: forman parte de la implementación posterior a la validación.

#### Cuestiones abiertas

- Confirmar con el cliente si basta con barrios/distritos, paradas EMT, semáforos y meteorología o se requiere callejero/tráfico real adicional; validar cobertura y licencia específica de cada recurso.
- Obtener la clave AEMET y comprobar estaciones, unidades, cuotas y respuestas reales; validar intervalos y vigencia de D-F4-04.
- Acordar motor/extensión espacial y migraciones con arquitectura, retención de observaciones y el contrato de autorización técnica y errores con RA2/RA3.
- Confirmar el tratamiento de instantáneas antiguas, fusiones/separaciones F3 y la permanencia del mapa GECOR en el monolito durante esta iteración.

### 6.6. Microservicio de auditoría y rol AUDITOR (F5)

Responsables: @IvanPDcode. Issue: [#85](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/85).

Enunciado: "Microservicio de auditoría, con base de datos también independiente, que recoja la información sobre todos los estados por los que pasa una incidencia, los cambios realizados, qué usuario los realizó, etc. Deberá incluir un dashboard que permita el análisis de esta información. Implica también la creación de un nuevo rol de usuario en el sistema, los auditores, que tendrá, junto con los administradores, acceso a esta información."

#### Situación actual

- **`StatusChange`** (`com.urbanpulse.entity`, tabla `status_changes` en la BD del monolito, ADR-05): `id`, `incidentId`, `previousStatus`, `newStatus`, `actorId`, `reason` y `changedAt` (`LocalDateTime`, sin zona horaria). Se escribe en tres puntos: `IncidentService.create` (alta en `REPORTED`), `IncidentService.transition` y `AssignmentService.registerStatusChange` (paso a `ASSIGNED`).
- **`actorId` no se rellena en ninguno de esos tres puntos** y no se guarda el rol del actor: hoy no se sabe qué usuario hizo cada cambio, que es justo lo que pide el enunciado.
- **Consulta:** `GET /api/incidents/{id}/status-changes` es pública (`permitAll`), devuelve una lista sin paginar y `StatusChangeResponse` no incluye el actor. La pide `getIncidentStatusChanges` (`IncidentService.js`) y la muestra `Timeline.jsx` en `IncidentDetailPage`.
- **Cambios sin histórico:** actualizaciones y notas de las asignaciones, adjuntos, y altas, roles y desactivación de cuentas.
- **Roles (`Role`):** `CITIZEN`, `OPERATOR`, `TECHNICIAN`, `ADMIN` y `ANALYST`; no existe `AUDITOR`. Las reglas están en `SecurityConfiguration` y en los arrays `CAN_*` de `AuthContext.jsx`. Solo `ADMIN` crea cuentas municipales (ADR-12).
- **Correlación:** `X-Request-ID` solo lo genera `GlobalExceptionHandler` cuando hay un error (un UUID nuevo por respuesta). No existe en las peticiones correctas ni llega a los logs.
- **Observabilidad:** Actuator expone solo `health`; las métricas para Prometheus se activan con el perfil `k6`, y Prometheus y Grafana ya están en `docker-compose.yml` (ADR-13).
- **Infraestructura:** no hay broker de mensajes ni servicio de auditoría.

#### Cambios propuestos

Patrón principal: **CQRS** (*Command Query Responsibility Segregation*). La auditoría es una vista de solo consulta con su propia base de datos (*Database per Service*), construida a partir de los **eventos de dominio** que publica el agregado Incidencia. Separar la escritura (el monolito, dueño de la incidencia) de la lectura (la auditoría) permite que cada lado tenga el modelo que necesita: el monolito sigue optimizado para gestionar incidencias y la auditoría guarda un historial completo e inmutable, preparado para consultas como `findIncidentHistory`, sin cargar la BD operativa.

Flujo propuesto:

1. El monolito cambia la incidencia y, en la misma transacción local, guarda el evento de dominio (por ejemplo, `IncidentStatusChanged`) en una tabla de salida (D-F5-02).
2. Un publicador envía el evento a un tema del broker (publicación/suscripción). El monolito no conoce a la auditoría.
3. El nuevo microservicio de auditoría consume el tema con una **suscripción duradera**, guarda el evento en su BD de solo inserción y actualiza sus proyecciones de consulta (D-F5-03).
4. Auditores y administradores consultan el historial y el dashboard a través de la API paginada del microservicio (D-F5-05 y D-F5-06).

Patrones evaluados:

| Patrón | ¿Se usa? | Motivo |
|---|---|---|
| CQRS | Sí, patrón principal | La auditoría solo lee: su modelo de consulta se construye con eventos de dominio y no comparte tablas con el modelo de escritura del monolito. |
| Base de datos por servicio | Sí | El enunciado exige una BD independiente; además, ningún otro servicio depende del esquema de la auditoría ni la carga con sus consultas. |
| Eventos de dominio | Sí | El agregado Incidencia publica lo que le ocurre y la auditoría es un suscriptor más, sin que el monolito sepa quién escucha. |
| Paso de mensajes pub/sub con suscripción duradera | Sí | El monolito no espera a la auditoría para responder (sin acoplamiento temporal). Si la auditoría cae, el broker guarda los mensajes y los entrega al volver. |
| API de comprobación de estado, agregación de logs y trazas distribuidas | Sí | Saber si el consumidor está vivo y seguir cada cambio desde la petición hasta el registro de auditoría. |
| Token de acceso | Sí, pendiente de D-ARQ-02 | El microservicio comprueba la identidad y el rol sin compartir la sesión del monolito. |
| Saga | No | No hay una operación de negocio que actualice varios servicios ni nada que compensar: la auditoría solo registra lo que ya ha ocurrido y nunca rechaza un cambio. |
| Apertura de circuitos (*circuit breaker*) | No | El monolito no llama a la auditoría por REST; no hay llamada síncrona que cortar. |
| API Gateway y composición de APIs | No en F5 | El acceso del frontend a los servicios es una decisión transversal (D-ARQ-03), y el dashboard solo necesita datos del propio microservicio. |

Observabilidad del microservicio (se coordina con D-RA2-02 y D-RA4-01):

- **Comprobación de estado:** `GET /actuator/health` con el estado de la BD y del broker.
- **Métricas con Micrometer, Prometheus y Grafana:** eventos consumidos por tipo, duplicados descartados, mensajes pendientes en la cola, mensajes en la cola de cartas muertas y retardo entre `occurredAt` y el momento en que se guarda el evento.
- **Logs estructurados en JSON** con `eventId`, `incidentId` y `correlationId`.
- **Correlación (trazas distribuidas):** el monolito copia el `X-Request-ID` de la petición en el campo `correlationId` del evento y el consumidor lo pone en el MDC de sus logs. Así una petición se sigue desde la API hasta el registro de auditoría. Requiere que `X-Request-ID` exista en todas las peticiones y no solo en los errores (D-RA2-02).

#### Decisiones

##### D-F5-01: Catálogo y esquema de los eventos de auditoría

- **Contexto:** La auditoría solo sabe lo que el monolito le cuenta. El formato del evento es un contrato entre servicios: cambiarlo después obliga a migrar productores, consumidores y datos ya guardados. El enunciado pide todos los estados, los cambios y el usuario que los hizo, y RA2 pide seguir la incidencia por su UUID entre servicios.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Eventos de dominio específicos por tipo, con un sobre común | Expresan la intención del cambio; el consumidor no tiene que interpretar diferencias entre filas; se versionan por tipo. | Hay que publicar el evento en cada punto del código que modifica el agregado. |
| B | Evento genérico `EntityChanged` con las columnas modificadas (captura de cambios de la BD) | No hay que tocar la lógica de negocio. | Acopla la auditoría al esquema de tablas del monolito; se pierden el motivo y la intención; necesita infraestructura adicional. |
| C | Usar los logs de la aplicación como registro de auditoría | Sin desarrollo adicional. | Los logs sirven para operar y se rotan; no garantizan integridad ni completitud y no permiten consultas por incidencia o por usuario. |

- **Propuesta:** A. Todos los eventos comparten este sobre en JSON:

```json
{
  "eventId": "8b6f0c1e-4d2a-4c5e-9f1a-2b3c4d5e6f70",
  "eventType": "IncidentStatusChanged",
  "schemaVersion": 1,
  "occurredAt": "2026-11-29T10:15:30Z",
  "incidentId": "3f2a9d4c-7b1e-4a8f-9c6d-1e2f3a4b5c6d",
  "actor": { "actorId": "c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f", "role": "OPERATOR" },
  "correlationId": "5e7a1b2c-3d4e-4f5a-8b6c-7d8e9f0a1b2c",
  "payload": {
    "previousStatus": "VALIDATED",
    "newStatus": "ASSIGNED",
    "reason": "Asignada a la brigada de alumbrado"
  }
}
```

Catálogo inicial:

| Evento | Cuándo se publica | `payload` |
|---|---|---|
| `IncidentReported` | Alta de la incidencia (`IncidentService.create`) | Categoría, coordenadas y estado inicial `REPORTED` |
| `IncidentStatusChanged` | Cualquier transición (`IncidentService.transition` y `AssignmentService`) | `previousStatus`, `newStatus` y `reason` |
| `AssignmentCreated` y `AssignmentUpdated` | Alta o cambio de una asignación | `assignmentId` y los campos antes y después (estado, equipo y notas) |
| `AttachmentAdded` | Subida de una evidencia | `attachmentId`, tipo MIME y tamaño, no el fichero |
| Fusión y separación de incidencias | Los define F3 en D-F3-04 | Mismo sobre |
| `UserAccountCreated`, `UserRoleChanged` y `UserAccountDeactivated` | Gestión de cuentas por `ADMIN` | `userId` y el rol antes y después; nunca la contraseña ni su hash |

Reglas del sobre:

- `incidentId` es el UUID de la incidencia (D-RA2-01). Los eventos de cuentas llevan `userId` en su lugar. `eventId` es un UUID propio del evento y sirve para descartar duplicados.
- `occurredAt` va en UTC (`Instant`, ISO-8601), no en `LocalDateTime` como `StatusChange.changedAt`.
- `actor` lleva solo el UUID y el rol del usuario autenticado, no su nombre ni su email (7.6).
- Versionado: `schemaVersion` por tipo de evento. Añadir campos no cambia la versión y el consumidor ignora los que no conoce. Un cambio incompatible crea una versión nueva y el consumidor admite las dos durante la transición. El contrato se comprueba con pruebas de contrato dirigidas por el consumidor, para detectar en CI cualquier cambio del monolito que rompa a la auditoría.

- **Consecuencias:** Hay que publicar el evento en cada punto que modifica una incidencia, una asignación, un adjunto o una cuenta, y obtener el actor y su rol del usuario autenticado. El catálogo queda abierto a los eventos de F3.
- **Estado:** Aceptada

##### D-F5-02: Envío de eventos sin pérdidas

- **Contexto:** El enunciado pide que la auditoría recoja *todos* los estados, y RA3, que la caída de un componente no bloquee el resto. Con llamadas REST síncronas, la disponibilidad de "cambiar el estado" sería el producto de la del monolito y la de la auditoría, y cada servicio tendría que esperar al otro (acoplamiento temporal). Hay que cubrir dos fallos: que caiga la auditoría y que caiga el broker justo después de guardar el cambio y antes de publicar el evento.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | REST síncrono del monolito a la auditoría en cada cambio | Sencillo y conocido. | Si la auditoría cae, o se bloquea el cambio de estado o se pierde el evento. Obliga a añadir apertura de circuitos y reintentos, y el monolito sigue conociendo a la auditoría. |
| B | REST asíncrono con reintentos desde una cola en memoria del monolito | No hace esperar al usuario. | Los eventos en memoria se pierden si el monolito se reinicia, y el monolito sigue acoplado a la auditoría. |
| C | Pub/sub con suscripción duradera, publicando directamente después del commit | El monolito no conoce a sus suscriptores y el broker guarda los mensajes mientras la auditoría no está. | Si el broker no responde después del commit, el evento se pierde: son dos escrituras sin atomicidad. |
| D | Pub/sub con suscripción duradera, publicando desde una tabla de salida en la BD del monolito | Las ventajas de C, y además la tabla de salida cubre la caída del broker. | Un broker y un publicador más que operar; consistencia eventual, porque la auditoría va unos segundos por detrás. |

- **Propuesta:** D. Se descartan A y B porque acoplan el monolito a la auditoría, y C porque un fallo del broker justo después del commit haría perder el evento.
  - **Tabla de salida** (*transactional outbox*, tabla `outbox_events` en la BD del monolito): el evento se guarda en la misma transacción local que el cambio de la incidencia, de modo que se guardan los dos o ninguno. Un publicador lee los pendientes en orden de inserción, los publica y los marca como enviados; si el broker no responde, reintenta con espera creciente. Complementa a la suscripción duradera: esta cubre la caída de la auditoría, y la tabla de salida, la caída del broker justo después del commit. Así se cumple el requisito de resiliencia del enunciado: que un componente no esté disponible no bloquea el flujo de incidencias ni hace perder eventos.
  - **Broker:** temas `urbanpulse.incident-events` y `urbanpulse.user-events`. La auditoría tiene una suscripción duradera a cada uno, con mensajes persistentes y confirmación manual después de guardar el evento en su BD. La tecnología la fija D-ARQ-01; se propone RabbitMQ, donde la suscripción duradera es una cola durable enlazada al tema.
  - **Entrega al menos una vez e idempotencia:** el broker puede entregar un mensaje dos veces. La auditoría lo detecta por `eventId` (clave única) y lo descarta.
  - **Orden:** el publicador envía en orden de inserción y las consultas ordenan por `occurredAt`, así que un mensaje reentregado no desordena el historial.
  - **Mensajes que fallan siempre** (por ejemplo, con una versión de esquema desconocida): tras varios reintentos pasan a una cola de cartas muertas, con métrica y alerta, para no bloquear la cola principal.

  Comportamiento en dos escenarios que justifican la propuesta:
  - *¿Qué pasa si cae temporalmente el servicio de auditoría?* El monolito sigue cambiando incidencias sin enterarse. Los eventos se acumulan en la cola durable (o en `outbox_events`, si el que cae es el broker) y se entregan cuando la auditoría vuelve, sin perder ninguno. Mientras tanto, el dashboard de auditoría avisa de que no está disponible y el resto de la aplicación funciona con normalidad.
  - *¿Qué hay que hacer para añadir un servicio de estadísticas?* Nada en el monolito ni en la auditoría: el nuevo servicio crea su propia suscripción duradera a los mismos temas y construye su propia vista.
- **Consecuencias:** El despliegue local incorpora un broker y el monolito, una tabla `outbox_events` y un publicador (D-ARQ-05); los eventos ya publicados se purgan periódicamente. Se acepta la consistencia eventual, porque un registro histórico puede ir unos segundos por detrás. Si hace falta más capacidad, varias instancias de la auditoría consumen de la misma cola (pub/sub combinado con una cola punto a punto que reparte los mensajes entre ellas).
- **Estado:** Aceptada

##### D-F5-03: Base de datos de solo inserción

- **Contexto:** El enunciado exige una base de datos independiente. Un registro de auditoría solo tiene valor si nadie puede alterar lo registrado, y el dashboard necesita consultas por incidencia, por usuario y por periodo sin cargar el monolito. En términos de CQRS, es la base de datos de consulta construida con los eventos de dominio.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Esquema `audit` dentro de la BD PostgreSQL del monolito | No añade contenedores. | Incumple la BD independiente del enunciado y el principio de una BD privada por servicio; una caída o un pico de carga en una afecta a la otra. |
| B | PostgreSQL propio del microservicio, con una tabla de eventos de solo inserción y proyecciones de consulta | Misma tecnología que el resto (ADR-03); JSONB para el `payload`; índices y funciones de ventana para el dashboard. | Un contenedor más que operar. |
| C | Almacén de documentos o motor de búsqueda (MongoDB, Elasticsearch) | Esquema flexible y búsqueda de texto. | Tecnología nueva para el equipo; no aporta nada que PostgreSQL no cubra con este volumen. |

- **Propuesta:** B, con una base de datos `urbanpulse_audit` en su propio contenedor.
  - **Tabla `audit_events`** (registro inmutable): `event_id` (UUID, único), `event_type`, `schema_version`, `incident_id`, `actor_id`, `actor_role`, `occurred_at`, `received_at`, `correlation_id` y `payload` (JSONB). Índices por `(incident_id, occurred_at)`, `(actor_id, occurred_at)` y `(event_type, occurred_at)`.
  - **Proyecciones de consulta**, actualizadas al consumir cada evento: `incident_status_history` guarda una fila por cada estado de cada incidencia, con su entrada, su salida y su duración, para calcular los tiempos entre estados sin recorrer todo el registro. Si una proyección se corrompe, se reconstruye reprocesando `audit_events`.
  - **Protección frente a modificaciones:** el usuario de BD del microservicio solo tiene `INSERT` y `SELECT` sobre `audit_events` (sin `UPDATE` ni `DELETE`) y la API no ofrece operaciones de escritura. Las proyecciones sí admiten `UPDATE`, porque son datos derivados.
  - **Retención:** se conservan los eventos mientras exista la incidencia más el plazo que fije el cliente (cuestión abierta).
- **Consecuencias:** El microservicio es el único dueño de esta BD (7.3) y ningún otro servicio la consulta. El esquema se gestiona según D-ARQ-04. ADR-03 sigue vigente, ampliado a varias instancias de PostgreSQL.
- **Estado:** Aceptada

##### D-F5-04: Relación con StatusChange

- **Contexto:** `StatusChange` ya guarda el historial de estados en el monolito y alimenta la línea temporal pública de la ficha de incidencia. Hay que decidir si convive con la auditoría o la auditoría lo sustituye.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Mantener `StatusChange` en el monolito y publicar además el evento | La ficha de incidencia no depende de la auditoría; cambio mínimo en el monolito. | Los estados quedan en dos sitios, aunque con propósitos distintos. |
| B | Eliminar `StatusChange` y que `Timeline.jsx` lea de la auditoría | Un único registro de estados. | La ficha pública pasa a depender de un servicio restringido a `AUDITOR` y `ADMIN`; si la auditoría cae, la ficha pierde su historial; mezcla datos públicos con datos de auditoría. |
| C | Usar `status_changes` como tabla de salida de los eventos | No hay tabla nueva. | Solo cubre los cambios de estado, no asignaciones, adjuntos ni cuentas; mezcla el modelo de dominio con el transporte de eventos. |

- **Propuesta:** A. `StatusChange` sigue siendo el historial propio del agregado Incidencia, con la vista pública que ya existe, y la auditoría es una vista CQRS más completa y restringida, construida con eventos. Cambios en el monolito:
  - Rellenar `actorId` con el usuario autenticado en `IncidentService.create`, `IncidentService.transition` y `AssignmentService.registerStatusChange`.
  - Guardar el evento `IncidentStatusChanged` en `outbox_events` en la misma transacción que el `StatusChange`.
  - `GET /api/incidents/{id}/status-changes` sigue siendo público y sin actor, para no exponer quién hizo cada cambio (7.6). No se pagina porque devuelve pocos registros de una sola incidencia; no es una lectura masiva.
  - Historial previo: una tarea única del propio monolito vuelca los `StatusChange` existentes en `outbox_events` como eventos `IncidentStatusChanged` sin actor, para que la auditoría no tenga que leer la BD del monolito (cuestión abierta).
- **Consecuencias:** ADR-05 sigue vigente y el ADR de auditoría lo cita. El estado de la incidencia queda en dos almacenes con propósitos distintos; la fuente de verdad del estado actual es el monolito.
- **Estado:** Aceptada

##### D-F5-05: Rol AUDITOR y autorización en el microservicio

- **Contexto:** El enunciado pide un rol nuevo, el de auditor, que junto con el de administrador acceda a la información de auditoría. El microservicio no comparte la sesión HTTP del monolito (hoy la autenticación es por cookie de sesión de Spring Security), así que necesita otra forma de saber quién llama y con qué rol.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Rol `AUDITOR` nuevo; el microservicio valida un token de acceso emitido por el monolito que incluye el rol | Cumple el enunciado; el microservicio no depende del monolito en cada petición; el mismo mecanismo sirve para F4. | Hay que emitir y firmar tokens y distribuir la clave de verificación; depende de D-ARQ-02. |
| B | Rol `AUDITOR` nuevo; el monolito hace de intermediario y reenvía las consultas a la auditoría | El microservicio no gestiona identidad. | El monolito vuelve a conocer a la auditoría y, si cae, no hay dashboard; convierte el monolito en una pasarela (D-ARQ-03). |
| C | Reutilizar `ANALYST` o `ADMIN` con un permiso adicional | No añade un rol. | Incumple el enunciado; mezcla la analítica territorial con la auditoría y rompe la separación de funciones. |

- **Propuesta:** A, condicionada a D-ARQ-02.
  - `Role.AUDITOR` en el monolito. Solo `ADMIN` crea cuentas `AUDITOR` con `POST /api/admin/users` (ADR-12); el registro público sigue creando solo `CITIZEN`.
  - `AUDITOR` es un rol de solo lectura: no crea, valida, asigna ni cierra incidencias. En el monolito ve lo mismo que un usuario anónimo, más el acceso al dashboard de auditoría.
  - En el microservicio, `/api/audit/**` exige `AUDITOR` o `ADMIN`; `/actuator/health` es público y el resto de Actuator queda para `ADMIN`, como en el monolito (ADR-13).
  - Los cambios de rol generan un evento `UserRoleChanged`, así que también queda registrado quién concedió permisos de auditoría a quién.
- **Consecuencias:** ADR-12 pasa de cinco a seis roles (se sustituye o se complementa, según se acuerde en #83). En la implementación hay que actualizar `Role`, `SecurityConfiguration`, `AuthContext.jsx` y la tabla de permisos de `acuerdo-api.md`.
- **Estado:** Aceptada

##### D-F5-06: Dashboard de auditoría

- **Contexto:** El enunciado pide un dashboard que permita analizar la información de auditoría. RA1 exige paginación en las lecturas masivas, y el registro de auditoría crece sin límite.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Página nueva en la SPA React que consume la API paginada del microservicio | Misma interfaz, sesión y estilo que el resto; control por rol en `AuthContext`; filtros propios del negocio. | Hay que desarrollar las vistas y los gráficos. |
| B | Dashboard de Grafana conectado directamente a la BD de auditoría | Gráficos sin programar. | Usuarios y roles aparte de la aplicación; acceso directo a la BD saltándose la API; Grafana queda para la observabilidad técnica (D-RA4-01). |
| C | Frontend independiente para el microservicio | Despliegue separado. | Otra aplicación y otro inicio de sesión; duplica el sistema de diseño. |

- **Propuesta:** A.
  - **Indicadores:** eventos por tipo y por día, actividad por usuario y por rol, tiempo medio y percentil 90 en cada estado (por ejemplo, de `REPORTED` a `VALIDATED`), incidencias reabiertas y rechazos con su motivo.
  - **Vistas:** historial completo de una incidencia (`findIncidentHistory`) con actor, rol y valores antes y después de cada cambio; listado de eventos filtrable por tipo, actor, rol, incidencia y rango de fechas.
  - **Paginación:** los listados usan el formato común de D-RA1-01, ordenados por `occurredAt` descendente. Los indicadores se calculan en el microservicio sobre las proyecciones y devuelven agregados, no listas.
  - **Degradación:** si la auditoría no responde, la página muestra un aviso y el resto de la aplicación sigue funcionando (D-RA3-02).
- **Consecuencias:** El frontend gana una página y un servicio (`AuditService.js`) que llama a la API de auditoría por la ruta que fije D-ARQ-03. La entrada del menú solo se muestra a `AUDITOR` y `ADMIN`.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

**Microservicio de auditoría (nuevo):**

| Método y ruta | Descripción | Permisos | Paginado |
|---|---|---|---|
| `GET /api/audit/incidents/{incidentId}/history` | Historial completo de una incidencia (`findIncidentHistory`) | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/events` | Eventos filtrados por `type`, `actorId`, `role`, `incidentId`, `from` y `to` | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/stats/summary` | Indicadores del dashboard para un rango de fechas | `AUDITOR`, `ADMIN` | No (agregados) |
| `GET /api/audit/stats/status-durations` | Tiempo medio y percentil 90 por estado y categoría | `AUDITOR`, `ADMIN` | No (agregados) |
| `GET /actuator/health` | Estado del servicio, de su BD y del broker | Público | No |

- **DTOs:** `AuditEventResponse`, `AuditSummaryResponse`, `StatusDurationResponse` y la página común de D-RA1-01. Errores con `ApiError` y `X-Request-ID`, como en el monolito.
- **Datos:** BD `urbanpulse_audit` con `audit_events` e `incident_status_history` (D-F5-03).

**Eventos (contrato entre servicios):** temas `urbanpulse.incident-events` y `urbanpulse.user-events` con el sobre de D-F5-01; colas durables de la auditoría para cada tema, cada una con su cola de cartas muertas.

**Monolito:**

- `Role.AUDITOR`, reglas en `SecurityConfiguration`, visibilidad en `AuthContext.jsx` y tabla de permisos de `acuerdo-api.md`.
- `StatusChange.actorId` relleno en los tres puntos donde se escribe.
- Tabla `outbox_events` y publicador de eventos.
- Filtro que genera o propaga `X-Request-ID` en todas las peticiones y lo copia en `correlationId` (D-RA2-02).
- Sin cambios en `GET /api/incidents/{id}/status-changes`.

**Frontend:** página de auditoría, `AuditService.js` y entrada de menú para `AUDITOR` y `ADMIN`.

#### Cuestiones abiertas

- Plazo de retención de los eventos de auditoría y si deben anonimizarse pasado un tiempo (cliente).
- ¿Debe el auditor ver el nombre y el email de quien hizo cada cambio, o basta con su UUID y su rol? Mostrarlos obliga a consultar al monolito o a incluirlos en el evento (7.6).
- ¿Hay que auditar también las consultas de los auditores (quién consultó qué)?
- ¿Se importa a la auditoría el historial de `StatusChange` existente, sabiendo que no tiene actor?
- Tecnología del broker (D-ARQ-01) y mecanismo del token de acceso (D-ARQ-02).
- Eventos de fusión y separación de incidencias, pendientes de D-F3-04.

### 6.7. Paginación de los servicios REST de lectura masiva (RA1)

Responsables: @JavierSantiburcio. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "Todos los servicios REST de lectura masiva deben tener paginación."

#### Situación actual

Solo `GET /api/incidents` está paginado (`page` base 0, `size` de 1 a 100 y `sort`), con formato de página Spring. Notificaciones, asignaciones, metadatos de adjuntos y GECOR devuelven colecciones sin página. F1 propone mapa por bbox con truncamiento; F3/F5 añaden listados que deben coordinarse con el contrato común.

#### Cambios propuestos

Inventariar las lecturas potencialmente masivas del monolito y F3/F5; paginar listados con parámetros y límites comunes. Mantener como excepciones explícitas las consultas naturalmente acotadas (mapa por bbox), agregados y el historial de cambios de estado que F5 considera pequeño. No cambiar endpoints de detalle ni acciones de escritura.

#### Decisiones

##### D-RA1-01: Formato común de paginación y endpoints afectados

- **Contexto:** distintos formatos y listados sin límite fragmentan clientes y pueden devolver respuestas grandes. `GET /api/incidents` ya utiliza el formato de página Spring; F1 define explícitamente que el mapa es una consulta por bbox con truncamiento, no un listado paginado.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Conservar el formato Spring actual y extender `page`, `size` y ordenación a los listados grandes. | Compatible con el endpoint existente y con Spring Data. | Su serialización puede acoplar consumidores a Spring; hay que fijar topes y orden estable. |
| B | Introducir un sobre de página propio o paginación por cursor para todos los listados. | Contrato independiente del framework y cursor eficiente en conjuntos cambiantes. | Cambio incompatible en el endpoint existente y más complejidad; no se justifica sin medir. |

- **Propuesta:** A, con `page` (base 0, por defecto 0), `size` (por defecto 20, máximo 100) y orden estable, manteniendo el formato de página vigente. Paginan listados masivos de reportes F3 y eventos/historial de auditoría F5; confirmar los DTOs con sus responsables.
- **Consecuencias:** se acotan respuestas y se preserva el contrato de `GET /api/incidents`. Clientes de colecciones completas deberán iterar páginas. El mapa de F1 sigue usando bbox y `truncated`; no se pagina `GET /api/incidents/{id}/status-changes` mientras el volumen permanezca pequeño según F5, ni los agregados/contadores.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

- Ya paginado: `GET /api/incidents`.
- Listados del monolito sin página en el contrato actual: `GET /api/opendata/incidents`, `GET /api/incidents/{id}/assignments`, `GET /api/incidents/{id}/attachments` y `GET /api/notifications/user/{userId}`. Confirmar volumen y si cada recurso por incidencia tiene un límite natural; paginar si puede crecer sin cota. El contador de notificaciones no se pagina.
- F3: `GET /api/incidents/{id}/reports` y `GET /api/users/me/reports`; F5: `GET /api/audit/events` y `GET /api/audit/incidents/{incidentId}/history`. Usar los mismos parámetros/límites que el contrato acordado.
- F4: consultas de contexto asociadas a una incidencia son de respuesta acotada; cualquier endpoint nuevo que devuelva colecciones masivas debe paginarse.
- No paginar `GET /api/incidents/map` (bbox y `truncated` de F1), endpoints de agregados/estadísticas ni el historial público de `StatusChange` mientras siga acotado según F5.

#### Cuestiones abiertas

- Confirmar cardinalidad de asignaciones/adjuntos por incidencia y compatibilidad del formato de página con los consumidores de F3/F5.

### 6.8. UUID y trazabilidad entre servicios (RA2)

Responsables: @JavierSantiburcio. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "La incidencia tendrá un UUID que permita su trazabilidad entre los diferentes microservicios."

#### Situación actual

Las entidades usan UUID (ADR-10), pero `X-Request-ID` solo se añade a respuestas de error y no existe correlación uniforme en respuestas correctas ni logs. F5 propone incluir `incidentId` y `correlationId` en sus eventos; todavía no hay propagación entre servicios.

#### Cambios propuestos

Conservar el UUID de `Incident` como identificador opaco compartido y separarlo del UUID del evento y del identificador de petición. Añadir correlación de extremo a extremo en respuestas, llamadas internas, eventos y logs; la autorización se valida aparte en cada recurso.

#### Decisiones

##### D-RA2-01: UUID de la incidencia como clave entre servicios

- **Contexto:** F4 y F5 deben referirse a la misma incidencia sin compartir una base ni crear claves foráneas entre servicios. El UUID existente ofrece identidad estable; cambiarlo o traducir IDs añade acoplamiento.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Propagar el UUID de `Incident` (`incidentId`) como referencia en todos los servicios. | Identidad estable sin acoplar bases de datos; compatible con ADR-10 y con eventos F5. | No puede usarse como permiso; cada API debe autorizar la acción. |
| B | Asignar IDs locales distintos y mantener tablas de traducción. | Aísla identificadores locales. | Complica búsquedas, auditoría y conciliación; se pierde trazabilidad directa. |

- **Propuesta:** A. El monolito asigna el UUID de la incidencia y lo propaga como `incidentId` en APIs/eventos; `eventId` identifica cada evento y `X-Request-ID`/`correlationId` identifica una petición o flujo.
- **Consecuencias:** no hay FK entre almacenes y se puede correlacionar una incidencia sin copiar su agregado. Conocer un UUID no concede acceso: conservar comprobaciones RBAC, propiedad y alcance en todos los servicios.
- **Estado:** Aceptada

##### D-RA2-02: Identificador de correlación en respuestas y logs

- **Contexto:** el ID actual solo aparece en errores; no permite seguir una llamada distribuida exitosa. El contrato común debe cubrir 2xx, errores, llamadas internas, eventos y logs sin confundir identidad de petición con la de la incidencia.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Generar un identificador distinto en cada servicio y correlacionar por timestamps. | No requiere propagar cabeceras. | No reconstruye una petición distribuida de forma fiable. |
| B | Propagar `X-Request-ID`/`correlationId` desde la entrada, devolverlo siempre y añadirlo a llamadas, eventos y MDC. | Una referencia de extremo a extremo para éxito, error y logs. | Requiere filtros/interceptores consistentes y límites para IDs aportados por clientes. |

- **Propuesta:** B. Aceptar un ID entrante solo si cumple el formato acordado; si falta o no es válido, generar un UUID nuevo. Devolverlo en `X-Request-ID` en todas las respuestas y propagar el mismo valor como `correlationId`; en errores, `ApiError.requestId` coincide con la cabecera.
- **Consecuencias:** el ID ayuda a soporte sin incluir payloads sensibles en logs. Validar formato/longitud; no usarlo como identidad ni como etiqueta de métrica de alta cardinalidad. Coordinar con RA4 formato de logs y con F5 el campo de evento.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

- Añadir `X-Request-ID` a respuestas 2xx y conservarlo en errores; `ApiError.requestId` refleja el mismo valor.
- Propagar correlación en HTTP interno, sobre de eventos y MDC; distinguir `incidentId`, `eventId` y `correlationId` en los DTOs.
- No cambiar UUIDs existentes ni relajar RBAC/validación de propiedad.

#### Cuestiones abiertas

- Acordar con F5 el nombre del campo del sobre y con RA4 el formato de logs. Confirmar si el contrato aceptará IDs aportados por clientes.

### 6.9. Fiabilidad y resiliencia (RA3)

Responsables: @JavierSantiburcio. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "Deberán diseñarse estrategias de fiabilidad y resiliencia de la aplicación, por ejemplo, qué pasa si alguno de los componentes (servicios externos, microservicios, etc.) no están disponibles durante la ejecución de la aplicación."

#### Situación actual

Los adaptadores mock aíslan fallos de fuentes externas con `try-catch` y fallback (ADR-04). No hay estrategia común de timeout, reintento ni circuit breaker. F4 propone contexto externo y F5 auditoría asíncrona; Cloudinary, AEMET y Open Data también son dependencias externas. La UI aún no define un contrato transversal para mostrar degradación.

#### Cambios propuestos

Definir fallos por dependencia para que enriquecimiento y auditoría no sean requisitos de disponibilidad del registro de incidencias. Usar límites temporales, reintentos acotados solo para operaciones seguras, aislamiento de llamadas y fallback/caché cuando el dominio permita datos obsoletos. No fijar SLOs ni umbrales sin medición y validación de RA4.

#### Decisiones

##### D-RA3-01: Patrones de resiliencia por componente

- **Contexto:** un fallo remoto puede bloquear hilos, duplicar operaciones o impedir una escritura central. Las políticas deben ajustarse a idempotencia y criticidad; F5 propone outbox para persistir la publicación de eventos.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Capturar errores y aplicar un fallback genérico sin límites ni clasificación común. | Fácil de añadir a corto plazo. | Puede ocultar fallos, duplicar escrituras o mantener carga bloqueada indefinidamente. |
| B | Timeout explícito; reintentos acotados con backoff solo para fallos transitorios e idempotentes; circuit breaker y bulkhead para aislar dependencias remotas, fallback específico y outbox para eventos. | Limita propagación de fallos y conserva las operaciones centrales. | Añade estado/configuración; exige clasificar errores e instrumentar recuperación. |

- **Propuesta:** B, coordinada por flujo: una caída de Cloudinary no debe afirmar que el adjunto se guardó; AEMET/Open Data/contexto pueden quedar no disponibles y usar último dato válido solo si F4 implementa caché y muestra su antigüedad; una caída de auditoría/broker no revierte la incidencia y el outbox conserva eventos; una caída de la base principal no debe producir escrituras confirmadas ficticias. Evaluar Resilience4j (timeouts, reintentos, circuit breaker y bulkhead), sin fijar librería ni valores hasta probar.
- **Consecuencias:** los datos cacheados pueden quedar obsoletos; no reintentar operaciones no idempotentes sin protección contra duplicados. Definir límites y recuperación del outbox con F5. Coordinar métricas/alertas con RA4; no inventar timeouts ni SLOs.
- **Estado:** Aceptada

##### D-RA3-02: Health checks, readiness y degradación visible en la interfaz

- **Contexto:** Compose/orquestación necesita distinguir proceso vivo de instancia capaz de servir. El usuario debe saber qué función está degradada sin interpretar una respuesta parcial como éxito completo.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Un health check agregado marca todo el sistema no disponible ante cualquier dependencia caída. | Fácil de interpretar. | Una dependencia opcional puede retirar el servicio principal y se oculta qué componente falló. |
| B | Liveness local y readiness por servicio; dependencias críticas diferenciadas de opcionales, con degradación visible por función. | Reinicios/enrutamiento más precisos; conserva funciones independientes. | Hay que definir salud y estado de degradación para cada servicio. |

- **Propuesta:** B. Liveness comprueba el proceso, no servicios opcionales. Readiness comprueba dependencias necesarias de cada servicio; F4 no disponible no retira el monolito, y F5 no disponible debe mostrar demora de auditoría sin ocultar el resultado del negocio. La UI indica el fallo por función y distingue ausencia de contexto de respuesta completa.
- **Consecuencias:** Compose/orquestación requiere probes coherentes y el frontend debe mostrar degradación sin inventar datos. Acordar criterios, estados HTTP y avisos con F4/F5 y RA4; no fijar umbrales aquí.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

- Definir contratos de degradación para consultas de contexto/auditoría; no devolver éxito falso si falla una escritura en PostgreSQL.
- Añadir health/readiness por servicio. Las operaciones de outbox y reintentos deben ser idempotentes.
- En frontend, indicar que contexto/auditoría está no disponible o desactualizado sin bloquear funciones independientes.

#### Cuestiones abiertas

- F4 define caducidad/presentación de caché; F5, límites y recuperación del outbox; F2, tratamiento de subidas fallidas a Cloudinary.
- Acordar política de timeouts, reintentos, bulkheads y circuit breaker mediante pruebas; coordinar señales y alertas con RA4.

### 6.10. Observabilidad (RA4)

Responsables: @MarioMerZap. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "Entorno de observabilidad de la aplicación que combine k6, Micrometer, logs estructurados, Prometheus, Grafana, etc. para poder evaluar los atributos de calidad."

#### Situación actual

El backend ya incluye Spring Boot Actuator y Micrometer Prometheus. ADR-13 restringe por defecto Actuator a `health`; la exposición anónima de `/actuator/prometheus` solo se activa mediante el perfil `k6`. Prometheus y Grafana están disponibles localmente bajo el perfil Compose `observability`, enlazados a loopback. Hay escenarios k6 y un dashboard provisionado que miden latencia HTTP, JVM, hilos y HikariCP; `docs/resultados-k6.md` registra entorno, repeticiones y límites observados. `X-Request-ID` se usa en respuestas de error, pero falta estandarizarlo y los logs estructurados entre todos los componentes. Los nuevos microservicios también deben instrumentarse con la misma convención.

#### Cambios propuestos

Conservar la pila de ADR-13 y extenderla a cada servicio: métricas HTTP/JVM, conexiones de BD, health/readiness y métricas de consumidor/eventos donde aplique; logs JSON con timestamp UTC, nivel, servicio, entorno, `X-Request-ID` y UUID de incidencia cuando exista. Propagar el identificador entre llamadas y mensajes (coordinar D-RA2-02 y D-F5-01). Usar etiquetas acotadas (método, plantilla de ruta, estado), nunca URLs con IDs arbitrarios, usuarios/email, tokens o texto de reporte. Añadir paneles por servicio y alertas locales basadas en §4.1. k6 comprobará lecturas, escrituras y flujos relevantes con resultados repetidos y configuración conservada. Prometheus/Grafana seguirán siendo locales hasta definir observabilidad de despliegue real; el perfil `k6` no se activará en entornos accesibles desde Internet.

#### Decisiones

##### D-RA4-01: Pila de observabilidad: métricas, logs estructurados y dashboards

- **Contexto:** Hay que observar el monolito y dos servicios distribuidos, seguir peticiones/eventos y evitar que un endpoint de administración abierto publique detalles internos.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Extender Actuator/Micrometer + Prometheus/Grafana local y añadir logs JSON correlacionados | Reutiliza ADR-13 y el stack provisionado; métricas y gráficas comparables | Configurar cada servicio, controlar cardinalidad y administrar retención |
| B | Sustituir por plataforma gestionada y agente de logs centralizados | Retención y operación centralizadas | Coste, credenciales, dependencia y configuración cloud fuera de alcance actual |

- **Propuesta:** A para desarrollo, pruebas e integración local. En cada servicio solo health no sensible por defecto; métricas detalladas por rol/canal de gestión. El perfil anónimo `k6` solo local y enlazado a loopback. Logs JSON a stdout para que Docker los recoja.
- **Consecuencias:** Extender configuración, dashboards y operación; establecer redacción de datos sensibles y límites de cardinalidad. ADR-13 continúa vigente y se amplía, no se sustituye, mientras no cambie el modelo de seguridad. En producción se debe decidir un canal de scraping autenticado/privado.
- **Estado:** Aceptada

##### D-RA4-02: Atributos de calidad, SLOs y escenarios k6

- **Contexto:** Las mediciones actuales muestran capacidad distinta según carga y consulta; una cifra sin entorno reproducible induce a error. Los nuevos servicios y flujos asíncronos requieren métricas propias.
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | Conservar SLO medido y escenarios k6 reproducibles; publicar entorno, carga, repeticiones y percentiles | Comparable con la línea base y evidencia cuantitativa | Requiere mantener escenarios/datos; depende del hardware |
| B | Fijar objetivo nominal independiente del entorno y medir una sola pasada | Fácil de comunicar y ejecutar | No es reproducible ni respaldado por las mediciones; oculta variabilidad |

- **Propuesta:** A. Usar en el entorno local de referencia 500 req/s durante 1 min, p95 < 500 ms, errores HTTP < 1 % y `dropped_iterations == 0`, en tres repeticiones; medir también endpoints de cada servicio y retraso de consumo de auditoría. `resultados-k6.md` sitúa 500 req/s como sostenible y 600 req/s en zona inestable en el equipo documentado. No extrapolar a producción.
- **Consecuencias:** Añadir escenarios por servicio y un flujo integrado; guardar versiones, hardware, tamaño de BD, configuración, resumen k6 y export del dashboard. Si cambia el entorno, publicar una nueva línea base y no comparar sin contexto.
- **Estado:** Aceptada

#### Cambios en la API y en los datos

No se añaden endpoints de negocio ni tablas. Cada servicio expone health/readiness con configuración segura; métricas técnicas quedan en Actuator. El contrato JSON de log incluye `timestamp`, `level`, `service`, `environment`, `requestId`, `incidentId` opcional y `message` sin datos personales. Métricas mínimas: tasa/latencia HTTP por plantilla y estado; salud JVM y BD; consumidor: mensajes procesados, reintentos, errores y antigüedad del mensaje pendiente. No usar UUIDs, IDs ni usuario como etiquetas Prometheus.

#### Cuestiones abiertas

- ¿Qué canal de métricas autenticado/privado se usará en despliegue real y cuánto se retendrán métricas y logs?
- ¿Qué SLO de disponibilidad y ventana de servicio exige el cliente? No se fija hasta contar con despliegue representativo.
- ¿Qué métricas de negocio se aprueban sin exponer datos personales (por ejemplo, recuentos agregados por estado/distrito)?

## 7. Diseño propuesto: visión de conjunto

### 7.1. Diagramas C4

- **Contexto (nivel 1):** los actores y objetivo del sistema se mantienen; F4/F5 y el camino de acceso son contenedores/componentes propuestos para la iteración 2.
- **Contenedores (nivel 2):** el nivel 1 no cambia; la propuesta de iteración 2 se recoge en [C4 nivel 2: propuesta](../diagrama-C4/C4_nivel2/c4-nivel2-iteracion2-propuesta.drawio) y su [exportación PNG](../diagrama-C4/C4_nivel2/c4-nivel2-iteracion2-propuesta.png). Distingue el monolito actual de F4/F5 propuestos; no sustituye el C4 vigente ni da por cerrados el broker, proxy o motor de F4.
- **Componentes (nivel 3):** no se añade un diagrama en esta propuesta; los contratos y decisiones por servicio se describen en 6.1 y 6.5 a 6.9.

Guarda los diagramas editables (`.drawio`) junto a su `.png` en `docs/diagrama-C4/`.

### 7.2. Interfaces entre servicios y cambios en acuerdo-api

| Método y ruta o evento | Servicio | Cambio | DTOs | Permisos | ¿Compatible? |
|---|---|---|---|---|---|
| Todas las respuestas HTTP: `X-Request-ID` | Monolito, F4 y F5 | Modificado: incluir cabecera también en 2xx; en errores, conservar `ApiError.requestId` con el mismo valor | Header HTTP; `ApiError` sin cambio de forma | Sin cambio | Sí, cabecera aditiva |
| API de contexto por incidencia `GET /internal/context/incidents/{incidentId}` | Microservicio de contexto (F4) | Nuevo; consulta acotada, cualquier colección masiva se pagina | `ExternalContextResponse` | Token/permiso según D-ARQ-02 y F4 | Sí, ruta nueva |
| `GET /api/opendata/incidents`, `GET /api/incidents/{id}/assignments`, `GET /api/incidents/{id}/attachments`, `GET /api/notifications/user/{userId}` | Monolito actual; propiedad final de GECOR por coordinar con F4 | Pendiente de confirmar volumen; si es lectura masiva, aceptar `page`, `size`, `sort` y devolver página Spring | DTO actual dentro de `Page<T>` | Vigentes | No si se cambia la colección completa por página |
| Cabecera/campo de evento `X-Request-ID` / `correlationId` | Monolito (publica), F4/F5 (consumen) | Nuevo: propagar correlación; no cambia el UUID de incidencia ni `eventId` | Sobre de evento acordado con F5 | Interno, vía mecanismo de D-ARQ-01 | Sí para consumidores nuevos |
| `GET /api/audit/incidents/{incidentId}/history` | Auditoría | Nuevo | `AuditEventResponse` en la página común de D-RA1-01 | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/events` | Auditoría | Nuevo | `AuditEventResponse` en la página común de D-RA1-01 | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/stats/summary` | Auditoría | Nuevo | `AuditSummaryResponse` | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/stats/status-durations` | Auditoría | Nuevo | `StatusDurationResponse` | `AUDITOR`, `ADMIN` | Sí |
| Tema `urbanpulse.incident-events`: `IncidentReported`, `IncidentStatusChanged`, `AssignmentCreated`, `AssignmentUpdated` y `AttachmentAdded` | Monolito (publica) y auditoría (consume) | Nuevo | Sobre de D-F5-01 | Interno, a través del broker | Sí |
| Tema `urbanpulse.user-events`: `UserAccountCreated`, `UserRoleChanged` y `UserAccountDeactivated` | Monolito (publica) y auditoría (consume) | Nuevo | Sobre de D-F5-01 | Interno, a través del broker | Sí |
| `POST /api/admin/users` | Monolito | Modificado: admite el rol `AUDITOR` | `CreateManagedUserRequest` | `ADMIN` | Sí |
| `GET /api/dashboard/summary` | Monolito | Nuevo (F1) | `DashboardSummaryResponse` | `OPERATOR`, `TECHNICIAN`, `ADMIN` | Sí |
| `GET /api/incidents` | Monolito | Modificado (F1): filtros `district`, `assignedToMe`, `minReports` y estado y categoría múltiples | `IncidentResponse` (añade `reportCount` y `mergedIntoIncidentId`) | Público; `assignedToMe`, personal municipal | Sí |
| `GET /api/incidents/map` | Monolito | Modificado (F1): filtros comunes, respuesta con `items`, `totalInBounds` y `truncated`, sin `description` | `MapIncidentsResponse` | Público | No: cambia el formato de respuesta (solo lo usa nuestro frontend) |
| `POST /api/reports` | Monolito | Nuevo (F3) | `CreateReportRequest`, `ReportResponse` | `CITIZEN`, `OPERATOR`, `ADMIN` | Sí |
| `POST /api/incidents` | Monolito | Modificado (F3): crea internamente un reporte con su incidencia; obsoleto | `CreateIncidentRequest`, `IncidentResponse` | `CITIZEN`, `OPERATOR`, `ADMIN` | Sí |
| `GET /api/incidents/{id}/reports` | Monolito | Nuevo (F3) | `ReportResponse` en la página común de D-RA1-01 | `OPERATOR`, `TECHNICIAN`, `ADMIN` | Sí |
| `GET /api/users/me/reports` | Monolito | Nuevo (F3) | `ReportResponse` en la página común de D-RA1-01 | Autenticado | Sí |
| `GET /api/reports/{id}` | Monolito | Nuevo (F3) | `ReportResponse` con `ReportLinkResponse` | Autor o personal municipal | Sí |
| `GET /api/incidents/{id}/grouping-suggestions` y `POST .../{candidateId}/dismiss` | Monolito | Nuevo (F3) | `GroupingSuggestionResponse` | `OPERATOR`, `ADMIN` | Sí |
| `POST /api/incidents/{targetId}/merge` | Monolito | Nuevo (F3) | `MergeIncidentsRequest`, `IncidentResponse` | `OPERATOR`, `ADMIN` | Sí |
| `POST /api/incidents/{id}/split` | Monolito | Nuevo (F3) | `SplitIncidentRequest`, `IncidentResponse` | `OPERATOR`, `ADMIN` | Sí |
| `GET /api/users/me/notifications` | Monolito | Nuevo (F3); sustituye a `GET /api/notifications/user/{userId}` | `NotificationResponse` en la página común de D-RA1-01 | Autenticado | No para quien use la ruta antigua |
| Tema `urbanpulse.incident-events`: `ReportSubmitted`, `IncidentsMerged`, `IncidentSplit` y `GroupingSuggestionDismissed` | Monolito (publica) y auditoría (consume) | Nuevo (F3) | Sobre de D-F5-01 | Interno, a través del broker | Sí |

### 7.3. Datos: titularidad por servicio

| Servicio | Base de datos | Datos de los que es responsable |
|---|---|---|
| Monolito (núcleo) | Contenedor PostgreSQL actual del monolito | `Incident`, usuarios, asignaciones, adjuntos, notificaciones y cambios de estado; propietario del UUID de incidencia |
| Contexto externo (F4) | Contenedor PostgreSQL independiente, con motor de producción por validar | Datos normalizados y caché/proyecciones de fuentes externas según D-F4; no es propietario de `Incident` |
| Auditoría | PostgreSQL `urbanpulse_audit`, en su propio contenedor (propuesta F5) | Registro inmutable de eventos (`audit_events`) y proyecciones de consulta (`incident_status_history`) |
| Monolito (F3) | PostgreSQL actual del monolito | Incidencias normalizadas, reportes ciudadanos (`reports`), historial de vínculos (`report_incident_links`) y descartes de sugerencias (`grouping_dismissals`) |

**Propuesta local de arquitectura (D-ARQ-04):** mantener un contenedor PostgreSQL por servicio: el existente del monolito y contenedores independientes para F4 y F5. Así se alinea la topología local con la propuesta de contenedor propio de F5. La topología de producción sigue pendiente de validación.

### 7.4. Matriz de fallos

| Componente | Fallo | Comportamiento esperado | Cómo se prueba |
|---|---|---|---|
| Cloudinary (F2) | Proveedor no disponible o carga rechazada | No afirmar que el adjunto se guardó ni crear metadatos con URL inválida; informar al usuario y permitir reintento explícito. El registro de la incidencia sigue su flujo según F2. | Simular error/timeout en subida y comprobar mensaje, ausencia de referencia inválida y recuperación al volver el proveedor |
| AEMET / Open Data | Fuente externa no disponible o respuesta inválida | El contexto se marca como no disponible; usar dato cacheado solo si F4 define su vigencia y exponer su antigüedad. No bloquear la gestión de incidencias. | Stub que devuelve timeout/error y dato obsoleto; verificar respuesta degradada y que el flujo principal continúa |
| Microservicio de contexto (F4) | Caído o lento | La petición de contexto falla dentro de límites acordados; las operaciones principales de incidencia continúan y la UI indica que el contexto no está disponible. | Detener F4 e invocar contexto y operación de incidencia; comprobar fallo acotado y continuidad |
| Base de datos del monolito | No disponible durante lectura/escritura | No confirmar escrituras sin persistencia; devolver error explícito y comunicarlo en frontend. | Detener PostgreSQL y comprobar que la escritura no devuelve éxito ni queda como dato guardado |
| Frontend / API | API no responde o falla una función | Mostrar error por función sin presentar una respuesta parcial como completa; mantener las acciones independientes disponibles. | Simular 5xx/timeout en cada endpoint y verificar estados de carga, error y recuperación |
| Microservicio de auditoría | Caído o reiniciándose | El monolito sigue funcionando; los eventos se acumulan en la cola durable y se consumen al volver; el dashboard de auditoría muestra un aviso | Parar el contenedor, cambiar estados de incidencias, arrancarlo y comprobar que aparecen todos los eventos |
| Broker de mensajes | No disponible | Los eventos quedan en `outbox_events` y el publicador reintenta; el flujo de incidencias no se bloquea | Parar el broker, cambiar estados, arrancarlo y comprobar que la tabla de salida se vacía y la auditoría recibe todos los eventos |
| BD de auditoría | No disponible | El consumidor no confirma los mensajes, que siguen en la cola; el health check de la auditoría pasa a `DOWN` | Parar la BD, cambiar estados, recuperarla y comprobar que no falta ningún evento |
| Mensaje de auditoría | Duplicado o con versión de esquema desconocida | El duplicado se descarta por `eventId`; el desconocido pasa a la cola de cartas muertas tras varios reintentos, con alerta | Test de integración que publica un evento dos veces y otro con una versión no soportada |
| Fusión, separación o reporte simultáneos (F3) | Dos operaciones cambian la misma incidencia a la vez | El bloqueo optimista rechaza la segunda con `409 Conflict` y no se pierde ningún reporte; un reporte para una incidencia ya fusionada se añade a la principal | Test de integración con dos transacciones concurrentes sobre la misma incidencia |
| Notificaciones a quienes reportaron (F3) | Falla la creación de notificaciones después del *commit* | El cambio de estado se mantiene; el fallo queda en el log con el `incidentId` | Test que fuerza un error en el *listener* y comprueba que el estado cambió |
| Indicadores del panel (F1) | `GET /api/dashboard/summary` lento o con error | El mapa y la lista siguen funcionando; los indicadores muestran "no disponible" | Test del frontend con el endpoint simulado devolviendo error |
| Mapa del panel (F1) | Más incidencias en el área visible que el límite | Se devuelven las más recientes con `truncated = true` y el mapa pide acercarse o filtrar | Test de integración con datos por encima del límite |

### 7.5. Seguridad

- La sesión HTTP actual del monolito sigue siendo la autenticación del frontend para sus endpoints; mantener cookies `HttpOnly`, CSRF y RBAC conforme a ADR-12. `AUDITOR` es una propuesta de F5, no un permiso ya desplegado.
- Según D-ARQ-02, las APIs de F4/F5 validan tokens firmados de vida limitada y aplican autorización en cada recurso. El token de usuario solo concede los roles necesarios; las llamadas técnicas usan identidad/privilegios de servicio separados. No compartir sesión ni confiar en `incidentId`, `eventId` o `X-Request-ID` como credenciales.
- Todas las rutas expuestas usan TLS en el entorno de despliegue. El proxy de D-ARQ-03 enruta, pero no sustituye autorización en microservicios. Restringir CORS al origen aprobado si corresponde; CORS no se considera control de acceso.
- Mantener bases aisladas por servicio, sin consultas ni claves foráneas cruzadas. Guardar credenciales y claves fuera del repositorio, limitar acceso de servicio y documentar su rotación antes del despliegue.
- Los logs pueden incluir IDs técnicos para correlación, pero no tokens, credenciales, payloads de reportes, emails ni datos personales innecesarios. Aplicar mínimos privilegios y revisar autorización/propiedad para cada endpoint F3/F5.

### 7.6. Privacidad y aspectos legales

**Arquitectura y RA2/RA3:** `incidentId`, `eventId` y `correlationId` son identificadores técnicos, no datos de autenticación. Evitar registrar payloads sensibles junto a los IDs; acordar retención y acceso a logs con RA4. La caché de fuentes externas debe respetar licencia, atribución y vigencia definidas por F4.

**Unificación de reportes (F3):** quién reporta es un dato personal. El público solo ve `reportCount`; los reportes de una incidencia solo los ve el personal municipal; cada ciudadano solo ve los suyos (`GET /api/reports/{id}` comprueba la propiedad); los eventos solo llevan el UUID de quien reporta, nunca el texto del reporte ni su email. Los reportes migrados no tienen autor (D-F3-05).

**Panel (F1):** solo muestra datos que ya ve el personal municipal; el filtro "asignadas a mí" usa el usuario de la sesión y no un identificador enviado por el cliente.

**Imágenes (F2):** las credenciales de Cloudinary permanecen en backend. La entrega pública o privada, retención, región de tratamiento y manejo de caras/matrículas se validarán con el cliente antes de habilitar el proveedor. No se registran URLs firmadas ni datos personales en logs.

**Contexto externo (F4):** conservar fuente, identificador del recurso, fecha y licencia de cada conjunto; atribuir Open Data Málaga al Ayuntamiento y los datos meteorológicos a AEMET según sus condiciones de reutilización. Verificar cada licencia antes de publicar derivados; para GECOR se mantiene la atribución CC BY 4.0 documentada en `acuerdo-api.md`. F4 no recibe nombres, emails, imágenes ni texto de los reportes; recibe solo el UUID y las coordenadas necesarias para consultar contexto. Las coordenadas y el UUID pueden vincularse a una persona en el monolito, por lo que no se registran en logs de acceso ni se envían a proveedores; F4 descarga conjuntos y observaciones de estación independientemente de las incidencias. La clave AEMET permanece en secretos de backend, sin incluirla en URLs registradas o mensajes de error. Validar retención de observaciones e instantáneas, así como qué información de ubicación puede mostrarse públicamente, con el cliente antes de desplegar.

**Auditoría (F5):** los eventos solo identifican al actor por su UUID y su rol; no llevan nombre, email, IP ni contraseñas. El registro de auditoría describe la actividad de personas identificables (personal municipal y ciudadanía), así que solo lo consultan `AUDITOR` y `ADMIN`, y `GET /api/incidents/{id}/status-changes` sigue sin mostrar el actor. El plazo de retención y una posible anonimización posterior están pendientes de decidir con el cliente (D-F5-03).

### 7.7. Operación, observabilidad y despliegue

La configuración de Cloudinary se inyecta como secreto del backend por entorno y no se almacena en Git, frontend, imágenes Docker ni logs. Se conserva el perfil Compose local `observability` de ADR-13; Prometheus y Grafana se publican solo en loopback durante desarrollo. El perfil `k6` expone métricas anónimas solo en pruebas locales aisladas; un despliegue externo necesita scraping privado/autenticado. Los servicios escriben logs JSON a stdout con `X-Request-ID` propagado y los identificadores de dominio permitidos, con retención configurada por entorno. Los dashboards muestran p95/tasa de error y salud/capacidad por servicio, pool de BD y consumidor de auditoría. Si Cloudinary falla, la carga de imágenes informa un error recuperable y permite guardar el reporte sin adjunto; los fallos de borrado generan reintento y conciliación.

## 8. Registro de decisiones

| ID | Decisión | Área | Estado | ¿Requiere ADR? |
|---|---|---|---|---|
| D-ARQ-01 | Estilo de comunicación entre servicios | ARQ | Aceptada | Sí |
| D-ARQ-02 | Autenticación entre servicios y de los usuarios en los microservicios | ARQ | Aceptada | Sí |
| D-ARQ-03 | Acceso del frontend a los servicios (API Gateway) | ARQ | Aceptada | Sí |
| D-ARQ-04 | Base de datos por servicio y gestión del esquema | ARQ | Aceptada | Sí |
| D-ARQ-05 | Despliegue local, configuración externa y descubrimiento de servicios | ARQ | Aceptada | No |
| D-F1-01 | Alcance del dashboard frente a Explorar y Analítica, y vista por rol | F1 | Aceptada | Sí |
| D-F1-02 | Indicadores y endpoint de agregados | F1 | Aceptada | No |
| D-F1-03 | Carga de muchas incidencias en el mapa | F1 | Aceptada | Sí |
| D-F2-01 | Proveedor externo de imágenes | F2 | Aceptada | Sí (ADR-15 propuesto en #82) |
| D-F2-02 | Flujo de subida, validación, miniaturas y borrado | F2 | Aceptada | No (detalle de D-F2-01) |
| D-F2-03 | Migración de los adjuntos actuales y comportamiento ante fallos del proveedor | F2 | Aceptada | No (política de transición/degradación) |
| D-F3-01 | Modelo de reporte ciudadano frente a incidencia normalizada | F3 | Aceptada | Sí |
| D-F3-02 | Criterio y modo de agrupación de reportes | F3 | Aceptada | Sí |
| D-F3-03 | Reportes sobre incidencias resueltas o cerradas; fusionar y separar incidencias | F3 | Aceptada | Sí |
| D-F3-04 | Trazabilidad, notificaciones y eventos de auditoría | F3 | Aceptada | No |
| D-F3-05 | Migración de las incidencias existentes | F3 | Aceptada | No |
| D-F4-01 | Datasets de Open Data Málaga seleccionados | F4 | Aceptada | Sí |
| D-F4-02 | Integración con AEMET | F4 | Aceptada | Sí |
| D-F4-03 | Base de datos propia y modelo normalizado | F4 | Aceptada | Sí |
| D-F4-04 | Planificación de la extracción y frecuencia por fuente | F4 | Aceptada | No (intervalos configurables; política recogida en D-F4-02/07) |
| D-F4-05 | API que el microservicio expone al monolito | F4 | Aceptada | Sí |
| D-F4-06 | Destino de UrbanContext, ExternalObservation, los adaptadores mock y GECOR | F4 | Aceptada | Sí |
| D-F4-07 | Comportamiento ante fallos de las fuentes externas | F4 | Aceptada | Sí (complementa ADR-04) |
| D-F5-01 | Catálogo y esquema de los eventos de auditoría | F5 | Aceptada | Sí |
| D-F5-02 | Envío de eventos sin pérdidas | F5 | Aceptada | Sí |
| D-F5-03 | Base de datos de solo inserción | F5 | Aceptada | Sí |
| D-F5-04 | Relación con StatusChange | F5 | Aceptada | No |
| D-F5-05 | Rol AUDITOR y autorización en el microservicio | F5 | Aceptada | Sí |
| D-F5-06 | Dashboard de auditoría | F5 | Aceptada | No |
| D-RA1-01 | Formato común de paginación y endpoints afectados | RA1 | Aceptada | Sí |
| D-RA2-01 | UUID de la incidencia como clave entre servicios | RA2 | Aceptada | No (ADR-10 vigente) |
| D-RA2-02 | Identificador de correlación en respuestas y logs | RA2 | Aceptada | Sí |
| D-RA3-01 | Patrones de resiliencia por componente | RA3 | Aceptada | Sí |
| D-RA3-02 | Health checks, readiness y degradación visible en la interfaz | RA3 | Aceptada | No |
| D-RA4-01 | Pila de observabilidad: métricas, logs estructurados y dashboards | RA4 | Aceptada | No (amplía ADR-13 sin sustituirlo) |
| D-RA4-02 | Atributos de calidad, SLOs y escenarios k6 | RA4 | Aceptada | No (umbrales derivados de `resultados-k6.md`) |

### 8.1. Decisiones arquitectónicas derivadas

Se completa tras la validación: un enlace por cada ADR creado a partir de una decisión Aceptada o Modificada por el cliente.

| Decisión | ADR |
|---|---|
| [D-F1-01](#d-f1-01-alcance-del-dashboard-frente-a-explorar-y-analítica-y-vista-por-rol) | [ADR-23](../adr/ADR-23-alcance-dashboard-vista-por-rol.md) |
| [D-F1-03](#d-f1-03-carga-de-muchas-incidencias-en-el-mapa) | [ADR-24](../adr/ADR-24-carga-incidencias-mapa-area-visible.md) |
| [D-F3-01](#d-f3-01-modelo-de-reporte-ciudadano-frente-a-incidencia-normalizada) | [ADR-25](../adr/ADR-25-reporte-ciudadano-incidencia-normalizada.md) |
| [D-F3-02](#d-f3-02-criterio-y-modo-de-agrupación-de-reportes) | [ADR-26](../adr/ADR-26-criterio-modo-agrupacion-reportes.md) |
| [D-F3-03](#d-f3-03-reportes-sobre-incidencias-resueltas-o-cerradas-fusionar-y-separar-incidencias) | [ADR-27](../adr/ADR-27-fusion-separacion-incidencias.md) |
| [D-F4-01](#d-f4-01-datasets-de-open-data-málaga-seleccionados) | [ADR-28](../adr/ADR-28-datasets-open-data-malaga.md) |
| [D-F4-02](#d-f4-02-integración-con-aemet) | [ADR-29](../adr/ADR-29-integracion-aemet.md) |
| [D-F4-03](#d-f4-03-base-de-datos-propia-y-modelo-normalizado) | [ADR-30](../adr/ADR-30-base-datos-contexto-externo-modelo-normalizado.md) |
| [D-F4-05](#d-f4-05-api-que-el-microservicio-expone-al-monolito) | [ADR-31](../adr/ADR-31-api-contexto-externo-monolito.md) |
| [D-F4-06](#d-f4-06-destino-de-urbancontext-externalobservation-los-adaptadores-mock-y-gecor) | [ADR-32](../adr/ADR-32-destino-contexto-mocks-gecor.md) |
| [D-F4-07](#d-f4-07-comportamiento-ante-fallos-de-las-fuentes-externas) | [ADR-33](../adr/ADR-33-degradacion-controlada-contexto-externo.md) |
| [D-F5-01](#d-f5-01-catálogo-y-esquema-de-los-eventos-de-auditoría) | [ADR-34](../adr/ADR-34-catalogo-esquema-eventos-auditoria.md) |
| [D-F5-02](#d-f5-02-envío-de-eventos-sin-pérdidas) | [ADR-35](../adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md) |
| [D-F5-03](#d-f5-03-base-de-datos-de-solo-inserción) | [ADR-36](../adr/ADR-36-base-datos-auditoria-solo-insercion.md) |
| [D-F5-05](#d-f5-05-rol-auditor-y-autorización-en-el-microservicio) | [ADR-37](../adr/ADR-37-rol-auditor-autorizacion-microservicio.md) |
| [D-ARQ-01](#d-arq-01-estilo-de-comunicación-entre-servicios) | [ADR-16](../adr/ADR-16-estilo-comunicacion-servicios.md) |
| [D-ARQ-02](#d-arq-02-autenticación-entre-servicios-y-de-los-usuarios-en-los-microservicios) | [ADR-17](../adr/ADR-17-autenticacion-entre-servicios.md) |
| [D-ARQ-03](#d-arq-03-acceso-del-frontend-a-los-servicios-api-gateway) | [ADR-18](../adr/ADR-18-proxy-entrada-servicios.md) |
| [D-ARQ-04](#d-arq-04-base-de-datos-por-servicio-y-gestión-del-esquema) | [ADR-19](../adr/ADR-19-base-datos-por-servicio-migraciones.md) |
| [D-RA1-01](#d-ra1-01-formato-común-de-paginación-y-endpoints-afectados) | [ADR-20](../adr/ADR-20-formato-comun-paginacion.md) |
| [D-RA2-02](#d-ra2-02-identificador-de-correlación-en-respuestas-y-logs) | [ADR-21](../adr/ADR-21-identificador-correlacion-peticiones.md) |
| [D-RA3-01](#d-ra3-01-patrones-de-resiliencia-por-componente) | [ADR-22](../adr/ADR-22-patrones-resiliencia-componentes.md) |

### 8.2. Reserva propuesta para la issue #82

Las reservas se realizan antes de convertir propuestas aceptadas en ADR. Propuesta de Mario para confirmar y registrar en [#82](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/82):

| Número propuesto | Decisión | Relación con ADR existente | Estado |
|---|---|---|---|
| ADR-15 | Imágenes de incidencias en Cloudinary y transición de adjuntos (D-F2-01) | Amplía ADR-07 para nuevas imágenes; mantiene legado/PDF | Pendiente de confirmar en #82 |

D-RA4-01/02 amplían ADR-13 y no requieren número nuevo mientras no cambie su decisión de seguridad. No crear ADR-15 ni enlazarlo como aceptado antes de validar el diseño con el cliente.

## 9. Plan de implementación e hitos

**Dependencias entre áreas:** F4/F5 requieren primero validar D-ARQ-01 a D-ARQ-03; F3/F5 dependen de D-RA1-01 y D-RA2-02. RA3 se concreta con F2 (Cloudinary), F4 (fuentes/caché), F5 (outbox/broker) y RA4 (métricas/alertas y medición).

**Arquitectura y calidad transversal (ARQ, RA1 a RA3):**

1. Validar estilo de comunicación, autenticación, acceso frontend, titularidad de datos y paginación con F1/F3/F4/F5 y el cliente; reservar números de ADR solo para decisiones aceptadas o modificadas.
2. Preparar fundamentos por servicio: bases y migraciones aisladas, configuración de Compose/DNS, emisión y validación de tokens, rutas de entrada y propagación de `X-Request-ID`.
3. Integrar APIs/eventos con el contrato acordado; paginar lecturas masivas y aplicar políticas de degradación/outbox sin convertir dependencias opcionales en requisito del registro de incidencias.
4. Verificar límites de página, propagación de UUID/correlación y recuperación ante fallos inyectados de DB, F4, broker, F5 y proveedores; acordar métricas y alertas con RA4 sin inventar SLOs.

**Contexto externo (F4):**

1. Validar datasets, formatos, licencias, estaciones y clave AEMET; acordar motor espacial, contrato REST y vigencias (D-F4-01 a D-F4-05).
2. Crear el microservicio y su PostgreSQL independiente, migraciones, adaptadores y normalización; demostrar importación inicial y repetida sin duplicados con fixtures (D-F4-03).
3. Implementar planificación por fuente, validación previa a la publicación y estados de sincronización, con pruebas de actualización y recuperación (D-F4-04 y D-F4-07).
4. Exponer API interna con autenticación técnica y correlación; integrar el cliente del monolito y la instantánea de contexto, preservando el histórico GECOR y etiquetando el legado (D-F4-05/06).
5. Adaptar el panel de contexto existente; probar caída de fuentes, microservicio y BD, verificar alta de incidencias sin contexto, recuperación y métricas de vigencia/latencia (D-F4-07).

**Dependencias de F4:** D-ARQ-01 (REST), D-ARQ-02 (identidad técnica), D-ARQ-04 (migraciones), D-RA1-01 (lecturas masivas), D-RA2-01/02 (UUID y correlación), D-RA3-01/02 (resiliencia y salud), D-RA4-01/02 (instrumentación y pruebas) y F3 (conservación de instantáneas en fusiones/separaciones).

**Auditoría (F5):**

1. Rol `AUDITOR` y `actorId` relleno en `StatusChange` (monolito).
2. Broker en el despliegue local, tabla `outbox_events` y publicador, con los eventos de cambio de estado.
3. Microservicio de auditoría con su BD, consumo idempotente y `findIncidentHistory` paginado.
4. Resto del catálogo de eventos: asignaciones, adjuntos, cuentas y los de F3.
5. Dashboard de auditoría en el frontend y métricas del consumidor en Grafana.

**Dependencias de F5:** D-ARQ-01 (broker), D-ARQ-02 (token de acceso), D-ARQ-03 (acceso del frontend), D-RA1-01 (paginación), D-RA2-02 (`X-Request-ID`) y D-F3-04 (eventos de fusión y separación).

**Unificación de reportes (F3):**

1. `reporterId` y entidad `Report` con la migración 1:1 de las incidencias existentes (D-F3-01 y D-F3-05).
2. `POST /api/reports` con confirmación del ciudadano, radio configurable y `REOPENED` en la detección (D-F3-02).
3. Sugerencias de agrupación, fusión y separación con bloqueo optimista y estado `MERGED` (D-F3-03).
4. Historial de vínculos, "mis reportes", notificaciones a quienes reportaron y eventos hacia la auditoría (D-F3-04).

**Panel de operadores y técnicos (F1):**

1. Filtros comunes (`Specification`) en `GET /api/incidents` y `GET /api/incidents/map`, con área visible y aviso de recorte (D-F1-03).
2. `GET /api/dashboard/summary` con los mismos filtros (D-F1-02).
3. Página `/panel` con indicadores, mapa con marcadores agrupados y lista paginada, y vista por rol (D-F1-01).

**Dependencias de F1 y F3:** D-RA1-01 (formato de página), D-ARQ-04 (cambios de esquema), D-F5-01 y D-F5-02 (sobre de los eventos y tabla de salida). F1 usa `reportCount` de F3, así que F3 empieza antes.

**Imágenes en Cloudinary (F2):**

1. Cerrar con el cliente política de acceso/retención y confirmar la reserva propuesta ADR-15 en #82.
2. Añadir abstracción de almacenamiento y carga firmada, con validación de propiedad, formato, tamaño y dimensiones.
3. Adaptar `Attachment`/API para coexistir con ficheros locales y PDF, y añadir compensación/reintento ante fallos remotos.
4. Migrar datos solo si se aprueba posteriormente, con verificación y reversión.

**Observabilidad (RA4):**

1. Acordar el contrato de correlación de logs con RA2 y los eventos de auditoría, y propagar `X-Request-ID` entre servicios.
2. Instrumentar servicios y consumidor; provisionar paneles y alertas locales sin exponer métricas en despliegues externos.
3. Añadir escenarios k6 para nuevos endpoints/servicios, ejecutar tres pasadas y actualizar `resultados-k6.md` con configuración y evidencias.

## 10. Estrategia de verificación

| Requisito | Prueba o experimento | Entorno y datos | Métrica y umbral | Evidencia esperada |
|---|---|---|---|---|
| RA4-F2 | Subida autorizada, carga inválida, caída de Cloudinary y fallo al guardar metadatos | Local/proveedor de prueba; archivos válidos e inválidos; sin borrar legado | No persiste URL arbitraria; secretos ausentes del frontend/logs; error recuperable y limpieza/reintento comprobables | Informe de integración, logs redactados y estado de activos en proveedor/BD |
| RA4-OBS-1 | Ejecutar k6 y consultar métricas y logs correlacionados | Entorno B de `resultados-k6.md`, base `urbanpulse_k6`, tres repeticiones | 500 req/s durante 1 min; p95 < 500 ms; errores < 1 %; `dropped_iterations = 0`; mismo `X-Request-ID` entre saltos instrumentados | Informe k6, export de Grafana/Prometheus y muestra JSON sin datos personales |
| RA4-OBS-2 | Parar un servicio/BD o bloquear consumidor y observar recuperación | Compose local con servicios de la iteración 2 | Health refleja indisponibilidad; fallo identificable; tras recuperar no se pierden eventos y se elimina el retraso | Paneles, logs correlacionados y resultado del consumidor |

## 11. Riesgos y problemas abiertos

Recoge los riesgos y preguntas de todas las áreas. Cada área mantiene el detalle en sus "Cuestiones abiertas"; aquí solo se incluyen las que afectan a varias áreas o necesitan al cliente.

| ID | Tipo | Descripción | Impacto | Acción y responsable |
|---|---|---|---|---|
| R-1 | Riesgo | La iteración añade a la vez dos microservicios, dos bases de datos, un broker y un proveedor de imágenes, con un equipo de cinco personas y poco tiempo. | Alto: entregas incompletas o sin probar. | Plan por hitos con una primera entrega mínima de cada servicio (sección 9) y prioridad a lo que exige el enunciado. Todo el equipo; coordina @NachoGarcia15. |
| R-2 | Riesgo | Las decisiones transversales (broker D-ARQ-01, autenticación entre servicios D-ARQ-02, acceso del frontend D-ARQ-03 y paginación D-RA1-01) bloquean a F1, F3, F4 y F5. | Alto: retrasos en cadena. | Cerrar esas decisiones primero en la validación con el cliente. @JavierSantiburcio. |
| R-3 | Riesgo | Consistencia eventual: la auditoría y el contexto externo pueden ir por detrás del monolito. | Medio: datos desfasados unos segundos en los dashboards. | Se acepta y se mide el retraso con métricas (D-F5-02 y D-RA4-01). @IvanPDcode y @MarioMerZap. |
| R-4 | Riesgo | La agrupación de reportes une problemas distintos que están cerca. | Medio: historiales mezclados y ciudadanos mal informados. | Nada se agrupa sin confirmación humana y se puede separar (D-F3-02 y D-F3-03). @NachoGarcia15. |
| R-5 | Riesgo | Dependencia de proveedores externos (AEMET, Open Data Málaga y el servicio de imágenes): claves de API, cuotas de los planes gratuitos, cambios de formato o caídas. | Medio: contexto o imágenes no disponibles. | Degradación controlada, claves en variables de entorno y datos de reserva (D-F2-03, D-F4-07 y D-RA3-01). @MarioMerZap, @IvanPDcode y @GregorioMerchan. |
| R-6 | Riesgo | El entorno local (monolito, dos microservicios, tres PostgreSQL, broker, Prometheus y Grafana) puede no caber en los portátiles del equipo. | Medio: no se puede probar el sistema completo. | Perfiles de Docker Compose para levantar solo lo necesario (D-ARQ-05). @JavierSantiburcio. |
| R-7 | Riesgo | La documentación se desalinea del código (ya pasa con las transiciones de estado entre `ia-contexto.md` y el código). | Medio: decisiones sobre información falsa. | Actualizar `acuerdo-api.md`, C4, ADR e `ia-contexto.md` en la misma PR que el cambio (ia-contexto, §1 y §8). Cada responsable. |
| H-1 | Hipótesis | PostgreSQL basta para el volumen previsto en cada servicio, sin bases de datos especializadas. | Si es falsa, habría que cambiar el almacenamiento. | Medir con k6 tras cada hito (D-RA4-02). @MarioMerZap. |
| H-F3-1 | Hipótesis | Un radio de 50 m con la misma categoría identifica bien los duplicados. | Si es falsa, demasiadas o muy pocas sugerencias. | Calibrar con los datos históricos de GECOR antes de fijar el valor (D-F3-02). @NachoGarcia15. |

### 11.1. Problemas resueltos

Las preguntas Q-1 a Q-5 se resolvieron en la validación: el cliente aprobó el documento sin cambios, así que se aplica lo que ya proponía cada decisión.

| ID | Decisión final | Fecha | Dónde se discutió |
|---|---|---|---|
| Q-1 | Retención de los eventos de auditoría: el cliente no fija plazo ni pide anonimización. En esta iteración los eventos se conservan en la base de datos de solo inserción (D-F5-03). | 2026-12-01 | Validación con el cliente ([acta](validacion-cliente.md)) |
| Q-2 | La auditoría identifica al actor solo por su UUID y su rol, sin nombre ni email (D-F5-01 y 7.6). | 2026-12-01 | Validación con el cliente ([acta](validacion-cliente.md)) |
| Q-3 | No se añade campo de prioridad a la incidencia; el panel filtra por número de reportes y antigüedad (D-F1-02). | 2026-12-01 | Validación con el cliente ([acta](validacion-cliente.md)) |
| Q-4 | Solo se pueden absorber en una fusión incidencias en `REPORTED` o `VALIDATED`; una incidencia asignada o en curso no se fusiona (D-F3-03). | 2026-12-01 | Validación con el cliente ([acta](validacion-cliente.md)) |
| Q-5 | El historial de `StatusChange` existente se importa a la auditoría como eventos `IncidentStatusChanged` sin actor, mediante una tarea única del monolito (D-F5-04). | 2026-12-01 | Validación con el cliente ([acta](validacion-cliente.md)) |

## 12. Revisión y resultado

- **Comentarios de revisión:** revisión interna por áreas en las PR del documento (por ejemplo, F5 en la PR [#92](https://github.com/UrbanPulseApp/TrabajoGrupoNube/pull/92), aprobada por @GregorioMerchan). La revisión del cliente se recoge en el [acta](validacion-cliente.md).
- **Resolución:** aprobado. La versión 0.1 se entregó el 2026-11-30 y el cliente la aprobó sin cambios el 2026-12-01 ([#81](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/81)).
- **Decisiones registradas:** las 36 decisiones de la sección 8 quedan aceptadas. Las que requieren ADR se escriben en la fase B, con números reservados en [#82](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/82), y se enlazan en 8.1.

## 13. Glosario

| Término | Definición |
|---|---|
| Reporte ciudadano | Lo que envía una persona sobre un problema: texto, categoría, ubicación y fotos. No se modifica (6.4). |
| Incidencia normalizada | Unidad de trabajo que agrupa uno o más reportes del mismo problema; es la que se valida, asigna y cierra (6.4). |
| Sugerencia de agrupación | Incidencia cercana de la misma categoría que el sistema propone al operador como posible duplicado. |
| Fusionar / separar | Unir varias incidencias en una principal (las absorbidas pasan a `MERGED`) o mover reportes de una incidencia a otra. |
| Agregado | Conjunto de objetos que cambian juntos y se guardan en una sola transacción, con una raíz por la que se accede (aquí, `Incident` con sus reportes). |
| Base de datos por servicio | Cada microservicio tiene su propia base de datos y ningún otro servicio accede a ella directamente. |
| CQRS | Separar el modelo con el que se escribe del modelo con el que se consulta; la auditoría es un modelo solo de consulta. |
| Evento de dominio | Mensaje que describe algo que ha pasado en el negocio (por ejemplo, `IncidentStatusChanged`). |
| Broker y pub/sub | Intermediario de mensajes en el que un servicio publica eventos en un tema y los interesados se suscriben, sin conocerse entre sí. |
| Suscripción duradera | Suscripción que guarda los mensajes mientras el consumidor no está disponible y se los entrega al volver. |
| Tabla de salida (*transactional outbox*) | Tabla donde se guarda el evento en la misma transacción que el cambio, para publicarlo después sin perderlo. |
| Cola de cartas muertas | Cola donde acaban los mensajes que no se pueden procesar tras varios intentos, para revisarlos sin bloquear al resto. |
| Consistencia eventual | Los datos de un servicio alcanzan a los de otro al cabo de un tiempo corto, no en el mismo instante. |
| Idempotencia | Procesar dos veces el mismo mensaje o petición produce el mismo resultado que hacerlo una vez. |
| Bloqueo optimista | Control de versión que rechaza un cambio si otro lo modificó antes, en lugar de bloquear el registro mientras se edita. |
| Degradación controlada | Si un componente falla, el sistema sigue con la función principal y usa valores de reserva (ADR-04). |
| *Human-in-the-loop* | El sistema propone y una persona decide en las acciones sensibles. |
| *Bounding box* y Haversine | Rectángulo de coordenadas para prefiltrar rápido y fórmula que calcula la distancia real entre dos puntos de la Tierra. |
| Agrupación de marcadores | Unir en el mapa los marcadores cercanos en un solo icono con su recuento según el zoom. |
| KPI / indicador | Valor numérico que resume el estado del trabajo (por ejemplo, incidencias pendientes de validar). |
| SLO y p95 | Objetivo de nivel de servicio; p95 es el valor por debajo del cual queda el 95 % de las mediciones (por ejemplo, de latencia). |
| `X-Request-ID` / identificador de correlación | Identificador único de una petición que viaja entre servicios y aparece en logs y errores para seguirla. |
| RBAC | Control de acceso basado en roles (`CITIZEN`, `OPERATOR`, `TECHNICIAN`, `ADMIN`, `ANALYST` y el nuevo `AUDITOR`). |
| IDOR | Acceso a datos ajenos cambiando un identificador en la petición; se evita con UUID y comprobando la propiedad (ADR-10). |
| AEMET | Agencia Estatal de Meteorología; ofrece datos meteorológicos mediante su API abierta. |
| Open Data Málaga / GECOR | Portal de datos abiertos del Ayuntamiento de Málaga; GECOR es su conjunto de datos histórico de incidencias. |

## Checklist de aprobación

- [x] Problema y alcance delimitados.
- [x] Requisitos y restricciones documentados, sin atribuir al enunciado requisitos que no tiene.
- [x] Al menos dos alternativas por decisión, o justificación de por qué no las hay.
- [x] Diagramas, datos y contratos coherentes.
- [x] Fallos, seguridad y operación considerados en proporción al cambio.
- [x] Criterios de aceptación verificables y plan de pruebas reproducible.
- [x] Riesgos y cuestiones abiertas explícitos.
- [x] Revisión técnica realizada.

# Documento de diseño de UrbanPulse: iteración 2

> Cada responsable edita solo sus secciones (ver la tabla de responsables). Sustituye los campos entre corchetes y borra las indicaciones que no necesites. Para la primera versión basta con explicar los cambios que se van a realizar: secciones 1 a 3 y, en cada área de la sección 6, la situación actual, los cambios propuestos y la propuesta de cada decisión. Incluye solo decisiones difíciles de revertir (modelo de datos, comunicación entre servicios, almacenamiento, seguridad); los detalles de interfaz no van aquí. Mantén las alternativas aunque la solución parezca sencilla.

| Metadato | Valor |
|---|---|
| Estado | Borrador |
| Versión | 0.1 |
| Autoría | Equipo UrbanPulse (ver responsables por sección) |
| Fecha de creación / última revisión | 2026-11-26 / 2026-11-29 |
| Iteración | 2: evolución a monolito más microservicios |
| Revisores | @GregorioMerchan y @JavierSantiburcio (Reviewers del repositorio); cliente: profesor de la asignatura |
| Aprobación del cliente | Pendiente (ver [acta](validacion-cliente.md)) |
| Enlaces | Épica [#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80), [C4](../diagrama-C4/), [acuerdo-api](../api/acuerdo-api.md), [ADRs](../adr/) |

## Responsables por sección

| Sección | Contenido | Responsables | Issue |
|---|---|---|---|
| 1, 2, 3, 11, 12 y 13 | Partes comunes e integración del documento | @NachoGarcia15 | [#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80) |
| 5, 6.1, 6.7, 6.8, 6.9 y 7.1 a 7.5 | Arquitectura, paginación, trazabilidad y resiliencia | @JavierSantiburcio | [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83) |
| 4, 6.10, 7.7 y 10 | Requisitos de calidad, observabilidad y verificación | @MarioMerZap | [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83) |
| 6.2 y 6.4 | Dashboard y unificación de reportes | @NachoGarcia15 | [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86) |
| 6.3 | Imágenes en un servicio externo | @MarioMerZap | [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86) |
| 6.5 | Microservicio de contexto externo | @IvanPDcode, @GregorioMerchan | [#84](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/84) |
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
- **Motivación:** El enunciado de la iteración 2 pide cinco funcionalidades (F1 a F5) y cuatro requisitos adicionales (RA1 a RA4), y exige que las propuestas se recojan en un documento de diseño validado por el cliente antes de refactorizar. Esta versión 0.1 se entrega como versión preliminar para revisarla en la sesión de laboratorio.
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
| RF-... | Funcional | [...] | [...] | [Alta / Media / Baja] |
| RQ-... | Calidad | [Carga, fallo o condición] | [Métrica, umbral y herramienta] | [...] |
| RC-... | Restricción | [Tecnología, plazo, presupuesto] | [Cómo se comprueba] | [...] |

Los umbrales deben salir del enunciado, de una negociación o de una medición (por ejemplo, [resultados-k6.md](../resultados-k6.md)), no inventarse.

### 4.1. Objetivos de nivel de servicio (SLOs)

| Dimensión | Indicador | Umbral | Origen del umbral |
|---|---|---|---|
| [Latencia / disponibilidad] | [...] | [...] | [Enunciado / negociación / medición] |

## 5. Arquitectura actual y dependencias

- **C4 vigente:** [diagramas C4](../diagrama-C4/) (niveles 1 a 3, monolito).
- **Flujo actual:** [Resumen].
- **Dependencias y restricciones:** [Servicios internos y externos, librerías, persistencia].

### 5.1. ADRs existentes afectados

| ADR | Título | Áreas que pueden afectarlo | Qué cambia | Propuesta |
|---|---|---|---|---|
| ADR-01 | React para el frontend | F1, F5 | F5: el dashboard de auditoría es una página más de la SPA. [...] | F5: Sigue vigente. [Sigue vigente / Sustituida / Obsoleta] |
| ADR-02 | Spring Boot, monolito modular | ARQ | [...] | [Sigue vigente / Sustituida / Obsoleta] |
| ADR-03 | PostgreSQL en Docker con JPA | ARQ, F4, F5 | F5: la auditoría tiene su propia instancia de PostgreSQL. [...] | F5: Sigue vigente. [Sigue vigente / Sustituida / Obsoleta] |
| ADR-04 | Degradación controlada de fuentes externas | RA3, F2, F4 | [...] | [Sigue vigente / Sustituida / Obsoleta] |
| ADR-05 | Máquina de estados y StatusChange | F3, F5 | F5: `StatusChange` se mantiene, rellena `actorId` y publica un evento por transición (D-F5-04). [...] | F5: Sigue vigente. [Sigue vigente / Sustituida / Obsoleta] |
| ADR-06 | Manejador global de excepciones y ApiError | RA2 | [...] | [Sigue vigente / Sustituida / Obsoleta] |
| ADR-07 | Almacenamiento de adjuntos en disco | F2 | [...] | [Sigue vigente / Sustituida / Obsoleta] |
| ADR-08 | Paginación y filtrado para mapas | RA1, F1 | [...] | [Sigue vigente / Sustituida / Obsoleta] |
| ADR-10 | Identificadores UUID contra IDOR | RA2, F5 | F5: el UUID de la incidencia viaja en los eventos como `incidentId`. [...] | F5: Sigue vigente. [Sigue vigente / Sustituida / Obsoleta] |
| ADR-11 | Detección preventiva de duplicados | F3, F4 | [...] | [Sigue vigente / Sustituida / Obsoleta] |
| ADR-12 | Autenticación multirol y RBAC | ARQ, F5 | F5: se añade el rol `AUDITOR` (seis roles) (D-F5-05). [...] | F5: Sustituida o complementada, según #83. [Sigue vigente / Sustituida / Obsoleta] |
| ADR-13 | Observabilidad local con el perfil k6 | RA4 | [...] | [Sigue vigente / Sustituida / Obsoleta] |
| ADR-14 | Aislamiento de la base de datos de tests | ARQ | [...] | [Sigue vigente / Sustituida / Obsoleta] |

## 6. Decisiones y diseño por área

Cada decisión se numera con el código de su área. El estado puede ser Propuesta, Aceptada, Rechazada o Modificada por el cliente, y lo actualiza la validación.

### 6.1. Arquitectura y comunicación entre servicios (ARQ)

Responsables: @JavierSantiburcio. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "Paso de monolito a monolito más microservicios. Los microservicios de contexto externo y de auditoría deben tener base de datos independiente."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-ARQ-01: Estilo de comunicación entre servicios

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-ARQ-02: Autenticación entre servicios y de los usuarios en los microservicios

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-ARQ-03: Acceso del frontend a los servicios (API Gateway)

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-ARQ-04: Base de datos por servicio y gestión del esquema

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-ARQ-05: Despliegue local, configuración externa y descubrimiento de servicios

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

### 6.2. Dashboard para operadores municipales y técnicos (F1)

Responsables: @NachoGarcia15. Issue: [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).

Enunciado: "Dashboard para los operadores municipales y técnicos con un mapa que incluya, al menos, las incidencias, indicadores generales con datos y posibilidades de filtrado de incidencias."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-F1-01: Alcance del dashboard frente a Explorar y Analítica, y vista por rol

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F1-02: Indicadores y endpoint de agregados

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F1-03: Carga de muchas incidencias en el mapa

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

### 6.3. Imágenes en un servicio externo (F2)

Responsables: @MarioMerZap. Issue: [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).

Enunciado: "Servicio externo para subir las imágenes de las incidencias (por ejemplo, Cloudinary)."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-F2-01: Proveedor externo de imágenes

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F2-02: Flujo de subida, validación, miniaturas y borrado

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F2-03: Migración de los adjuntos actuales y comportamiento ante fallos del proveedor

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

### 6.4. Unificación de reportes en una incidencia normalizada (F3)

Responsables: @NachoGarcia15. Issue: [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).

Enunciado: "Unificación en una única incidencia normalizada de los reportes de incidencias procedentes de diferentes ciudadanos. Trazabilidad de los reportes con la incidencia normalizada."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-F3-01: Modelo de reporte ciudadano frente a incidencia normalizada

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F3-02: Criterio y modo de agrupación de reportes

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F3-03: Reportes sobre incidencias resueltas o cerradas; fusionar y separar incidencias

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F3-04: Trazabilidad, notificaciones y eventos de auditoría

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F3-05: Migración de las incidencias existentes

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

### 6.5. Microservicio de contexto externo: Open Data y AEMET (F4)

Responsables: @IvanPDcode, @GregorioMerchan. Issue: [#84](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/84).

Enunciado: "Microservicio de extracción, normalización y gestión de datos externos para dar contexto a las incidencias. Deben seleccionarse qué datos del open data se van a emplear y añadir además la información meteorológica a partir de la AEMET. Este microservicio debe tener su propia base de datos independiente. La extracción de la información deberá actualizarse también cada cierto tiempo."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-F4-01: Datasets de Open Data Málaga seleccionados

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F4-02: Integración con AEMET

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F4-03: Base de datos propia y modelo normalizado

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F4-04: Planificación de la extracción y frecuencia por fuente

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F4-05: API que el microservicio expone al monolito

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F4-06: Destino de UrbanContext, ExternalObservation, los adaptadores mock y GECOR

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-F4-07: Comportamiento ante fallos de las fuentes externas

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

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
- **Estado:** Propuesta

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
- **Estado:** Propuesta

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
- **Estado:** Propuesta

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
- **Estado:** Propuesta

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
- **Estado:** Propuesta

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
- **Estado:** Propuesta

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

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-RA1-01: Formato común de paginación y endpoints afectados

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

### 6.8. UUID y trazabilidad entre servicios (RA2)

Responsables: @JavierSantiburcio. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "La incidencia tendrá un UUID que permita su trazabilidad entre los diferentes microservicios."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-RA2-01: UUID de la incidencia como clave entre servicios

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-RA2-02: Identificador de correlación en respuestas y logs

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

### 6.9. Fiabilidad y resiliencia (RA3)

Responsables: @JavierSantiburcio. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "Deberán diseñarse estrategias de fiabilidad y resiliencia de la aplicación, por ejemplo, qué pasa si alguno de los componentes (servicios externos, microservicios, etc.) no están disponibles durante la ejecución de la aplicación."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-RA3-01: Patrones de resiliencia por componente

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-RA3-02: Health checks, readiness y degradación visible en la interfaz

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

### 6.10. Observabilidad (RA4)

Responsables: @MarioMerZap. Issue: [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83).

Enunciado: "Entorno de observabilidad de la aplicación que combine k6, Micrometer, logs estructurados, Prometheus, Grafana, etc. para poder evaluar los atributos de calidad."

#### Situación actual

[Qué existe hoy en el código: entidades, endpoints, pantallas. La issue recoge el punto de partida].

#### Cambios propuestos

[Resumen de lo que se va a cambiar en esta área].

#### Decisiones

##### D-RA4-01: Pila de observabilidad: métricas, logs estructurados y dashboards

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

##### D-RA4-02: Atributos de calidad, SLOs y escenarios k6

- **Contexto:** [Qué hay que decidir y por qué importa].
- **Alternativas:**

| Alternativa | Descripción | Ventajas | Inconvenientes |
|---|---|---|---|
| A | [...] | [...] | [...] |
| B | [...] | [...] | [...] |

- **Propuesta:** [Alternativa elegida y por qué].
- **Consecuencias:** [Qué implica: cambios, riesgos aceptados].
- **Estado:** Propuesta

#### Cambios en la API y en los datos

[Endpoints, DTOs, permisos y entidades nuevas o modificadas].

#### Cuestiones abiertas

- [Pregunta pendiente de decidir o de validar con el cliente].

## 7. Diseño propuesto: visión de conjunto

### 7.1. Diagramas C4

- **Contexto (nivel 1):** [Enlace o "sin cambios"].
- **Contenedores (nivel 2):** [Enlace y diferencias con el actual].
- **Componentes (nivel 3):** [Solo si ayuda].

Guarda los diagramas editables (`.drawio`) junto a su `.png` en `docs/diagrama-C4/`.

### 7.2. Interfaces entre servicios y cambios en acuerdo-api

| Método y ruta o evento | Servicio | Cambio | DTOs | Permisos | ¿Compatible? |
|---|---|---|---|---|---|
| [...] | [...] | [Nuevo / Modificado / Eliminado] | [...] | [...] | [Sí / No] |
| `GET /api/audit/incidents/{incidentId}/history` | Auditoría | Nuevo | `AuditEventResponse` en la página común de D-RA1-01 | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/events` | Auditoría | Nuevo | `AuditEventResponse` en la página común de D-RA1-01 | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/stats/summary` | Auditoría | Nuevo | `AuditSummaryResponse` | `AUDITOR`, `ADMIN` | Sí |
| `GET /api/audit/stats/status-durations` | Auditoría | Nuevo | `StatusDurationResponse` | `AUDITOR`, `ADMIN` | Sí |
| Tema `urbanpulse.incident-events`: `IncidentReported`, `IncidentStatusChanged`, `AssignmentCreated`, `AssignmentUpdated` y `AttachmentAdded` | Monolito (publica) y auditoría (consume) | Nuevo | Sobre de D-F5-01 | Interno, a través del broker | Sí |
| Tema `urbanpulse.user-events`: `UserAccountCreated`, `UserRoleChanged` y `UserAccountDeactivated` | Monolito (publica) y auditoría (consume) | Nuevo | Sobre de D-F5-01 | Interno, a través del broker | Sí |
| `POST /api/admin/users` | Monolito | Modificado: admite el rol `AUDITOR` | `CreateManagedUserRequest` | `ADMIN` | Sí |

### 7.3. Datos: titularidad por servicio

| Servicio | Base de datos | Datos de los que es responsable |
|---|---|---|
| [...] | [...] | [...] |
| Auditoría | PostgreSQL `urbanpulse_audit`, en su propio contenedor | Registro inmutable de eventos (`audit_events`) y proyecciones de consulta (`incident_status_history`) |

### 7.4. Matriz de fallos

| Componente | Fallo | Comportamiento esperado | Cómo se prueba |
|---|---|---|---|
| [...] | [...] | [...] | [...] |
| Microservicio de auditoría | Caído o reiniciándose | El monolito sigue funcionando; los eventos se acumulan en la cola durable y se consumen al volver; el dashboard de auditoría muestra un aviso | Parar el contenedor, cambiar estados de incidencias, arrancarlo y comprobar que aparecen todos los eventos |
| Broker de mensajes | No disponible | Los eventos quedan en `outbox_events` y el publicador reintenta; el flujo de incidencias no se bloquea | Parar el broker, cambiar estados, arrancarlo y comprobar que la tabla de salida se vacía y la auditoría recibe todos los eventos |
| BD de auditoría | No disponible | El consumidor no confirma los mensajes, que siguen en la cola; el health check de la auditoría pasa a `DOWN` | Parar la BD, cambiar estados, recuperarla y comprobar que no falta ningún evento |
| Mensaje de auditoría | Duplicado o con versión de esquema desconocida | El duplicado se descarta por `eventId`; el desconocido pasa a la cola de cartas muertas tras varios reintentos, con alerta | Test de integración que publica un evento dos veces y otro con una versión no soportada |

### 7.5. Seguridad

[Identidad, autorización, secretos, fronteras de confianza y datos sensibles].

### 7.6. Privacidad y aspectos legales

[Datos personales, retención, licencias de datos y condiciones de uso de proveedores externos].

**Auditoría (F5):** los eventos solo identifican al actor por su UUID y su rol; no llevan nombre, email, IP ni contraseñas. El registro de auditoría describe la actividad de personas identificables (personal municipal y ciudadanía), así que solo lo consultan `AUDITOR` y `ADMIN`, y `GET /api/incidents/{id}/status-changes` sigue sin mostrar el actor. El plazo de retención y una posible anonimización posterior están pendientes de decidir con el cliente (D-F5-03).

### 7.7. Operación, observabilidad y despliegue

[Contenedores, configuración externa, métricas, logs estructurados, alertas y despliegue].

## 8. Registro de decisiones

| ID | Decisión | Área | Estado | ¿Requiere ADR? |
|---|---|---|---|---|
| D-ARQ-01 | Estilo de comunicación entre servicios | ARQ | Propuesta | [Sí / No] |
| D-ARQ-02 | Autenticación entre servicios y de los usuarios en los microservicios | ARQ | Propuesta | [Sí / No] |
| D-ARQ-03 | Acceso del frontend a los servicios (API Gateway) | ARQ | Propuesta | [Sí / No] |
| D-ARQ-04 | Base de datos por servicio y gestión del esquema | ARQ | Propuesta | [Sí / No] |
| D-ARQ-05 | Despliegue local, configuración externa y descubrimiento de servicios | ARQ | Propuesta | [Sí / No] |
| D-F1-01 | Alcance del dashboard frente a Explorar y Analítica, y vista por rol | F1 | Propuesta | [Sí / No] |
| D-F1-02 | Indicadores y endpoint de agregados | F1 | Propuesta | [Sí / No] |
| D-F1-03 | Carga de muchas incidencias en el mapa | F1 | Propuesta | [Sí / No] |
| D-F2-01 | Proveedor externo de imágenes | F2 | Propuesta | [Sí / No] |
| D-F2-02 | Flujo de subida, validación, miniaturas y borrado | F2 | Propuesta | [Sí / No] |
| D-F2-03 | Migración de los adjuntos actuales y comportamiento ante fallos del proveedor | F2 | Propuesta | [Sí / No] |
| D-F3-01 | Modelo de reporte ciudadano frente a incidencia normalizada | F3 | Propuesta | [Sí / No] |
| D-F3-02 | Criterio y modo de agrupación de reportes | F3 | Propuesta | [Sí / No] |
| D-F3-03 | Reportes sobre incidencias resueltas o cerradas; fusionar y separar incidencias | F3 | Propuesta | [Sí / No] |
| D-F3-04 | Trazabilidad, notificaciones y eventos de auditoría | F3 | Propuesta | [Sí / No] |
| D-F3-05 | Migración de las incidencias existentes | F3 | Propuesta | [Sí / No] |
| D-F4-01 | Datasets de Open Data Málaga seleccionados | F4 | Propuesta | [Sí / No] |
| D-F4-02 | Integración con AEMET | F4 | Propuesta | [Sí / No] |
| D-F4-03 | Base de datos propia y modelo normalizado | F4 | Propuesta | [Sí / No] |
| D-F4-04 | Planificación de la extracción y frecuencia por fuente | F4 | Propuesta | [Sí / No] |
| D-F4-05 | API que el microservicio expone al monolito | F4 | Propuesta | [Sí / No] |
| D-F4-06 | Destino de UrbanContext, ExternalObservation, los adaptadores mock y GECOR | F4 | Propuesta | [Sí / No] |
| D-F4-07 | Comportamiento ante fallos de las fuentes externas | F4 | Propuesta | [Sí / No] |
| D-F5-01 | Catálogo y esquema de los eventos de auditoría | F5 | Propuesta | Sí |
| D-F5-02 | Envío de eventos sin pérdidas | F5 | Propuesta | Sí |
| D-F5-03 | Base de datos de solo inserción | F5 | Propuesta | Sí |
| D-F5-04 | Relación con StatusChange | F5 | Propuesta | No |
| D-F5-05 | Rol AUDITOR y autorización en el microservicio | F5 | Propuesta | Sí |
| D-F5-06 | Dashboard de auditoría | F5 | Propuesta | No |
| D-RA1-01 | Formato común de paginación y endpoints afectados | RA1 | Propuesta | [Sí / No] |
| D-RA2-01 | UUID de la incidencia como clave entre servicios | RA2 | Propuesta | [Sí / No] |
| D-RA2-02 | Identificador de correlación en respuestas y logs | RA2 | Propuesta | [Sí / No] |
| D-RA3-01 | Patrones de resiliencia por componente | RA3 | Propuesta | [Sí / No] |
| D-RA3-02 | Health checks, readiness y degradación visible en la interfaz | RA3 | Propuesta | [Sí / No] |
| D-RA4-01 | Pila de observabilidad: métricas, logs estructurados y dashboards | RA4 | Propuesta | [Sí / No] |
| D-RA4-02 | Atributos de calidad, SLOs y escenarios k6 | RA4 | Propuesta | [Sí / No] |

### 8.1. Decisiones arquitectónicas derivadas

Se completa tras la validación: un enlace por cada ADR creado a partir de una decisión Aceptada o Modificada por el cliente.

| Decisión | ADR |
|---|---|
| [...] | [...] |

## 9. Plan de implementación e hitos

1. **Hito 1:** [Entrega demostrable].
2. **Hito 2:** [...].

**Dependencias entre áreas:** [...].

**Auditoría (F5):**

1. Rol `AUDITOR` y `actorId` relleno en `StatusChange` (monolito).
2. Broker en el despliegue local, tabla `outbox_events` y publicador, con los eventos de cambio de estado.
3. Microservicio de auditoría con su BD, consumo idempotente y `findIncidentHistory` paginado.
4. Resto del catálogo de eventos: asignaciones, adjuntos, cuentas y los de F3.
5. Dashboard de auditoría en el frontend y métricas del consumidor en Grafana.

**Dependencias de F5:** D-ARQ-01 (broker), D-ARQ-02 (token de acceso), D-ARQ-03 (acceso del frontend), D-RA1-01 (paginación), D-RA2-02 (`X-Request-ID`) y D-F3-04 (eventos de fusión y separación).

## 10. Estrategia de verificación

| Requisito | Prueba o experimento | Entorno y datos | Métrica y umbral | Evidencia esperada |
|---|---|---|---|---|
| RQ-... | [k6, integración, fallo inyectado] | [...] | [...] | [Informe, logs, test en CI] |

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
| Q-1 | Pregunta | ¿Cuánto tiempo se conservan los eventos de auditoría y se anonimizan después? | Diseño de la base de datos de auditoría y privacidad. | Validar con el cliente (D-F5-03). @IvanPDcode. |
| Q-2 | Pregunta | ¿Debe la auditoría mostrar el nombre y el email de quien hizo cada cambio, o basta con su UUID y su rol? | Datos personales en los eventos (7.6). | Validar con el cliente (D-F5-01). @IvanPDcode. |
| Q-3 | Pregunta | ¿Se añade un campo de prioridad a la incidencia? | Modelo de datos y filtros del panel. | Validar con el cliente (D-F1-02). @NachoGarcia15. |
| Q-4 | Pregunta | ¿Se puede fusionar una incidencia ya asignada o en curso? | Reglas de la máquina de estados. | Validar con el cliente (D-F3-03). @NachoGarcia15. |
| Q-5 | Pregunta | ¿Se importa a la auditoría el historial de `StatusChange` existente, que no tiene usuario? | Completitud del historial de auditoría. | Validar con el cliente (D-F5-04). @IvanPDcode. |

### 11.1. Problemas resueltos

| ID | Decisión final | Fecha | Dónde se discutió |
|---|---|---|---|
| — | Ninguno todavía; se completa durante la revisión y la validación. | — | — |

## 12. Revisión y resultado

- **Comentarios de revisión:** revisión interna por áreas en las PR del documento (por ejemplo, F5 en la PR [#92](https://github.com/UrbanPulseApp/TrabajoGrupoNube/pull/92), aprobada por @GregorioMerchan). La revisión del cliente se recoge en el [acta](validacion-cliente.md).
- **Resolución:** pendiente. La versión 0.1 se entrega al cliente como versión preliminar antes de la sesión de laboratorio ([#81](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/81)).
- **Decisiones registradas:** ninguna todavía; tras la validación se enlazan en 8.1.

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

- [ ] Problema y alcance delimitados.
- [ ] Requisitos y restricciones documentados, sin atribuir al enunciado requisitos que no tiene.
- [ ] Al menos dos alternativas por decisión, o justificación de por qué no las hay.
- [ ] Diagramas, datos y contratos coherentes.
- [ ] Fallos, seguridad y operación considerados en proporción al cambio.
- [ ] Criterios de aceptación verificables y plan de pruebas reproducible.
- [ ] Riesgos y cuestiones abiertas explícitos.
- [ ] Revisión técnica realizada.

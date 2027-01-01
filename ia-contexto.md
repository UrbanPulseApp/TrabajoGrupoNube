# Contexto Técnico y Arquitectónico del Proyecto — UrbanPulse (`ia-contexto.md` / `CLAUDE.md`)

> **Propósito:** Proveer a cualquier asistente de Inteligencia Artificial (Claude, GitHub Copilot, Gemini) o desarrollador del equipo una referencia permanente sobre la arquitectura, el dominio, las invariantes técnicas, el flujo de trabajo y las pautas evolutivas de **UrbanPulse**. Este documento está redactado para mantenerse vigente a lo largo de todas las iteraciones del proyecto.

---

## 1. Visión del Proyecto y Principios Rectores

* **Proyecto:** **UrbanPulse** — Plataforma cloud para la gestión inteligente de incidencias urbanas en la ciudad de Málaga.
* **Contexto Académico:** Asignatura *Desarrollo de Software en Plataformas en la Nube* (E.T.S. Ingeniería Informática — Universidad de Málaga, Prof. Eduardo Guzmán de los Riscos).
* **Propósito del Dominio:** Transformar un reporte ciudadano aislado (semáforo averiado, bache, farola apagada, árbol caído, mobiliario dañado) en una unidad de trabajo enriquecida con contexto urbano (barrio, distrito, activos municipales cercanos, tráfico, meteorología), trazable mediante auditoría de estados y susceptible de análisis territorial y documental.
* **Principios Arquitectónicos Inmutables:**
  1. **La incidencia (`Incident`) es el centro del dominio** y mantiene un ciclo de vida estrictamente auditable (`StatusChange`).
  2. **Degradación controlada (Resiliencia):** Las fuentes externas enriquecen la incidencia (`UrbanContext`, `UrbanAsset`, `ExternalObservation`), pero **nunca bloquean** su creación ni la disponibilidad del sistema si un proveedor externo falla o sufre *timeout* (se aplican valores de reserva/*fallback*).
  3. **Evolución incremental (Monolito Modular + 12-Factor App):** El núcleo parte de un monolito modular limpio (**Spring Boot + PostgreSQL + React**) con configuración externalizada por entorno. Solo se incorporan nuevos componentes de infraestructura (colas, motores de búsqueda vectorial/RAG, servicios independientes) cuando existe un problema observable, una hipótesis comprobable y un **ADR** documentado. La iteración 2 evoluciona a **monolito más microservicios** de contexto externo (F4) y de auditoría (F5), según el documento de diseño aprobado y los ADR-15 a ADR-37; hasta que se implementen, el código sigue siendo solo el monolito (ver la sección 7).
  4. **Human-in-the-Loop:** Las capacidades analíticas, predictivas o asistidas por IA apoyan la clasificación, priorización y consulta, sin sustituir la decisión humana en actuaciones municipales sensibles.
  5. **Design-First y Repo-as-Context:** Toda evolución en endpoints, modelos o arquitectura debe mantenerse sincronizada entre el código fuente, el contrato REST (`docs/api/acuerdo-api.md`), la arquitectura (`docs/architecture.md`), los diagramas C4 (`docs/diagrama-C4/`) y los registros de decisiones (`docs/adr/`).

---

## 2. Equipo y Gobernanza en GitHub

* **Repositorio Oficial:** `https://github.com/UrbanPulseApp/TrabajoGrupoNube`
* **Roles del Equipo:**
  * **Maintainer / Arquitectura:** Ignacio José García García (`NachoGarcia15`)
  * **Product Owner:** Iván Pedraza Díez
  * **Reviewers:** Gregorio Merchán Merchán (`GregorioMerchan`) y Francisco Javier Santiburcio Vicente (`JavierSantiburcio`)
  * **Tester:** Mario Merino Zapata
  * **Developers:** Todos los integrantes

### Flujo de Trabajo y Convenciones (GitHub Flow)

1. **Rama principal (`main`):** Siempre estable, compilable y protegida. No se realizan commits directos; todo cambio entra vía Pull Request revisada por al menos un Reviewer.
2. **Nomenclatura de ramas (creadas siempre desde `main`):**
   * `feature/<descripcion-corta>` — Nuevas funcionalidades.
   * `fix/<descripcion-corta>` — Corrección de errores.
   * `docs/<descripcion-corta>` — Cambios en documentación, contratos y ADRs.
   * `refactor/<descripcion-corta>` — Reestructuración interna sin cambio funcional.
   * `chore/<descripcion-corta>` — Configuración, dependencias, semillas de datos y CI/CD.
3. **Conventional Commits (Obligatorio):**
   * `feat: ...`, `fix: ...`, `docs: ...`, `refactor: ...`, `test: ...`, `chore: ...`
4. **Plantillas Oficiales del Repositorio:**
   * **Issues (`.github/ISSUE_TEMPLATE/issue-general.md`):** Título con prefijo (`[Feat]`, `[Fix]`, `[Docs]`, `[Chore]`), historia de usuario (*Como [Rol], debo [propósito], para que [beneficio] (RFXX)*), Tareas de Desarrollo, Requisitos RFXX y Definition of Done (DoD).
   * **Pull Requests (`.github/PULL_REQUEST_TEMPLATE.md`):** Descripción del cambio, checkboxes de tipo de cambio, vinculación `Closes #<numero_issue>` y verificación de compilación, tests y seguridad.
5. **Integración Continua (`.github/workflows/ci.yml`):** Valida automáticamente la compilación y suite de pruebas en cada Pull Request hacia `main`.

---

## 3. Stack Tecnológico y Organización del Monorepo

### Stack Tecnológico

* **Backend:** Java 11, Spring Boot 2.6, Spring Web, Spring Data JPA (Hibernate), Flyway (migraciones SQL versionadas en `backend/src/main/resources/db/migration`; Hibernate solo valida el esquema, ADR-19), Spring Security, SpringDoc OpenAPI (`/swagger-ui.html`), Jackson.
* **Frontend:** React, Vite (Node 20 recomendado en `.nvmrc`), React Leaflet (mapas interactivos centrados en Málaga), CSS modularizado por componente/vista con soporte de temas (`theme.css`, `ui.css`).
* **Caché:** Redis 7, solo para los indicadores del panel y prescindible (ADR-38).
* **Base de Datos:** PostgreSQL 16 (orquestada en desarrollo local mediante `docker-compose.yml`).
* **Configuración 12-Factor App:** Variables de entorno definidas en `.env` (ignorado en `.gitignore` junto con el directorio local de adjuntos) a partir de `.env.example`.

### Organización Estructural del Repositorio

    TrabajoGrupoNube/
    ├── .env.example                 # Plantilla de variables de entorno (PORT, DATABASE_URL, credenciales BD)
    ├── .gitignore                   # Excluye target/, node_modules/, .env, backend/uploads/, .idea/
    ├── CONTRIBUTING.md              # Reglas de ramas, Conventional Commits y Pull Requests
    ├── README.md                    # Visión general, stack, guía de arranque y equipo
    ├── ia-contexto.md               # Documento maestro de contexto para IAs y desarrolladores
    ├── docker-compose.yml           # PostgreSQL por defecto; perfiles app, audit, context y full (iteración 2)
    ├── docker/                      # Dockerfile común de Spring Boot, proxy Nginx y script de usuarios de BD
    ├── .github/
    │   ├── ISSUE_TEMPLATE/issue-general.md
    │   ├── PULL_REQUEST_TEMPLATE.md
    │   └── workflows/ci.yml
    ├── docs/
    │   ├── architecture.md          # Arquitectura monolítica modular y tabla de componentes
    │   ├── development.md           # Guía de instalación y ejecución en desarrollo local
    │   ├── deployment.md            # Guía de empaquetado y despliegue con Docker
    │   ├── api/acuerdo-api.md       # Contrato REST oficial (Design-First)
    │   ├── adr/                     # Registros de Decisiones de Arquitectura (índice y siguiente número en su README.md)
    │   ├── design-docs/             # Documento de diseño de la iteración y acta de validación con el cliente
    │   └── diagrama-C4/             # Diagramas C4 (.drawio y .png) niveles 1, 2 y 3; su README.md distingue lo implementado de lo aceptado
    ├── backend/
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/com/urbanpulse/
    │       │   ├── UrbanPulseApplication.java
    │       │   ├── config/          # Seguridad, PasswordEncoder, BootstrapAdmin y DatabaseDataLoader
    │       │   ├── controller/      # Controladores REST organizados por recurso
    │       │   ├── dto/             # Objetos de transferencia (*Request / *Response / ApiError)
    │       │   ├── entity/          # Entidades persistentes JPA (@Entity)
    │       │   ├── enums/           # Enumerados de dominio (Role, IncidentStatus, AssignmentStatus)
    │       │   ├── exception/       # GlobalExceptionHandler y excepciones de negocio
    │       │   ├── external/        # Patrón Adapter + servicios de contexto urbano y mocks resilientes
    │       │   ├── mapper/          # Conversores explícitos entre entidades y DTOs
    │       │   ├── outbox/          # Eventos de auditoría: tabla de salida y publicación en RabbitMQ (ADR-35)
    │       │   ├── repository/      # Repositorios Spring Data JPA y JpaSpecificationExecutor
    │       │   └── service/         # Lógica de negocio, reglas de transición y transacciones
    │       ├── main/resources/
    │       │   ├── application.properties
    │       │   └── data/            # Datasets iniciales (initial-data.json) y datos abiertos municipales (gecor/)
    │       └── test/java/com/urbanpulse/ # Suite de pruebas unitarias y de integración (MockMvc + Security)
    ├── audit-service/               # Microservicio de auditoría (F5), Maven independiente; ver su README.md
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/com/urbanpulse/audit/ # api, config, domain, exception, maintenance, messaging, pagination, repository, security, service y tracing
    │       ├── main/resources/db/migration/    # Migraciones Flyway propias (audit_events, incident_status_history)
    │       └── test/                # Tests con Testcontainers (necesitan Docker) y contratos JSON de los eventos
    └── frontend/
        ├── .nvmrc
        ├── index.html
        ├── package.json
        ├── vite.config.js
        └── src/
            ├── App.jsx
            ├── main.jsx
            ├── components/
            │   ├── dashboard/       # Filtros, indicadores y lista de trabajo del panel municipal
            │   ├── incidents/       # Tarjetas, vista previa, contexto urbano, galería, timeline, stepper y operaciones
            │   ├── layout/          # AppShell, selector de tema y menú de usuario
            │   ├── map/             # Superficie Leaflet, capas de incidencias, capa histórica y selector de coordenadas
            │   └── ui/              # Componentes base reutilizables (badges, pills, estados, iconos)
            ├── context/             # AuthContext, ThemeContext, ToastContext
            ├── lib/                 # Metadatos de categorías/estados, hooks de carga (mapa por área visible) y utilidades de UI
            ├── pages/               # Vistas principales (Exploración, Panel, Reporte, Detalle, Histórico, Analítica, Login)
            ├── services/            # Cliente HTTP centralizado (ApiClient.js) y servicios de dominio
            └── styles/              # Tokens de diseño y temas (theme.css, ui.css)

---

## 4. Arquitectura Backend y Reglas de Implementación (Java / Spring Boot)

### A. Modelo de Dominio e Identificadores

* **Estandarización UUID:** Todas las entidades principales y DTOs utilizan identificadores opacos de tipo `UUID` para evitar vulnerabilidades **IDOR** (*Insecure Direct Object Reference*) y garantizar consistencia en toda la API.
* **Entidades Centrales del Dominio:**
  * `Incident`: Núcleo del sistema y raíz del agregado de reportes, con título, descripción, categoría, estado (`IncidentStatus`), coordenadas (`latitude`, `longitude`), número de personas que la han reportado (`reportCount`) y marcas temporales (`createdAt`, `lastReportedAt`).
  * `Report`: Lo que envía cada ciudadano (ADR-25): texto, categoría, ubicación, fecha, autor (`reporterId`, solo el UUID) y cómo se vinculó a su incidencia (`ReportLinkType`). Es inmutable, no tiene estado propio y **solo se crea a través de `Incident`**, que siempre tiene al menos uno. El alta es `POST /api/reports` (`ReportService`): crea una incidencia o, si el ciudadano confirma que es el mismo problema, se suma a una existente; `POST /api/incidents` está obsoleto. Quién reporta es un dato personal: las respuestas públicas solo llevan `reportCount`.
  * `User`: Ciudadanos y personal municipal con email único, contraseña encriptada (`BCrypt`), nombre, rol (`Role`), estado activo y fecha de alta.
  * `StatusChange`: Registro histórico inmutable de cada transición de estado de una incidencia, incluyendo actor, motivo (`reason`) y marca temporal.
  * `Assignment`: Vinculación operativa temporal entre una incidencia y un departamento, equipo o técnico (`AssignmentStatus`), con notas de seguimiento.
  * `Attachment`: Metadatos de evidencias (fotografías/documentos) almacenadas fuera de la base relacional: las imágenes nuevas en Cloudinary (ADR-15) y los PDF y adjuntos antiguos en disco (`backend/uploads/`, configurable), con nombres basados en UUID. `AttachmentUploadReservation` reserva el cupo de cada carga de imagen y permite conciliar las fallidas.
  * `UrbanContext`, `UrbanAsset` y `ExternalObservation`: Información contextual georreferenciada de Málaga (barrio, distrito, mobiliario/infraestructura cercana, meteorología y tráfico).
  * `Notification`: Avisos dirigidos a usuarios (`recipientId`) derivados de eventos relevantes del ciclo de vida.

### B. Máquina de Estados e Invariantes de Negocio

* **Transiciones Permitidas (`IncidentStatus`):**
  * La fuente de verdad es `IncidentStatus.canTransitionTo`; este listado y `acuerdo-api.md` deben coincidir con él.
  * `REPORTED` -> `VALIDATED` | `REJECTED` (el rechazo exige motivo, `reason`)
  * `VALIDATED` -> `ASSIGNED` | `REJECTED` (el rechazo exige motivo, `reason`)
  * `REPORTED` y `VALIDATED` -> `MERGED`, solo al fusionarla en otra incidencia (`IncidentGroupingService.merge`); `PATCH /api/incidents/{id}` lo rechaza con `422`.
  * `ASSIGNED` -> `IN_PROGRESS` | `VALIDATED`
  * `IN_PROGRESS` -> `RESOLVED`
  * `RESOLVED` -> `CLOSED` | `REOPENED`
  * `REOPENED` -> `ASSIGNED` | `IN_PROGRESS`
  * `REJECTED`, `CLOSED` y `MERGED` son estados finales (`IncidentStatus.isFinal`).
  * A `ASSIGNED` solo se llega creando una asignación (`AssignmentService.create`); `PATCH /api/incidents/{id}` lo rechaza con `422`. `ASSIGNED` -> `VALIDATED` cancela la asignación activa en la misma transacción.
* **Invariantes Operativas:**
  * **Asignaciones:** Solo se admite **una asignación activa simultánea** por incidencia, y únicamente cuando la incidencia se encuentra en estado `VALIDATED` o `REOPENED`. El técnico es opcional y debe ser un usuario activo con rol `TECHNICIAN`; el formulario los obtiene de `GET /api/technicians` (`OPERATOR` y `ADMIN`, solo `id` y nombre). Tanto operadores/administradores como el técnico asignado (`TECHNICIAN`) pueden actualizar el progreso y las notas técnicas mediante `PATCH /api/incidents/{incidentId}/assignments/{assignmentId}`.
  * **Evidencias (`Attachment`):** Validación estricta de tipos MIME permitidos (`JPEG`, `PNG`, `WEBP`, `PDF`), tamaño máximo por archivo (10 MB) y límite máximo de archivos por incidencia (4), protegiendo el almacenamiento frente a *path traversal*.
  * **Agrupación de reportes (ADR-26):** un reporte solo se puede sumar a una incidencia activa (`IncidentStatus.isActive`, incluye `REOPENED`), de la misma categoría y dentro del radio `REPORT_GROUPING_RADIUS_METERS` (50 m por defecto). La regla está en `ReportGroupingCriterion` y nada se agrupa sin confirmación de una persona. El frontend no guarda ningún radio propio. La incidencia se bloquea (`findByIdForUpdate`) al sumar un reporte, cambiar su estado o asignarla. Un reporte para una incidencia fusionada se añade a la principal.
  * **Fusionar y separar (ADR-27, `IncidentGroupingService`):** los reportes solo se mueven con `Incident.absorb` e `Incident.moveReportsTo`, junto con sus evidencias y en una sola transacción. `Incident` lleva `@Version`: si otra operación cambió antes alguna de las incidencias, la segunda recibe `409 CONCURRENT_MODIFICATION`. Una fusionada conserva su historial, apunta a la principal con `mergedIntoIncidentId` y queda fuera por defecto de listados, mapa y totales: toda consulta nueva debe excluir `MERGED`. Las sugerencias (`GroupingSuggestionService`) se calculan al consultarlas y solo se guardan los descartes (`grouping_dismissals`).
  * **Cálculo Espacial:** Las consultas de proximidad (vinculación de `UrbanAsset` cercanos y detección preventiva de duplicados en `/api/incidents/duplicates`) aplican prefiltrado por *bounding box* seguido de cálculo métrico mediante la fórmula de **Haversine**.
  * **Paginación (ADR-20, `com.urbanpulse.pagination.PageParameters`):** los listados que crecen sin límite (`GET /api/incidents`, asignaciones de una incidencia, notificaciones de un usuario y técnicos activos) devuelven el `Page` de Spring con `page` desde 0 y `size` 1-100 (por defecto 20), con `id` como último criterio de orden. Todo listado nuevo debe construir su `Pageable` con `PageParameters.of`. Las capas de mapa (`/api/incidents/map`, `/api/opendata/incidents`) no se paginan: se limitan con `limit` (máximo 5.000) e informan del recorte.
  * **Eventos de auditoría (ADR-34 y ADR-35, `com.urbanpulse.outbox`):** todo cambio de estado de una incidencia guarda su `StatusChange` y su evento en `outbox_events` en la misma transacción, con `AuditEventPublisher.record`. Nunca se llama al broker desde un servicio: lo hace después `OutboxRelay`, así que la caída de RabbitMQ no afecta al flujo de incidencias. Los eventos no llevan nombres, correos ni contraseñas, y su formato es un contrato con `audit-service` (`acuerdo-api.md`).
  * **Filtros comunes (ADR-23, `IncidentFilterRequest`):** la lista (`GET /api/incidents`) y el mapa (`GET /api/incidents/map`) reciben los mismos filtros. `IncidentFilterResolver` los valida y normaliza, y `IncidentSpecifications.matching` es el **único** sitio donde se traducen a consulta: un filtro nuevo o un estado oculto por defecto se añade ahí. `assignedToMe` usa siempre el usuario de la sesión.
  * **Indicadores del panel (ADR-23, `DashboardSummaryCalculator`):** `GET /api/dashboard/summary` (`OPERATOR`, `TECHNICIAN` y `ADMIN`) agrega en la base de datos con la misma `Specification` que la lista y el mapa. `created`, `resolved` y los tiempos medios ignoran el filtro de estado y usan la fecha del hecho; solo cuentan la primera validación y la primera resolución. `myAssignments` solo se rellena para `TECHNICIAN`. El resultado se guarda en Redis (`com.urbanpulse.cache`, ADR-38): la clave lleva todos los filtros y el UUID del técnico, y un *listener* JPA de `Incident` y `Assignment` lo invalida tras el commit. Un filtro nuevo debe añadirse a `DashboardCacheKeyGenerator`, y una modificación masiva con SQL o JPQL debe vaciar la caché.
  * **Mapa por área visible (ADR-24):** `GET /api/incidents/map` responde `items`, `totalInBounds` y `truncated`, sin `description`. En el frontend se pide con `useMapIncidents`, y si `truncated` es `true` hay que avisar del recorte.
  * **Datos Abiertos Históricos:** Ingesta local desde `backend/src/main/resources/data/gecor/` (coordenadas WGS84 EPSG:4326 con `LONGITUD` y `LATITUD`) para visualización y análisis histórico sin depender de disponibilidad de red externa.

### C. Seguridad, RBAC y Manejo Global de Errores

* **Roles (`com.urbanpulse.enums.Role`):** `CITIZEN`, `OPERATOR`, `TECHNICIAN`, `ADMIN`, `ANALYST`, `AUDITOR`.
* **Autenticación y Sesión:** Basada en cookies HTTP gestionadas por Spring Security (`AuthController`: `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me`). Los endpoints de autenticación JSON ignoran la verificación CSRF para evitar bloqueos 403 en las transiciones de sesión de la SPA React.
* **Acceso rápido por rol (`DemoLoginController`, `DemoAccountService`, ADR-12):** solo existe con `URBANPULSE_DEMO_LOGIN_ENABLED=true` (desactivado por defecto; nunca en un despliegue accesible desde fuera, porque permite entrar como `ADMIN` sin contraseña). `GET /api/auth/demo-accounts` devuelve los roles y `POST /api/auth/demo-login` (con CSRF) abre la sesión con la primera cuenta de ese rol en `initial-data.json`; las que falten se crean al arrancar. Todo inicio de sesión abre la sesión con `SessionOpener`.
* **Tokens para los microservicios (`com.urbanpulse.security.token`, ADR-17):** el monolito firma JWT RS256 de 5 minutos con `JWT_PRIVATE_KEY`. `POST /api/auth/tokens` emite tokens de usuario (audiencia `urbanpulse-audit`, solo `AUDITOR`/`ADMIN`); `ServiceTokenProvider` emite el token técnico para F4 (`urbanpulse-context`, `scope=context:read`). Los microservicios validan con la clave pública siguiendo `JwtValidation`. Nunca registrar tokens en logs ni guardarlos fuera de memoria en el navegador.
* **Desacoplamiento de Beans:** El bean `PasswordEncoder` (`BCryptPasswordEncoder`) reside en `PasswordConfig.java` para prevenir dependencias circulares entre `SecurityConfiguration` y `UserService`.
* **Rutas exactas:** `WebMvcConfiguration` desactiva la coincidencia con barra final, porque las reglas de `SecurityConfiguration` se definen sobre la ruta exacta. `TrailingSlashAuthorizationTest` lo comprueba en todos los endpoints de `/api`.
* **Separación Estricta DTO vs. Entidad:** Ningún controlador puede recibir o devolver entidades JPA directamente; toda entrada/salida pasa por DTOs explícitos (`*Request` / `*Response`).
* **Trazabilidad de Errores (`GlobalExceptionHandler`):** Toda excepción controlada o de validación devuelve el DTO `ApiError` estandarizado; su `requestId` coincide con la cabecera `X-Request-ID`.
* **Correlación de peticiones (`com.urbanpulse.tracing`, ADR-21):** `RequestIdFilter` (primer filtro, antes de Spring Security) acepta el `X-Request-ID` entrante si cumple `^[A-Za-z0-9._-]{1,64}$` o genera un UUID, y lo deja en la cabecera de **todas** las respuestas, en el atributo de petición y en el MDC (`requestId`). Leerlo siempre con `RequestId.from(request)` o `RequestId.current()`, nunca generar otro. Los `RestTemplate` creados con `RestTemplateBuilder` lo reenvían solos.

---

## 5. Arquitectura Frontend (React + Vite)

* **Gestión de Estado Global (`frontend/src/context/`):**
  * `AuthContext.jsx`: Sesión activa, rol del usuario y renderizado condicional según permisos.
  * `ThemeContext.jsx`: Alternancia de tema claro/oscuro (`ThemeToggle.jsx` + `theme.css`).
  * `ToastContext.jsx`: Sistema de notificaciones visuales en interfaz.
* **Patrones de Interfaz y Red:**
  * **Capa HTTP Unificada (`frontend/src/services/`):** Todas las peticiones al backend pasan por `ApiClient.js` y los servicios de dominio (`AuthService.js`, `IncidentService.js`, `ReportService.js`, `GroupingService.js`), enviando siempre `credentials: 'include'` y parseando errores `ApiError`.
  * **Panel municipal (`DashboardPage.jsx`, `/panel`, ADR-23):** solo para `isStaff`. Indicadores, mapa y lista reciben los mismos filtros de `usePanelFilters`, que los guarda en la URL y aplica los valores por defecto de cada rol. Cada zona pide sus datos y falla por separado.
  * **Prevención de Condiciones de Carrera:** Las vistas de listado y filtrado dinámico (`ExplorePage.jsx`) cancelan peticiones en vuelo obsoletas mediante `AbortController`.
  * **Flujos Clave de Usuario:** Exploración sobre mapa de Málaga (`MapSurface.jsx`), reporte geolocalizado en el que el ciudadano dice si es uno de los problemas ya avisados cerca, con subida en dos fases (`ReportPage.jsx` + `PickerMap.jsx`), gestión operativa adaptada al rol (`IncidentDetailPage.jsx` + `IncidentOperations.jsx`), revisión de duplicadas, fusión y separación para `OPERATOR` y `ADMIN` (`IncidentGrouping.jsx`), consulta de histórico abierto (`HistoricPage.jsx`) y analítica territorial (`AnalyticsPage.jsx`).

---

## 6. Ejecución y Verificación en Desarrollo Local

**Para mostrar o probar la aplicación entera** (todo en Docker, en `http://localhost:8000`):

        docker compose --profile app up -d --build

**Para programar y hacer pruebas:**

1. **Levantar PostgreSQL 16 con Docker Compose:**

        docker compose up -d postgres

2. **Arrancar el Backend (Spring Boot en `http://localhost:8080`, Swagger UI en `/swagger-ui.html`):**

        cd backend
        mvn spring-boot:run

3. **Arrancar el Frontend (Vite en `http://localhost:5173`):**

        cd frontend
        npm install
        npm run dev

4. **Ejecutar la suite de pruebas antes de abrir Pull Request:**

        cd backend
        mvn clean verify

---

## 7. Pautas para la Evolución Futura del Sistema

### Iteración 2: decisiones aceptadas y pendientes de implementar

El cliente aprobó el diseño el 2026-12-01. La implementación se sigue en la épica [#135](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/135) y el índice de decisiones está en `docs/adr/README.md`. Lo que sigue es el objetivo, no el estado actual del código, salvo las imágenes en Cloudinary (ADR-15), la emisión de tokens del monolito (ADR-17, sección 4.C), los reportes ciudadanos con su alta (ADR-25 y ADR-26, secciones 4.A y 4.B), las sugerencias al operador con la fusión y la separación (ADR-27, sección 4.B; faltan el historial de vínculos, las notificaciones y sus eventos, [#119](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/119)), el proxy de entrada y el broker (ADR-16 y ADR-18) y el microservicio de auditoría (`audit-service/`, ADR-36 y ADR-37; falta el dashboard, [#131](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/131)) con la tabla de salida que le envía `IncidentReported` e `IncidentStatusChanged` (ADR-35, sección 4.B; faltan los demás eventos del catálogo de ADR-34), que ya están implementados:

* **Servicios:** el monolito conserva el dominio de incidencias y la sesión; se añaden los microservicios de contexto externo (F4) y de auditoría (F5), cada uno con su propia base de datos PostgreSQL y sus migraciones (ADR-19, ADR-30 y ADR-36). No se comparten tablas, claves foráneas ni entidades entre servicios.
* **Comunicación:** REST síncrono del monolito a F4 (ADR-31) y eventos durables hacia F5 mediante tabla de salida y broker (ADR-16, ADR-34 y ADR-35). Un proxy de entrada da al frontend un único origen (ADR-18).
* **Seguridad:** la sesión sigue en el monolito; los microservicios validan tokens firmados (ADR-17) y la auditoría solo la consultan `AUDITOR` y `ADMIN` (ADR-37).
* **Dominio:** el reporte ciudadano (`Report`) se separa de la incidencia normalizada, con fusión y separación y el estado final `MERGED` (ADR-25 a ADR-27). El panel de operadores y técnicos usa el mapa por área visible (ADR-23 y ADR-24).
* **Calidad:** paginación común (ADR-20), `X-Request-ID` en todas las respuestas, llamadas, eventos y logs (ADR-21) y resiliencia por componente (ADR-22).

Cuando una PR implemente una de estas decisiones, debe actualizar en la misma PR la parte correspondiente de este documento, `docs/architecture.md`, los diagramas C4 y `docs/api/acuerdo-api.md`.

### Directrices generales

Al incorporar nuevas capacidades en siguientes fases del proyecto (como notificaciones activas en tiempo real, gestión documental normativa `KnowledgeDocument`, asistencia inteligente / RAG, o modelos predictivos de correlación histórica y *hotspots*), se deben respetar estas directrices:

1. **Documentar antes o en paralelo:** Los cambios significativos se proponen primero en un documento de diseño (`docs/design-docs/`, ver su `README.md`) que valida el cliente; las decisiones aceptadas se registran después como ADR. Crear un nuevo registro en `docs/adr/`, con el siguiente número libre de su índice (`docs/adr/README.md`), justificando la decisión arquitectónica, actualizar `docs/api/acuerdo-api.md` y sincronizar los diagramas C4 si aparecen nuevos contenedores o componentes significativos.
2. **Mantener la resiliencia (RF26):** Cualquier integración con modelos de IA, motores vectoriales o APIs externas debe ejecutarse con aislamiento de fallos (`try-catch`, *timeouts* acotados y *fallbacks*) para no degradar nunca el flujo principal de incidencias.
3. **Preservar la simplicidad modular:** Reutilizar el paquete `com.urbanpulse.external` (patrón Adapter) y las entidades/servicios existentes antes de introducir infraestructura distribuida compleja.

---

## 8. Reglas Directas para Asistentes de IA

1. **Respeta las convenciones del código existente:** Mantén la jerarquía de paquetes `com.urbanpulse.*`, no introduzcas Lombok (las entidades y DTOs usan constructores, getters y setters explícitos) y conserva `UUID` en todas las entidades y contratos.
2. **Seguridad y permisos coherentes:** Cualquier nuevo endpoint o cambio de permisos debe reflejarse simultáneamente en `SecurityConfiguration.java` (backend) y en los controles de visibilidad por rol en React (frontend).
3. **Sincronización Full-Stack:** Si modificas un DTO, entidad o ruta REST en Spring Boot, actualiza en la misma intervención el servicio correspondiente en `frontend/src/services/`, los componentes afectados y `docs/api/acuerdo-api.md`.
4. **Cobertura de pruebas:** Acompaña los cambios en lógica de negocio o seguridad del backend con tests en `backend/src/test/java/com/urbanpulse/` usando `MockMvc` y `@WithMockUser`.
5. **Idioma y estilo:** Responde siempre en español; escribe el código, nombres de clases, variables y métodos en inglés, y redacta los mensajes de commit siguiendo **Conventional Commits** (`feat: ...`, `fix: ...`, `docs: ...`, `refactor: ...`, `test: ...`, `chore: ...`).

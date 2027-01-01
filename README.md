# 🏙️ UrbanPulse

Plataforma inteligente para la gestión, seguimiento y resolución de incidencias en infraestructuras urbanas.

[![CI: Java con Maven](https://github.com/UrbanPulseApp/TrabajoGrupoNube/actions/workflows/ci.yml/badge.svg)](https://github.com/UrbanPulseApp/TrabajoGrupoNube/actions/workflows/ci.yml)

---

## ¿Qué es UrbanPulse?

**UrbanPulse** es una solución integral diseñada para conectar a los ciudadanos con la administración pública municipal. Permite reportar desperfectos en la vía pública (calzadas, iluminación, mobiliario urbano), gestionarlos mediante flujos de trabajo validados y asignar tareas de mantenimiento a técnicos especializados en tiempo real.

La plataforma enriquece cada reporte con contexto urbano de la ciudad de Málaga (barrio, distrito, clima, tráfico y activos físicos cercanos), aplicando una estrategia de **degradación controlada**: si una fuente externa falla, el registro y la consulta nunca se bloquean.

---

## Estado del proyecto y alcance

Este repositorio contiene la **versión inicial funcional (MVP)** de UrbanPulse. Cubre el flujo completo de registro de incidencias, enriquecimiento con contexto urbano, seguimiento del ciclo de vida, asignaciones, evidencias, analítica básica y notificaciones.

Queda **fuera del alcance** de esta versión (visión futura del producto, no implementada):

- **Asistencia inteligente y RAG** (RF20): clasificación, priorización, resumen y recomendación basada en normativa mediante *Generación Aumentada por Recuperación*.
- **Modelos predictivos, detección de *hotspots* y correlación histórica** (RF17, RF25).
- **Informes exportables y análisis zonal avanzado** (RF19).
- **Recuperación de contraseña y verificación de correo**.

La arquitectura parte de un **monolito sencillo** y solo se incorporan nuevos componentes ante un problema observable y una decisión arquitectónica documentada.

La **iteración 2** está en implementación: panel para operadores y técnicos e imágenes en Cloudinary (ya disponibles), unificación de reportes ciudadanos y microservicios de contexto externo y de auditoría. El diseño está aprobado por el cliente y el avance se sigue en la épica [#135](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/135).

---

## Características principales

- **Gestión de incidencias**: creación, consulta y seguimiento completo del ciclo de vida, modelado como una **máquina de estados** (`REPORTED → VALIDATED → ASSIGNED → IN_PROGRESS → RESOLVED → CLOSED`, con `REJECTED`, `REOPENED` y `MERGED`), con historial auditado de transiciones.
- **Mapa de incidencias**: los avisos de la zona visible, con color por estado e icono por categoría; al pulsar uno se abre su ficha.
- **Ficha de cada incidencia**: página propia y enlazable con progreso, evidencias, historial, contexto urbano y avisos cercanos.
- **Geolocalización**: ubicación de avisos en mapa con coordenadas, barrio y distrito.
- **Mapa histórico de Málaga**: visualiza incidencias municipales resueltas publicadas por GECOR en Open Data Málaga (conjunto 2026, servido desde un CSV local del backend), con filtros por año, categoría y texto.
- **Búsqueda, filtros, ordenación y paginación**: por estado, categoría, texto libre y rango de fechas, con paginación en servidor para evitar sobrecargar el cliente.
- **Detección de duplicados**: identificación de posibles incidencias repetidas por proximidad geográfica y categoría, con fusión y separación por el operador.
- **Evidencias**: el backend valida y reenvía imágenes JPG/PNG/WEBP a Cloudinary; PDF y adjuntos históricos permanecen en almacenamiento local. Límite efectivo de 10 MB y cuatro evidencias, contando cargas pendientes.
- **Asignaciones**: flujo para asignar y cerrar trabajos municipales a departamentos y técnicos.
- **Contexto urbano enriquecido**: geocodificación, variables ambientales (clima) y estado del tráfico, con *fallbacks* documentados ante indisponibilidad.
- **Cuentas y permisos**: registro ciudadano, inicio/cierre de sesión y autorización por rol (`CITIZEN`, `OPERATOR`, `TECHNICIAN`, `ADMIN`, `ANALYST`, `AUDITOR`).
- **Panel municipal**: indicadores, mapa y lista de trabajo con los mismos filtros, para operadores, técnicos y administradores. El técnico ve primero lo que tiene asignado.
- **Analítica**: indicadores y métricas territoriales para operadores, administradores y analistas.
- **Notificaciones**: avisos asociados a la operación municipal.
- **Tratamiento resiliente de errores**: respuestas de API estandarizadas (`ApiError`) con trazabilidad mediante UUID (`requestId`), sin exponer trazas internas.

---

## Tecnologías utilizadas y para qué

| Tecnología | Para qué se utiliza |
| :--- | :--- |
| **Java 11 + Spring Boot 2.6** | Backend (API REST): expone los endpoints y aloja la lógica de negocio, validaciones y seguridad. |
| **Spring Data JPA / Hibernate** | Capa de persistencia: mapea el modelo de dominio y ejecuta las consultas sobre PostgreSQL. |
| **Spring Security** | Autenticación, autorización por roles, contraseñas con BCrypt, sesiones `HttpOnly` y protección CSRF. |
| **springdoc-openapi (OpenAPI 3 / Swagger UI)** | Genera y expone la especificación OpenAPI del contrato REST. |
| **React + Vite** | Frontend (SPA): interfaz de usuario para ciudadanos, operadores y técnicos. |
| **Leaflet + react-leaflet** | Visualización interactiva de incidencias y capas urbanas sobre el mapa. |
| **Open Data Málaga (GECOR)** | Histórico anual de incidencias resueltas con coordenadas EPSG:4326; se consulta desde el backend y se muestra separado del flujo operativo de UrbanPulse. |
| **PostgreSQL 16** | Base de datos relacional: persistencia de usuarios, incidencias, asignaciones y adjuntos. |
| **Cloudinary Java SDK** | Almacenamiento y entrega de imágenes; el backend aplica límites antes de subir y solo sus metadatos se guardan en PostgreSQL. |
| **Docker & Docker Compose** | Levanta PostgreSQL o, con el perfil `app`, toda la aplicación de forma reproducible en cualquier entorno. |
| **GitHub Actions** | Integración continua (CI): compila y ejecuta las pruebas en cada Pull Request. |

---

## Arquitectura

UrbanPulse se diseña como una **aplicación monolítica modular** en capas (*controller → service → repository*), con un Backend REST en Spring Boot, un Frontend SPA en React y una base de datos PostgreSQL orquestada con Docker. En la iteración 2 ese monolito se mantiene como núcleo y se le añaden dos microservicios con base de datos propia; [docs/architecture.md](docs/architecture.md) separa lo implementado de lo aceptado.

La arquitectura se documenta siguiendo el modelo **C4** (Contexto, Contenedores, Componentes) y las decisiones relevantes se registran como **ADR** (*Architecture Decision Records*). Consulta los [diagramas](docs/diagrama-C4/README.md) y el [índice de ADR](docs/adr/README.md).

---

## Diseño de la API REST

La API sigue una estrategia **design-first**: rutas centradas en recursos en plural (`/api/incidents`, `/api/users`), uso de métodos HTTP semánticos (`GET`, `POST`, `PATCH`), DTOs separados de las entidades de persistencia, códigos de estado HTTP correctos y un formato de error unificado (`ApiError`).

El contrato completo de endpoints, permisos y códigos de error está en [docs/api/acuerdo-api.md](docs/api/acuerdo-api.md).

---

## Principios y buenas prácticas aplicadas

El desarrollo sigue las recomendaciones de **Twelve-Factor App** y las guías de diseño de APIs REST:

- **Configuración fuera del código**: los secretos y parámetros por entorno viven en variables de entorno (`.env`), nunca en el código fuente. Se versiona `.env.example`, no `.env`.
- **Dependencias explícitas**: todas las dependencias se declaran en `pom.xml` (Maven) y `package.json` (npm).
- **Servicios externos como recursos conectados**: la base de datos se configura mediante URL de conexión intercambiable (`DATABASE_URL`).
- **Autenticación por sesión**: la aplicación usa sesión web (`HttpSessionSecurityContextRepository`); la cookie `HttpOnly` transporta el identificador de sesión, cuyo estado se conserva en el servidor.
- **Build, release, run separados**: la construcción y las pruebas se ejecutan en CI (GitHub Actions), no "a mano" en el servidor.
- **Diseño REST**: recursos en plural, DTOs, errores estandarizados y paginación/filtrado/ordenación.
- **Colaboración**: GitHub Flow con ramas `feature/`, `fix/`, `docs/`, `chore/` y *Conventional Commits* (ver [CONTRIBUTING.md](CONTRIBUTING.md)).

---

## Puesta en marcha

Hay dos formas de encender la aplicación, según para qué la quieras:

| Quiero… | Qué se ejecuta | Abrir |
|---|---|---|
| **[Mostrarla o probarla entera](#mostrar-la-aplicación-todo-en-docker)** | Todo en Docker, con un solo comando | http://localhost:8000 |
| **[Programar y hacer pruebas](#programar-y-hacer-pruebas)** | Solo la base de datos en Docker; backend y frontend en tu equipo | http://localhost:5173 |

**Antes de empezar (una sola vez):** con Git y Docker instalados, y Docker en marcha:

```bash
git clone https://github.com/UrbanPulseApp/TrabajoGrupoNube.git
cd TrabajoGrupoNube
cp .env.example .env
```

### Mostrar la aplicación (todo en Docker)

Desde la raíz del proyecto:

```bash
docker compose --profile app up -d --build
```

Abre http://localhost:8000. La primera vez tarda más, porque descarga las dependencias.

Para apagarla sin perder los datos:

```bash
docker compose --profile app down
```

Tras cambiar código o actualizar `main`, repite el primer comando: `--build` reconstruye la aplicación.

### Programar y hacer pruebas

Necesitas además Java 11, Maven 3.8+ y Node.js 18+. Abre una terminal en la raíz del proyecto para cada parte:

```bash
# 1. Base de datos
docker compose up -d postgres

# 2. Backend (http://localhost:8080). También puedes ejecutar UrbanPulseApplication desde el IDE.
cd backend
mvn spring-boot:run

# 3. Frontend (http://localhost:5173), en otra terminal
cd frontend
npm install
npm run dev
```

Los cambios del frontend se ven al guardar; los del backend, al reiniciarlo. Para apagarlo todo, pulsa `Ctrl+C` en el backend y el frontend, y ejecuta `docker compose down`.

Con la base de datos encendida, los tests del backend se ejecutan con `mvn test` desde `backend/`.

### Ten en cuenta

- **Los dos modos usan la misma base de datos.** Apaga uno antes de encender el otro.
- **No añadas `-v` a `docker compose down`**: borra los datos.
- **Cuentas de prueba:** si la base de datos está vacía, el backend carga los usuarios e incidencias de [`initial-data.json`](backend/src/main/resources/data/initial-data.json), con una cuenta por rol.

La configuración, el resto de perfiles de Docker y la solución de problemas están en la [Guía de Desarrollo](docs/development.md); las imágenes, en la [Guía de Despliegue](docs/deployment.md).

---

## Cómo contribuir

Revisa [CONTRIBUTING.md](CONTRIBUTING.md) para las reglas de ramas, *Conventional Commits* y *Pull Requests*.

---

## Documentación del repositorio

- [Arquitectura del Sistema](docs/architecture.md): estructura general, componentes y modelo C4.
- [Diseño de la API REST](docs/api/acuerdo-api.md): contrato de endpoints, códigos HTTP y formato de errores.
- [Decisiones de Arquitectura (ADRs)](docs/adr/README.md): índice y registro formal de decisiones técnicas.
- [Documento de Diseño](docs/design-docs/): diseño aprobado de la iteración 2 y acta de validación con el cliente.
- [Guía de Desarrollo Local](docs/development.md): requisitos, instalación y ejecución de pruebas.
- [Guía de Despliegue](docs/deployment.md): empaquetado y ejecución con Docker.

---

## Equipo del proyecto

- **Maintainer:** Ignacio José García García (Nacho)
- **Product Owner:** Iván Pedraza Díez
- **Tester:** Mario Merino Zapata
- **Reviewers:** Gregorio Merchan Merchan y Francisco Javier Santiburcio Vicente
- **Developers:** Todos los integrantes

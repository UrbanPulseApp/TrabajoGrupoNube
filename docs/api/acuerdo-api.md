# Diseño de API REST - UrbanPulse

La API entrega JSON, utiliza DTOs y responde con el formato común `ApiError`. Las fechas aceptan ISO-8601. Las operaciones de escritura usan **sesión web (cookie `HttpOnly`)** y requieren el **token CSRF**, salvo `POST /api/auth/login` y `POST /api/auth/logout`, que están exentos. Todas las entidades principales (`Incident`, `User`, `Assignment`, `Attachment`, `StatusChange`, `Notification`) se identifican mediante **`UUID` opacos** ([ADR-10](../adr/ADR-10-estandarizacion-identificadores-uuid-idor.md)).

## 0. Principios generales

* **REST antes que REST-like:** no se usan verbos en la ruta (`/getIncidents`, `/createIncident` son incorrectos); la acción la expresa el método HTTP.
* **Interfaz uniforme:** mismo patrón predecible para todos los recursos (`GET`, `POST`, `PATCH` sobre `/recurso` y `/recurso/{id}`).
* **Autenticación por sesión:** la API usa **sesión web (cookie `HttpOnly`)** y **protección CSRF**.
* **Separación cliente/servidor** y **sistema por capas**.
* **DTOs como frontera:** nunca se exponen entidades de persistencia ni datos sensibles en respuestas públicas.

## 1. Convención de rutas

* Todas las rutas cuelgan del prefijo **`/api`** (p. ej. `/api/incidents`).
* Representan recursos mediante sustantivos en plural; la operación la indica el método HTTP.
* Las rutas no terminan en `/`: `/api/incidents/` no equivale a `/api/incidents` y responde como una ruta inexistente. Las reglas de permisos se definen sobre la ruta exacta.
* Un cambio compatible (añadir un campo opcional o un endpoint nuevo) no rompe a los clientes existentes y no requiere revisar el contrato.
* Un cambio incompatible (renombrar o eliminar campos, cambiar tipos o reglas de validación) obliga a revisar y actualizar este contrato.


## 2. Autenticación y cuentas

| Método y ruta | Acceso | Función |
|---|---|---|
| `GET /api/auth/csrf` | Público | Obtiene el token que debe enviarse como `X-XSRF-TOKEN` en operaciones de escritura. |
| `POST /api/auth/login` | Público (sin CSRF) | Inicia sesión con correo y contraseña y devuelve el perfil sin contraseña. |
| `GET /api/auth/demo-accounts` | Público, solo con el acceso rápido activado | Roles disponibles en el acceso rápido (ver más abajo). |
| `POST /api/auth/demo-login` | Público + CSRF, solo con el acceso rápido activado | Inicia sesión con la cuenta de prueba de un rol y devuelve el perfil sin contraseña. |
| `GET /api/auth/me` | Sesión iniciada | Devuelve el perfil de la sesión actual. |
| `POST /api/auth/logout` | Sesión iniciada (sin CSRF) | Cierra la sesión, invalida la sesión y borra las cookies `JSESSIONID` y `XSRF-TOKEN`. Devuelve `204`. |
| `POST /api/users` | Público + CSRF | Registra una cuenta ciudadana con identificador `UUID`. El cliente no puede elegir su rol. |
| `POST /api/admin/users` | `ADMIN` + CSRF | Crea cuentas con rol municipal. |
| `POST /api/auth/tokens` | Sesión iniciada + CSRF | Emite un token de acceso de 5 minutos para un microservicio (ver más abajo). |

Las contraseñas se guardan con **BCrypt**. La cookie de sesión es **`HttpOnly`**; la cookie `XSRF-TOKEN` permite al frontend adjuntar el token CSRF. El primer administrador se crea al iniciar el backend cuando están definidas `URBANPULSE_ADMIN_EMAIL` y `URBANPULSE_ADMIN_PASSWORD`. No se usan credenciales predeterminadas.

### Acceso rápido por rol (solo desarrollo o demostraciones)

Permite entrar con una cuenta de prueba de cada rol sin escribir credenciales ([ADR-12](../adr/ADR-12-autenticacion-multirol-bcrypt-rbac.md), [#148](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/148)). Está **desactivado por defecto** y se activa con `URBANPULSE_DEMO_LOGIN_ENABLED=true`. **No lo actives en un despliegue accesible desde fuera**: permite entrar como `ADMIN` sin contraseña.

```
GET /api/auth/demo-accounts

HTTP/1.1 200 OK
[ { "role": "CITIZEN" }, { "role": "OPERATOR" }, { "role": "TECHNICIAN" }, { "role": "ADMIN" }, { "role": "ANALYST" }, { "role": "AUDITOR" } ]

POST /api/auth/demo-login
{ "role": "AUDITOR" }
```

* `POST /api/auth/demo-login` abre la misma sesión que `POST /api/auth/login` y devuelve el mismo `UserResponse`.
* La cuenta de cada rol es la primera cuenta activa de ese rol en `initial-data.json`. Solo se ofrece si en la base de datos sigue activa y con ese rol.
* **Errores:** rol no válido → `400`; sin rol → `422` (validación); rol sin cuenta disponible → `404`; sin token CSRF → `403`.
* **Desactivado:** los dos endpoints no existen y responden `404` (el `POST` sin token CSRF responde `403`, como cualquier otra escritura).

### Tokens de acceso para los microservicios

Los microservicios no aceptan la cookie de sesión. La SPA cambia su sesión por un **JWT RS256 de 5 minutos** para una audiencia concreta ([ADR-17](../adr/ADR-17-autenticacion-entre-servicios.md), [#111](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/111)) y lo envía como `Authorization: Bearer <token>`.

```
POST /api/auth/tokens
{ "audience": "urbanpulse-audit" }

HTTP/1.1 200 OK
Cache-Control: no-store
{
  "accessToken": "eyJ...",
  "tokenType": "Bearer",
  "expiresIn": 300,
  "expiresAt": "2026-12-18T10:05:00Z",
  "audience": "urbanpulse-audit"
}
```

| Audiencia | Quién la obtiene | Servicio que la acepta |
|---|---|---|
| `urbanpulse-audit` | `AUDITOR`, `ADMIN` | Auditoría (F5), `/api/audit/**` |
| `urbanpulse-context` | Nunca un usuario: solo el monolito, como identidad técnica (`scope=context:read`) | Contexto externo (F4) |

* **Errores:** audiencia vacía → `422` (validación); audiencia desconocida → `400`; rol sin permiso para esa audiencia → `403 FORBIDDEN`; sin sesión → `401`; monolito sin clave de firma configurada → `503 TOKEN_ISSUING_UNAVAILABLE`.
* **Contenido:** `iss=urbanpulse-monolith`, `aud`, `sub` (UUID del usuario), `role`, `iat`, `exp` y `jti`. No incluye correo ni nombre.
* **Uso en el frontend:** el token se guarda solo en memoria (nunca en `localStorage`), se pide otro cuando faltan menos de 30 s para que caduque y se borra al cerrar sesión. No hay token de refresco: si el microservicio responde `401`, se pide uno nuevo una vez.

Roles disponibles: `CITIZEN`, `OPERATOR`, `TECHNICIAN`, `ADMIN`, `ANALYST` y `AUDITOR`. `AUDITOR` no tiene permisos de escritura en el monolito y consulta la auditoría en el microservicio de auditoría ([ADR-37](../adr/ADR-37-rol-auditor-autorizacion-microservicio.md)). El registro público siempre crea `CITIZEN`; solo `ADMIN` puede asignar otros roles ([ADR-12](../adr/ADR-12-autenticacion-multirol-bcrypt-rbac.md)).

## 3. Permisos

| Operación | Permiso |
|---|---|
| Listar/consultar incidencias, mapa, contexto urbano, duplicados, historial y descargar evidencias | Público |
| Filtrar la lista y el mapa por «asignadas a mí» (`assignedToMe`) | `OPERATOR`, `TECHNICIAN`, `ADMIN` |
| Enviar reportes, registrar incidencias y subir evidencias | `CITIZEN`, `OPERATOR`, `ADMIN` |
| Cambiar estado de una incidencia | `OPERATOR`, `ADMIN` |
| Ver y descartar sugerencias de agrupación, fusionar y separar incidencias | `OPERATOR`, `ADMIN` |
| Listar los reportes de una incidencia | `OPERATOR`, `TECHNICIAN`, `ADMIN` |
| Crear asignaciones | `OPERATOR`, `ADMIN` |
| Listar los técnicos activos (`GET /api/technicians`) | `OPERATOR`, `ADMIN` |
| Listar asignaciones | `OPERATOR`, `TECHNICIAN`, `ADMIN` |
| Cerrar o cancelar asignaciones | `OPERATOR`, `TECHNICIAN`, `ADMIN` |
| Consultar los indicadores del panel municipal (`GET /api/dashboard/summary`) | `OPERATOR`, `TECHNICIAN`, `ADMIN` |
| Consultar indicadores analíticos y métricas territoriales | `OPERATOR`, `ADMIN`, `ANALYST` |
| Consultar la auditoría (`/api/audit/**`, microservicio de auditoría, #129) | `AUDITOR`, `ADMIN` |
| Obtener un token de acceso para la auditoría (`POST /api/auth/tokens`) | `AUDITOR`, `ADMIN` |
| Consultar el microservicio de contexto externo (F4) | Solo el monolito (identidad técnica, `scope=context:read`) |
| Crear cuentas con roles municipales | `ADMIN` |
| Consultar notificaciones | Sesión iniciada (cualquier rol) |
| Crear y marcar notificaciones | `CITIZEN`, `OPERATOR`, `TECHNICIAN`, `ADMIN`, `ANALYST` |

Las respuestas públicas no incluyen correos, contraseñas ni el identificador del reportero. Cada reporte guarda quién lo envía ([ADR-25](../adr/ADR-25-reporte-ciudadano-incidencia-normalizada.md)), pero el público solo ve cuántas personas han reportado (`reportCount`). El personal municipal puede leer los reportes de una incidencia, sin su autor (§4). La consulta de los reportes propios llega con [#119](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/119).

## 4. Incidencias (`/api/incidents`)

| Método y ruta | Función |
|---|---|
| `POST /api/incidents` | **Obsoleto:** usa `POST /api/reports`. Registra una incidencia en `REPORTED` con su reporte original, crea su evento inicial y la enriquece con contexto urbano. Devuelve `201 Created`. |
| `GET /api/incidents` | Lista paginada (§13.2) con los filtros comunes, `page`, `size` (1-100) y `sort`. |
| `GET /api/incidents/map` | Incidencias del área visible del mapa con los filtros comunes. |
| `GET /api/incidents/duplicates` | Incidencias activas (`REPORTED`, `VALIDATED`, `ASSIGNED`, `IN_PROGRESS` y `REOPENED`) cerca de un punto, de la más cercana a la más lejana. `latitude` y `longitude` son obligatorios; `category` y `radiusMeters`, opcionales. |
| `GET /api/incidents/{id}` | Consulta el detalle de la incidencia. Si está fusionada, incluye `mergedIntoIncidentId`. |
| `GET /api/incidents/{id}/context` | Consulta el contexto urbano enriquecido (barrio, distrito, clima, tráfico, observaciones y activos físicos cercanos). |
| `PATCH /api/incidents/{id}` | Cambia estado según la máquina de estados y conserva el motivo en historial. |
| `GET /api/incidents/{id}/status-changes` | Devuelve el historial cronológico; el de una incidencia fusionada se conserva. El monolito guarda el actor (`actorId`) de cada cambio, pero la respuesta pública no lo incluye. |

Ejemplo de listado: `GET /api/incidents?status=REPORTED&q=farola&page=0&size=10&sort=-createdAt`.

#### Filtros comunes

Los comparten `GET /api/incidents`, `GET /api/incidents/map` y `GET /api/dashboard/summary` (§6), así que la lista, el mapa y los indicadores seleccionan las mismas incidencias ([ADR-23](../adr/ADR-23-alcance-dashboard-vista-por-rol.md), [#120](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/120)). Todos son opcionales, se combinan con «y» y un parámetro vacío no filtra.

| Parámetro | Descripción |
|---|---|
| `status` | Uno o varios estados: `status=REPORTED,VALIDATED` o el parámetro repetido. Sin él se devuelven todos los estados menos `MERGED`: las fusionadas solo aparecen si se piden, porque ya cuentan en la incidencia que las absorbió ([ADR-27](../adr/ADR-27-fusion-separacion-incidencias.md)). |
| `category` | Una o varias categorías, sin distinguir mayúsculas. |
| `district` | Nombre exacto del distrito, sin distinguir mayúsculas. `NONE` selecciona las incidencias sin distrito conocido. |
| `q` | Texto que debe aparecer en el título o en la descripción. |
| `from`, `to` | Rango de la fecha de alta (`createdAt`), con los dos extremos incluidos y sin zona horaria: `2026-12-01T00:00:00`. |
| `assignedToMe` | Con `true`, solo las incidencias con una asignación activa a nombre del usuario de la sesión. El servidor nunca acepta el identificador de otra persona. Sin sesión → `401`; si no es `OPERATOR`, `TECHNICIAN` o `ADMIN` → `403`. |
| `minReports` | Número mínimo de personas que han avisado (`reportCount`), desde 1. `minReports=2` da las incidencias con varios reportes. |

Un valor no válido, o `from` posterior a `to`, devuelve `400`.

#### Mapa por área visible

`GET /api/incidents/map?minLatitude=36.65&maxLatitude=36.78&minLongitude=-4.60&maxLongitude=-4.33&status=REPORTED,VALIDATED`

Los cuatro límites geográficos son obligatorios. Acepta los filtros comunes y `limit` (1-5000, por defecto 5000); los valores no válidos devuelven `400`. No se pagina ([ADR-24](../adr/ADR-24-carga-incidencias-mapa-area-visible.md)).

```json
{
  "items": [
    {
      "id": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c",
      "title": "Semáforo averiado",
      "category": "TRAFFIC_LIGHT",
      "status": "VALIDATED",
      "createdAt": "2026-12-23T10:30:00",
      "latitude": 36.7185,
      "longitude": -4.4202,
      "reportCount": 3
    }
  ],
  "totalInBounds": 1,
  "truncated": false
}
```

* `totalInBounds` es el total de incidencias del área que cumplen los filtros. Si supera `limit`, `items` trae las más recientes y `truncated` es `true`: quien lo pinte debe avisar del recorte.
* `items` no incluye `description`; se obtiene con `GET /api/incidents/{id}` al abrir la ficha.

Ejemplo de duplicados: `GET /api/incidents/duplicates?latitude=36.7185&longitude=-4.4205&category=STREET`. Sin `radiusMeters` se usa el radio de agrupación configurado en el servidor (`REPORT_GROUPING_RADIUS_METERS`, 50 m por defecto), el mismo que aplica `POST /api/reports`. El cálculo (prefiltrado por *bounding box* y distancia Haversine) se justifica en [ADR-11](../adr/ADR-11-deteccion-preventiva-incidencias-duplicadas.md).

El `PATCH` recibe `{"status":"VALIDATED","reason":"Datos suficientes"}`. `reason` es obligatorio para `REJECTED`. Transiciones admitidas: `REPORTED → VALIDATED/REJECTED/MERGED`, `VALIDATED → ASSIGNED/REJECTED/MERGED`, `ASSIGNED → IN_PROGRESS/VALIDATED`, `IN_PROGRESS → RESOLVED`, `RESOLVED → CLOSED/REOPENED` y `REOPENED → ASSIGNED/IN_PROGRESS`.

`REJECTED`, `CLOSED` y `MERGED` son estados finales. A `MERGED` solo se llega con la fusión, más abajo: un `PATCH` con ese estado devuelve `422` (`INVALID_TRANSITION`).

Dos transiciones dependen de las asignaciones (§7):

* **A `ASSIGNED` solo se llega creando una asignación** (`POST /api/incidents/{id}/assignments`). Un `PATCH` con `{"status":"ASSIGNED"}` devuelve `422` (`INVALID_TRANSITION`) y no cambia nada.
* **`ASSIGNED → VALIDATED` cancela la asignación activa** en la misma transacción, así que la incidencia puede asignarse de nuevo.

### Agrupar, fusionar y separar

El sistema sugiere y una persona decide: nada se agrupa solo ([ADR-26](../adr/ADR-26-criterio-modo-agrupacion-reportes.md), [ADR-27](../adr/ADR-27-fusion-separacion-incidencias.md), [#118](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/118)).

| Método y ruta | Función |
|---|---|
| `GET /api/incidents/{id}/reports` | Lista paginada (§13.2) de los reportes de la incidencia, del más antiguo al más reciente, con el formato de `POST /api/reports`. No dice quién reportó. |
| `GET /api/incidents/{id}/grouping-suggestions` | Posibles duplicadas, de la más cercana a la más lejana: 10 como máximo, activas, de la misma categoría y dentro del radio de agrupación. Vacía si la incidencia ya no está activa. |
| `POST /api/incidents/{id}/grouping-suggestions/{candidateId}/dismiss` | Descarta una sugerencia. No se vuelve a sugerir esa pareja desde ninguna de las dos incidencias. Devuelve `204`, también si ya estaba descartada. |
| `POST /api/incidents/{targetId}/merge` | Fusiona en `targetId` las incidencias de `sourceIncidentIds` (de 1 a 20). Devuelve la principal. |
| `POST /api/incidents/{id}/split` | Mueve los reportes de `reportIds` a `targetIncidentId` o, sin él, a una incidencia nueva con el título `title`. Devuelve la incidencia que los recibe. |

Ejemplo de sugerencia:

```json
{
  "incidentId": "0e73e334-6d0b-4f0e-9a55-3f0d2b1c4e6a",
  "title": "Farola fundida en la calle Ayala",
  "description": "La farola del portal 12 no enciende desde el lunes.",
  "category": "LIGHTING",
  "status": "REPORTED",
  "createdAt": "2026-12-28T09:32:00",
  "reportCount": 2,
  "distanceMeters": 11.1
}
```

Cuerpos de fusionar y de separar; `reason` es obligatorio en los dos:

```json
{ "sourceIncidentIds": ["a3d5c7e9-1f2b-4a6c-8e0d-5b7f9a1c3e10"], "reason": "Es la misma farola." }
```

```json
{ "reportIds": ["5c0f7f0e-8a53-4b0e-9a55-3f0d2b1c4e6a"], "title": "Semáforo averiado en la esquina", "reason": "No es la farola." }
```

* **Fusionar:** la principal debe estar activa y las demás, en `REPORTED` o `VALIDATED`; para fusionar una asignada hay que devolverla antes a `VALIDATED`. Los reportes (`linkType = MERGED`) y las evidencias pasan a la principal, y las demás quedan en `MERGED` con `mergedIntoIncidentId`. Se aplica todo o nada.
* **Separar:** la incidencia de origen no puede estar en un estado final y conserva al menos un reporte. Las evidencias de cada reporte se mueven con él (`linkType = SPLIT`). `title` solo es obligatorio sin `targetIncidentId`. La incidencia nueva empieza en `REPORTED` con el texto, la categoría, la ubicación y la fecha del reporte más antiguo de los elegidos. La pareja deja de sugerirse. Para deshacer una fusión se separan los reportes que llegaron con ella; la incidencia fusionada sigue en `MERGED`.
* **Errores:** estado o reportes que no lo permiten → `409 INCIDENT_STATE_CONFLICT`; otra operación cambió antes alguna de las incidencias → `409 CONCURRENT_MODIFICATION`, y hay que cargar los datos y repetir la acción; incidencia que no existe → `404`; fusionar o separar consigo misma → `400`; campos que faltan → `422`.
* **Motivo:** el de una fusión queda en el historial de cada incidencia absorbida y el de una separación, en el de la incidencia nueva. Al separar hacia una incidencia existente todavía no se guarda: llega con el historial de vínculos de los reportes ([#119](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/119)).

### Histórico de Open Data Málaga (`/api/opendata/incidents`)

| Método y ruta | Acceso | Función |
|---|---|---|
| `GET /api/opendata/incidents` | Público | Devuelve expedientes GECOR resueltos con coordenadas válidas (`incidents`), años cargados, años no disponibles, fecha de carga del CSV (`loadedAt`), total disponible (`totalAvailable`) y si se ha recortado (`truncated`). `limit` es opcional (1-5000, por defecto 5000). |

La API sirve las incidencias resueltas del conjunto GECOR (año 2026), publicado por el [Ayuntamiento de Málaga](https://datosabiertos.malaga.eu/dataset/incidencias-resueltas-en-la-via-publica-para-el-ano-2026), desde un CSV incluido en el backend (`backend/src/main/resources/data/gecor/gecor-2026.csv`), por lo que no requiere conexión a Internet. Los datos no se insertan en las tablas operativas de UrbanPulse. Para añadir otro año, incorpora `gecor-<año>.csv` en esa carpeta y añade el año a `SUPPORTED_YEARS` de `OpenDataIncidentService`. Atribución: Ayuntamiento de Málaga, Open Data Málaga, conjunto GECOR, licencia CC BY 4.0.

No se pagina: es la capa de un mapa, igual que `GET /api/incidents/map` ([ADR-20](../adr/ADR-20-formato-comun-paginacion.md), [ADR-24](../adr/ADR-24-carga-incidencias-mapa-area-visible.md)). Se limita a `limit` puntos en el orden del fichero (`GECOR-<año>-<fila>`); si hay más, `truncated` es `true` y `totalAvailable` indica cuántos hay. El CSV de 2026 tiene 5.000 expedientes válidos, así que hoy la respuesta por defecto es completa. Un `limit` fuera de rango devuelve `400`.

### Reportes ciudadanos (`/api/reports`)

| Método y ruta | Función |
|---|---|
| `POST /api/reports` | Registra lo que envía un ciudadano. Con `targetIncidentId` se suma a esa incidencia; sin él, crea una incidencia nueva en `REPORTED`. Devuelve `201 Created`. |

El formulario consulta primero `GET /api/incidents/duplicates` y el ciudadano dice si es el mismo problema. Nada se agrupa sin esa confirmación ([ADR-26](../adr/ADR-26-criterio-modo-agrupacion-reportes.md)).

```json
{
  "targetIncidentId": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c",
  "description": "Sigue sin cambiar a verde.",
  "category": "TRAFFIC_LIGHT",
  "latitude": 36.7185,
  "longitude": -4.4202
}
```

* `title` solo es obligatorio cuando no hay `targetIncidentId`, porque da nombre a la incidencia nueva. Al sumarse no se usa.
* Para sumarse, la incidencia debe estar activa, ser de la misma categoría y estar dentro del radio de agrupación. Si no lo cumple, por ejemplo porque se ha resuelto mientras el ciudadano rellenaba el formulario, devuelve `409` con el código `REPORT_TARGET_NOT_ELIGIBLE`. Si no existe, `404`.
* Si la incidencia elegida se ha fusionado mientras tanto, el reporte se añade a la principal, y `incidentId` lo indica. La categoría y la distancia se comparan con la incidencia que eligió el ciudadano.
* Al sumarse no cambian el título, la descripción, la categoría, la ubicación ni el estado de la incidencia. Un mismo ciudadano puede reportar varias veces la misma incidencia, pero `reportCount` lo cuenta una sola vez.

Respuesta:

```json
{
  "reportId": "5c0f7f0e-8a53-4b0e-9a55-3f0d2b1c4e6a",
  "incidentId": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c",
  "linkType": "CITIZEN_CONFIRMED",
  "description": "Sigue sin cambiar a verde.",
  "category": "TRAFFIC_LIGHT",
  "location": { "latitude": 36.7185, "longitude": -4.4202 },
  "createdAt": "2026-12-23T10:30:00"
}
```

`linkType` es `ORIGINAL` cuando el reporte crea la incidencia, `CITIZEN_CONFIRMED` cuando se suma a una, `MERGED` cuando llegó con una fusión y `SPLIT` cuando se separó de otra. La respuesta no incluye quién reporta.

## 5. Contexto urbano y activos físicos

El contexto urbano se captura de forma automática al crear una incidencia y se consulta mediante `GET /api/incidents/{id}/context`. El contrato aplica **degradación controlada**: si una fuente externa falla, el registro y la consulta nunca se bloquean; los campos no disponibles toman valores de fallback.

El contexto incluye:

* **Territorio:** barrio, distrito y dirección postal aproximada en Málaga.
* **Activos físicos cercanos:** elementos urbanos (semáforos, paradas de autobús, farolas) en un radio de 100 m.
* **Variables ambientales:** clima (temperatura, humedad) y estado del tráfico.
* **Observaciones externas:** datos asociados a la ubicación; en esta versión provienen de **adaptadores mock** (sin servicios externos reales).

## 6. Analítica e indicadores territoriales (`/api/analytics`)

| Método y ruta | Acceso | Función |
|---|---|---|
| `GET /api/analytics/summary` | `OPERATOR`, `ADMIN`, `ANALYST` | Devuelve totales acumulados, desglose por estado, por categoría, por distrito territorial y conteos de los últimos 7 y 30 días. No cuenta las incidencias fusionadas. |

### Indicadores del panel municipal (`/api/dashboard`)

| Método y ruta | Acceso | Función |
|---|---|---|
| `GET /api/dashboard/summary` | `OPERATOR`, `TECHNICIAN`, `ADMIN` | Indicadores de las incidencias que cumplen los [filtros comunes](#filtros-comunes), calculados en la base de datos ([ADR-23](../adr/ADR-23-alcance-dashboard-vista-por-rol.md)). |

```json
{
  "total": 42,
  "active": 30,
  "byStatus": { "REPORTED": 12, "VALIDATED": 6, "REJECTED": 2, "ASSIGNED": 5, "IN_PROGRESS": 6, "RESOLVED": 7, "CLOSED": 3, "REOPENED": 1, "MERGED": 0 },
  "byCategory": [{ "name": "LIGHTING", "count": 25 }, { "name": "STREET", "count": 17 }],
  "byDistrict": [{ "name": "Distrito Centro", "count": 40 }, { "name": null, "count": 2 }],
  "created": 42,
  "resolved": 11,
  "averageHoursToValidation": 5.5,
  "averageHoursToResolution": 71.2,
  "mostReported": [
    { "id": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c", "title": "Semáforo averiado", "category": "TRAFFIC_LIGHT", "status": "VALIDATED", "createdAt": "2026-12-23T10:30:00", "reportCount": 3 }
  ],
  "myAssignments": null,
  "calculatedAt": "2026-12-30T10:15:00"
}
```

* **Estado actual** (`total`, `active`, `byStatus`, `byCategory`, `byDistrict` y `mostReported`): exactamente las incidencias que devuelve `GET /api/incidents` con los mismos filtros. `byStatus` incluye siempre todos los estados; `MERGED` es 0 si no se piden las fusionadas. En `byDistrict`, el nombre `null` agrupa las incidencias sin distrito conocido. `mostReported` trae hasta 5 incidencias con dos o más personas.
* **Actividad del periodo** (`created`, `resolved` y los dos tiempos medios): no aplica el filtro `status`, y `from`/`to` se refieren a la fecha de cada hecho. Una incidencia creada en enero y resuelta en febrero cuenta como resolución de febrero. Los tiempos medios son horas desde el alta hasta la primera validación y la primera resolución, y valen `null` si no hubo ninguna. Con `assignedToMe`, la actividad incluye también las asignaciones ya completadas.
* `myAssignments` solo lo recibe `TECHNICIAN`: sus propias asignaciones por estado (`ACTIVE`, `COMPLETED` y `CANCELLED`), con los demás filtros salvo `status` y `assignedToMe`.
* La respuesta puede venir de una caché de hasta 60 s que se vacía al confirmar cualquier cambio de una incidencia o una asignación ([ADR-38](../adr/ADR-38-cache-indicadores-panel-redis.md)). `calculatedAt` indica cuándo se calculó.

### API del microservicio de auditoría (`/api/audit`)

Solo lectura y solo para `AUDITOR` y `ADMIN`. Lo sirve `audit-service`, no el monolito ([#129](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/129), [ADR-36](../adr/ADR-36-base-datos-auditoria-solo-insercion.md), [ADR-37](../adr/ADR-37-rol-auditor-autorizacion-microservicio.md)).

* **Ruta base:** `/api/audit`, en el mismo origen que el resto de la API ([ADR-18](../adr/ADR-18-proxy-entrada-servicios.md)): `http://localhost:8000/api/audit/...` a través del proxy y `http://localhost:5173/api/audit/...` con Vite en desarrollo, que lo reenvía a `http://localhost:8082`.
* **Autenticación:** `Authorization: Bearer <token>`, con el token de `POST /api/auth/tokens` para la audiencia `urbanpulse-audit` (§2). No acepta la cookie de sesión ni necesita token CSRF.

| Método y ruta | Función |
|---|---|
| `GET /api/audit/events` | Lista paginada (§13.2) de los eventos de auditoría. Filtros opcionales y combinables: `type`, `actorId`, `role`, `incidentId`, `from` y `to`. |
| `GET /api/audit/incidents/{incidentId}/history` | Lista paginada (§13.2) de los eventos de una incidencia. Si no hay eventos de esa incidencia, devuelve una página vacía, no `404`. |

| Parámetro | Rutas | Descripción |
|---|---|---|
| `type` | `events` | Tipo de evento exacto, p. ej. `IncidentReported` ([ADR-34](../adr/ADR-34-catalogo-esquema-eventos-auditoria.md)). |
| `actorId` | `events` | `UUID` de quien provocó el evento. |
| `role` | `events` | Rol de esa persona en aquel momento, p. ej. `OPERATOR`. |
| `incidentId` | `events` (filtro) y `history` (en la ruta) | `UUID` de la incidencia. |
| `from`, `to` | `events` | Rango de fechas. |
| `page`, `size` | Las dos | Página desde 0 (por defecto 0) y tamaño de 1 a 100 (por defecto 20). |

* **Filtros:** se combinan con «y». Un parámetro vacío (`?type=`) no filtra, y un valor sin coincidencias devuelve una página vacía.
* **Respuesta:** formato `Page` de §13.2 (`content`, `number`, `size`, `totalElements`, `totalPages`).
* **Orden:** fijo, del evento más reciente al más antiguo (`occurredAt`) y, a igual fecha, por `eventId`. No admite `sort`.
* **Fechas:** `from` y `to` filtran por `occurredAt`, con los dos extremos incluidos. Van en ISO-8601 con zona (`2026-12-01T10:00:00Z`); si la zona lleva `+`, hay que codificarlo como `%2B` en la URL.
* **Errores:** con el formato `ApiError` (§11). `from` posterior a `to`, un UUID o una fecha no válidos, `page` negativo o `size` fuera de 1-100 → `400 BAD_REQUEST` ([ADR-20](../adr/ADR-20-formato-comun-paginacion.md)); sin token o con un token no válido, caducado o de otra audiencia → `401 UNAUTHENTICATED`; otro rol → `403 FORBIDDEN`; un método distinto de `GET` → `405 METHOD_NOT_ALLOWED`.
* **Caché:** las respuestas llevan `Cache-Control: no-store`.

Ejemplo de evento (un elemento de `content`); `incidentId`, `actorId`, `actorRole` y `correlationId` pueden ser `null`, y `payload` depende del tipo de evento ([ADR-34](../adr/ADR-34-catalogo-esquema-eventos-auditoria.md)):

```json
{
  "eventId": "7a2d3b8f-4c95-4d2e-8b63-1e8f9c2a5b02",
  "eventType": "IncidentStatusChanged",
  "schemaVersion": 1,
  "incidentId": "a3d5c7e9-1f2b-4a6c-8e0d-5b7f9a1c3e10",
  "actorId": "d2c3b4a5-9687-4e4f-8a21-3b5c7d9e1f22",
  "actorRole": "OPERATOR",
  "occurredAt": "2026-12-01T10:15:00Z",
  "receivedAt": "2026-12-01T10:15:01Z",
  "correlationId": "3a0e5c7b-8d92-4f46-a1ba-7e2f4a6b8d31",
  "payload": {
    "previousStatus": "REPORTED",
    "newStatus": "REJECTED",
    "reason": "Outside municipal jurisdiction"
  }
}
```

### Eventos de auditoría que publica el monolito

No es una API REST: el monolito publica estos eventos en RabbitMQ y `audit-service` los consume ([#115](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/115), [ADR-34](../adr/ADR-34-catalogo-esquema-eventos-auditoria.md), [ADR-35](../adr/ADR-35-envio-eventos-sin-perdidas-outbox-broker.md)).

| Evento (`eventType`) | Exchange | Clave de enrutado | Cuándo | `payload` |
|---|---|---|---|---|
| `IncidentReported` | `urbanpulse.incident-events` | `incident.reported` | Se crea una incidencia, también al separar reportes de otra. Sumar un reporte a una existente no lo publica. | `category`, `latitude`, `longitude` y `status` (`REPORTED`) |
| `IncidentStatusChanged` | `urbanpulse.incident-events` | `incident.status-changed` | Cambia el estado de una incidencia, también al asignarla y al fusionarla en otra (`MERGED`). | `previousStatus`, `newStatus` y `reason` (puede ser `null`) |

Los exchanges son de tipo `topic` y durables. El monolito también declara `urbanpulse.user-events`, para los eventos de cuentas de ADR-34, pero todavía no publica ninguno.

Todos los eventos comparten el mismo sobre, en JSON:

| Campo | Descripción |
|---|---|
| `eventId` | `UUID` del evento. Es también el `message-id` del mensaje. |
| `eventType`, `schemaVersion` | Tipo del evento y versión de su esquema (hoy, `1`). |
| `occurredAt` | Fecha en UTC, ISO-8601. |
| `incidentId` | `UUID` de la incidencia. |
| `actor` | `actorId` (`UUID`) y `role` de quien provocó el cambio; `null` si no se puede identificar. |
| `correlationId` | `X-Request-ID` de la petición (§12); `null` fuera de una petición. |
| `payload` | Datos propios del tipo de evento. |

* **Entrega al menos una vez:** un evento puede llegar repetido; el consumidor descarta los duplicados por `eventId`.
* **Sin datos personales:** ningún evento lleva nombres, correos ni contraseñas; el actor viaja solo como UUID y rol. `reason` es texto libre y se copia tal cual, así que quien lo escribe no debe incluir datos personales.
* **Ejemplos:** [`backend/src/test/resources/contracts`](../../backend/src/test/resources/contracts), que los tests comparan con lo que genera el monolito.

## 7. Asignaciones (`/api/incidents/{id}/assignments`)

La asignación es un subrecurso cuya existencia depende de la incidencia:

| Método y ruta | Función |
|---|---|
| `POST /api/incidents/{id}/assignments` | Asigna una incidencia validada o reabierta a un departamento y opcionalmente equipo/técnico. Devuelve `201 Created`. |
| `GET /api/incidents/{id}/assignments` | Lista paginada (§13.2) de las asignaciones, de la más reciente a la más antigua (`assignedAt`). Acepta `page` y `size`. |
| `PATCH /api/incidents/{id}/assignments/{assignmentId}` | Cierra una asignación activa como `COMPLETED` o `CANCELLED`. |
| `GET /api/technicians` | Lista paginada (§13.2) de los técnicos activos, por nombre, para elegir uno al asignar. Cada elemento tiene solo `id` y `name`. Acepta `page` y `size`. |

Las notas de un `PATCH` se agregan a las notas existentes. Cerrar una asignación no resuelve automáticamente la incidencia.

* **Técnico:** `technicianId` es opcional. Si se envía, debe ser el de un usuario activo con rol `TECHNICIAN`; si no, la respuesta es `400` (`BAD_REQUEST`), con el mismo mensaje en todos los casos, y no se crea la asignación.
* **Nombre del técnico:** las respuestas incluyen `technicianName` (`null` si no hay técnico). Solo lo ven los roles que pueden listar asignaciones; el historial público de estados no nombra al técnico.
* `GET /api/technicians` no cuelga de `/api/users/**` porque esa ruta es pública.

## 8. Evidencias (`/api/incidents/{id}/attachments`)

| Método y ruta | Función |
|---|---|
| `POST /api/incidents/{id}/attachments` | Recibe `multipart/form-data` con PDF o imagen (`file`) y, opcionalmente, el reporte al que pertenece (`reportId`). Rechaza archivos sobre 10 MB, verifica formato por contenido y reserva un cupo contando cargas pendientes. Las imágenes se reenvían desde backend a Cloudinary; PDF permanece en disco local. |
| `GET /api/incidents/{id}/attachments` | Lista metadatos; para imágenes Cloudinary incluye URL original, miniatura optimizada y dimensiones verificadas. No se pagina: el límite de 4 evidencias por incidencia se aplica al subirlas, y solo una fusión puede reunir más. |
| `GET /api/incidents/{id}/attachments/{attachmentId}` | Redirige las imágenes a Cloudinary y descarga PDF/adjuntos locales desde el backend. |

Con `reportId`, la evidencia queda ligada a ese reporte. Solo puede hacerlo quien lo envió (`403` si es de otra persona) y el reporte debe ser de esa incidencia (`404` si no lo es). Las evidencias de los reportes cuentan para el mismo límite de 4 por incidencia.

Si la incidencia se ha fusionado, la evidencia se guarda en la principal. Si se fusiona justo durante la subida, devuelve `409 INCIDENT_STATE_CONFLICT` y basta con repetirla.

Las imágenes nuevas se almacenan en Cloudinary y PostgreSQL conserva su referencia y dimensiones verificadas. Las reservas pendientes caducan y se concilian mediante reintentos de borrado; los fallos quedan registrados en la reserva. Los PDF y registros históricos permanecen fuera de PostgreSQL en `uploads/attachments` por defecto. Configura `ATTACHMENTS_DIRECTORY` con almacenamiento persistente al desplegar. La subida de imágenes requiere las variables de backend `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` y `CLOUDINARY_API_SECRET`. La política de acceso, retención y datos personales sigue pendiente de validación; no habilites el proveedor en un despliegue público hasta acordarla (§7.6 del documento de diseño).



## 9. CSRF y autenticación por sesión

La API usa **sesión web** con cookie `HttpOnly` y **protección CSRF**.

* La cookie de sesión es **`HttpOnly`** (JavaScript no puede leerla).
* El servidor emite una cookie **`XSRF-TOKEN`** legible por el frontend; el cliente debe reenviar su valor en la cabecera **`X-XSRF-TOKEN`** en las operaciones de escritura protegidas.
* Si el token CSRF falta o no coincide, la operación se rechaza con **`403`**.
* `POST /api/auth/login` y `POST /api/auth/logout` están **exentos de CSRF** por configuración.
* Flujo típico del cliente:
  1. `GET /api/auth/csrf` (fija la cookie `XSRF-TOKEN`).
  2. `POST /api/auth/login` (sin cabecera CSRF).
  3. Operaciones de escritura protegidas enviando **`X-XSRF-TOKEN`**.
* **En producción** la API debe servirse detrás de **HTTPS** para proteger credenciales y cookies en tránsito.
* No se almacenan credenciales ni secretos en el cliente; el primer administrador se crea por variables de entorno.

## 10. Notificaciones (`/api/notifications`)

| Método y ruta | Función |
|---|---|
| `POST /api/notifications` | Crea una notificación para un destinatario. Devuelve `201 Created`. |
| `GET /api/notifications/user/{userId}` | Lista paginada (§13.2) de las notificaciones de un usuario, de la más reciente a la más antigua; `unreadOnly` (por defecto `false`) filtra las no leídas. Acepta `page` y `size`. |
| `GET /api/notifications/user/{userId}/unread-count` | Devuelve el número de notificaciones no leídas. |
| `PATCH /api/notifications/{id}/read` | Marca una notificación como leída y devuelve su representación. |

Tipos de notificación: `INCIDENT_CREATED`, `STATUS_CHANGED`, `ASSIGNED_TO_DEPARTMENT`, `TECHNICAL_UPDATE` y `SYSTEM_ALERT`.

Ejemplo de notificación (un elemento de `content` en `GET /api/notifications/user/{userId}`):

```json
{
  "id": "d1e2f3a4-5b6c-7d8e-9f0a-1b2c3d4e5f60",
  "recipientId": "c2e4a6b8-0d1f-4a3b-8c5d-7e9f1a2b3c4d",
  "incidentId": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c",
  "title": "Incidencia asignada",
  "message": "Se le ha asignado la incidencia de alumbrado.",
  "type": "ASSIGNED_TO_DEPARTMENT",
  "read": false,
  "createdAt": "2026-10-02T12:00:00",
  "readAt": null
}
```

## 11. Estructura común de errores (`ApiError`)

Las respuestas de error incluyen `type`, `title`, `status`, `code`, `detail`, `instance`, `requestId` y, en validaciones, `errors`. Se separan cinco responsabilidades: el código HTTP, el código interno del backend (`code`), el mensaje humano (`title`/`detail`), los detalles de campo (`errors`) y el identificador de trazabilidad (`requestId`).

* El cliente debe comparar el campo `code`, **nunca** cadenas de mensaje traducibles o cambiantes.
* **Nunca** se exponen detalles internos (SQL, nombres de tablas, restricciones, trazas).

Ejemplo de error de validación:

```json
{
  "type": "https://api.urbanpulse.com/problems/validation-error",
  "title": "Validation failed",
  "status": 422,
  "code": "VALIDATION_ERROR",
  "detail": "Two fields contain invalid values.",
  "instance": "/api/incidents",
  "requestId": "550e8400-e29b-41d4-a716-446655440000",
  "errors": [
    {
      "field": "title",
      "code": "MISSING_FIELD",
      "message": "The title is required."
    },
    {
      "field": "latitude",
      "code": "OUT_OF_RANGE",
      "message": "Latitude must be between -90 and 90."
    }
  ]
}
```

## 12. Identificador de petición (X-Request-ID)

Identifica una **petición** (no una incidencia ni un evento) y sirve para seguirla en respuestas, llamadas entre servicios, eventos y logs ([ADR-21](../adr/ADR-21-identificador-correlacion-peticiones.md), [#112](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/112)). No autentica ni autoriza.

* **Todas las respuestas** (2xx, 4xx y 5xx, incluidas 401/403 de seguridad) incluyen la cabecera `X-Request-ID`.
* **Entrada:** el cliente puede enviar su propio `X-Request-ID`. Se reutiliza solo si cumple `^[A-Za-z0-9._-]{1,64}$` (letras, dígitos, `.`, `_` y `-`, hasta 64 caracteres). Si falta o no cumple el formato, el backend genera un UUID nuevo, sin devolver error.
* **Errores:** el campo `requestId` del cuerpo `ApiError` coincide siempre con la cabecera.
* **Llamadas a otros servicios:** el monolito reenvía el mismo valor en la cabecera `X-Request-ID`. Los eventos de auditoría lo copian en `correlationId` (ADR-34).
* **Logs:** cada línea escrita durante la petición lo incluye (`requestId=...`).

```
GET /api/incidents
X-Request-ID: k6-run-42            ← opcional; válido, se reutiliza

HTTP/1.1 200 OK
X-Request-ID: k6-run-42
```

```
HTTP/1.1 422 Unprocessable Entity
X-Request-ID: 550e8400-e29b-41d4-a716-446655440000
Content-Type: application/json
```

## 13. Filtros, ordenación y paginación

### 13.1. Filtros y búsqueda

* Filtros como query parameters combinables: `GET /api/incidents?status=REPORTED&category=...&q=farola&from=...&to=...`.
* No se crean endpoints independientes por filtro.
* Ordenación: `?sort=-createdAt` (el prefijo `-` indica orden descendente); `sort` y los filtros se combinan.
* Búsqueda textual con `q`; los filtros estructurados se mantienen como query parameters.

### 13.2. Paginación

Formato común de las lecturas masivas ([ADR-20](../adr/ADR-20-formato-comun-paginacion.md), RA1): `page` (base 0, por defecto 0) y `size` (1-100, por defecto 20). Un valor fuera de rango devuelve `400` (`BAD_REQUEST`). Ejemplo: `?page=0&size=10&sort=-createdAt`. La respuesta usa el formato de página de Spring; los identificadores son `UUID` opacos, no códigos legibles:

```json
{
  "content": [
    { "id": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c", "title": "Semáforo averiado", "status": "VALIDATED" }
  ],
  "number": 0,
  "size": 10,
  "totalElements": 135,
  "totalPages": 14
}
```

* El ejemplo muestra los campos principales: la página actual se devuelve en `number`, aunque el parámetro de la petición se llame `page`.
* **Orden estable:** el orden de cada listado termina siempre en `id` (`eventId` en la auditoría), así que dos elementos con la misma fecha conservan su posición entre peticiones y ninguno se repite ni se pierde al pasar de página.
* **Listados paginados** ([#113](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/113)):

| Listado | Orden | `sort` |
|---|---|---|
| `GET /api/incidents` | `-createdAt` por defecto | `createdAt`, `title`, `status` o `category`, con `-` para descendente |
| `GET /api/incidents/{id}/reports` | Más antiguo primero (`createdAt`) | No (orden fijo) |
| `GET /api/incidents/{id}/assignments` | Más reciente primero (`assignedAt`) | No (orden fijo) |
| `GET /api/notifications/user/{userId}` | Más reciente primero (`createdAt`) | No (orden fijo) |
| `GET /api/technicians` | Por nombre (`name`) | No (orden fijo) |
| `GET /api/audit/events` y `GET /api/audit/incidents/{incidentId}/history` | Más reciente primero (`occurredAt`) | No (orden fijo) |

* **Sin paginar, con límite propio:** `GET /api/incidents/map` y `GET /api/opendata/incidents` son capas de mapa (como mucho 5.000 puntos, `limit`); `GET /api/incidents/{id}/grouping-suggestions` devuelve 10 como máximo; `GET /api/incidents/{id}/attachments` está acotado por el límite de subida; `GET /api/incidents/{id}/status-changes` sigue acotado por el ciclo de vida de la incidencia; los contadores y agregados (`unread-count`, `/api/analytics/summary`) no son listados.
* Los listados que faltan de F3 (reportes propios) usarán este mismo formato.

## 14. Estructura de respuestas (DTOs)

Para evitar exponer el modelo de base de datos, las respuestas utilizan DTOs en JSON y omiten campos sensibles en contextos públicos.

Ejemplo de incidencia (`GET /api/incidents/{id}`):

```json
{
  "id": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c",
  "title": "Semáforo averiado en Alameda Principal",
  "description": "El semáforo de peatones no cambia a verde.",
  "category": "TRAFFIC_LIGHT",
  "status": "VALIDATED",
  "createdAt": "2026-10-02T10:30:00",
  "location": {
    "latitude": 36.7184,
    "longitude": -4.4201
  },
  "reportCount": 1
}
```

`reportCount` es el número de personas distintas que han reportado la incidencia; es 1 o más, salvo en las fusionadas, que ya no tienen reportes ([ADR-25](../adr/ADR-25-reporte-ciudadano-incidencia-normalizada.md)). Las incidencias anteriores a los reportes cuentan como un reporte sin autor.

`mergedIntoIncidentId` solo aparece en las incidencias en `MERGED` e indica la que la absorbió; el frontend redirige a ella.

En las búsquedas por duplicados, cada elemento puede incluir además `distanceMeters`.

Ejemplo de asignación (`GET /api/incidents/{id}/assignments`):

```json
{
  "id": "7a1d9c2e-5f43-4b1a-9c22-6d7e8f9a0b1c",
  "incidentId": "b3f1c2a4-1e2d-4c5b-8a9f-0d1e2f3a4b5c",
  "department": "MOBILITY",
  "teamId": "c2e4a6b8-0d1f-4a3b-8c5d-7e9f1a2b3c4d",
  "technicianId": "e5b7c9d1-2f4a-4c6e-9b8d-1a3c5e7f9b0d",
  "technicianName": "Laura Gómez Ruíz",
  "status": "ACTIVE",
  "notes": "Se envía equipo de señalización.",
  "assignedAt": "2026-10-02T12:00:00",
  "completedAt": null
}
```

## 15. Fuera del alcance actual

Quedan pendientes el panel personal en el que cada ciudadano consulta sus propios reportes ([#119](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/119)), la recuperación de contraseña y la verificación de correo.

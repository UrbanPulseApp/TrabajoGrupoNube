# Registro de decisiones de arquitectura (ADR)

Índice de los ADR de UrbanPulse. Cada fila resume el estado del registro y su relación con los demás; el detalle está en cada documento.

- **Siguiente número libre: ADR-39.** Antes de escribir un ADR, añade aquí su fila en la misma PR para evitar números duplicados.
- **Un ADR no se borra.** Si deja de aplicarse, su Estado pasa a `Sustituida por ADR-NN` u `Obsoleta`, con el motivo. Si solo se amplía, sigue vigente y cita el ADR nuevo.
- **Estados:** `Decidida` (iteración 1) y `Aceptada` (validada por el cliente en la iteración 2) significan que la decisión está vigente; `Propuesta`, que no está aprobada ni implementada. `Aceptada` no implica implementada: el avance se sigue en la épica [#135](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/135).
- **Formato:** Asunto, Decisión, Estado, Grupo, Supuestos, Restricciones, Posiciones, Argumento, Implicaciones, Decisiones, Requisitos, Artefactos y Principios relacionados, y Notas.

## Iteración 1

Ninguno se ha sustituido ni ha quedado obsoleto.

| ADR | Título | Estado | Ampliado o complementado por | Sustituida por |
|---|---|---|---|---|
| [ADR-01](ADR-01-seleccion-react-frontend.md) | Selección de React para el frontend | Decidida | - | - |
| [ADR-02](ADR-02-uso-springboot-api-rest-backend.md) | Spring Boot y API REST en el backend | Decidida | ADR-16 | - |
| [ADR-03](ADR-03-persistencia-postgresql-docker-jpa.md) | Persistencia con PostgreSQL en Docker y JPA | Decidida | ADR-19, ADR-30 y ADR-36 | - |
| [ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md) | Degradación controlada ante fallos de fuentes externas | Decidida | ADR-15, ADR-22 y ADR-33 | - |
| [ADR-05](ADR-05-maquina-estados-ciclo-vida-incidencias.md) | Máquina de estados del ciclo de vida de las incidencias | Decidida | ADR-27, ADR-34 y ADR-35 | - |
| [ADR-06](ADR-06-manejador-global-excepciones-api.md) | Manejo centralizado de excepciones y `ApiError` | Decidida | ADR-21 | - |
| [ADR-07](ADR-07-almacenamiento-adjuntos-evidencias.md) | Evidencias fuera de la base relacional | Decidida (vigente para PDF y adjuntos antiguos) | ADR-15 | - |
| [ADR-08](ADR-08-busqueda-filtrado-paginado-mapas.md) | Paginación en servidor y filtros para mapas | Decidida | ADR-20 y ADR-24 | - |
| [ADR-09](ADR-09-integracion-rag-asistencia-inteligente.md) | RAG para asistencia inteligente | Propuesta (no implementada) | - | - |
| [ADR-10](ADR-10-estandarizacion-identificadores-uuid-idor.md) | Identificadores UUID contra IDOR | Decidida e implementada | - | - |
| [ADR-11](ADR-11-deteccion-preventiva-incidencias-duplicadas.md) | Detección preventiva de incidencias duplicadas | Decidida e implementada | ADR-26 | - |
| [ADR-12](ADR-12-autenticacion-multirol-bcrypt-rbac.md) | Autenticación multirol con sesiones, BCrypt y RBAC | Decidida e implementada | ADR-17 y ADR-37 | - |
| [ADR-13](ADR-13-observabilidad-local-actuator-prometheus.md) | Observabilidad local restringida al perfil `k6` | Decidida | D-RA4-01 y D-RA4-02, sin ADR propio | - |
| [ADR-14](ADR-14-aislamiento-base-datos-tests.md) | Aislamiento de la base de datos de los tests | Decidida | ADR-19 | - |

## Iteración 2

Proceden del [documento de diseño](../design-docs/documento-diseno.md), aprobado por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)). La sección 8.1 del documento enlaza cada decisión con su ADR. Ninguno se ha sustituido.

| ADR | Título | Estado | Decisión de origen | Área | Issue |
|---|---|---|---|---|---|
| [ADR-15](ADR-15-imagenes-incidencias-cloudinary.md) | Imágenes de incidencias en Cloudinary y transición de adjuntos | Aceptada | [D-F2-01](../design-docs/documento-diseno.md#d-f2-01-proveedor-externo-de-imágenes) | F2 | [#102](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/102) |
| [ADR-16](ADR-16-estilo-comunicacion-servicios.md) | Estilo de comunicación entre servicios | Aceptada | [D-ARQ-01](../design-docs/documento-diseno.md#d-arq-01-estilo-de-comunicación-entre-servicios) | ARQ | [#100](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/100) |
| [ADR-17](ADR-17-autenticacion-entre-servicios.md) | Autenticación entre servicios y de los usuarios en los microservicios | Aceptada | [D-ARQ-02](../design-docs/documento-diseno.md#d-arq-02-autenticación-entre-servicios-y-de-los-usuarios-en-los-microservicios) | ARQ | [#100](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/100) |
| [ADR-18](ADR-18-proxy-entrada-servicios.md) | Acceso del frontend a los servicios mediante un proxy de entrada | Aceptada | [D-ARQ-03](../design-docs/documento-diseno.md#d-arq-03-acceso-del-frontend-a-los-servicios-api-gateway) | ARQ | [#100](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/100) |
| [ADR-19](ADR-19-base-datos-por-servicio-migraciones.md) | Base de datos por servicio y gestión del esquema | Aceptada | [D-ARQ-04](../design-docs/documento-diseno.md#d-arq-04-base-de-datos-por-servicio-y-gestión-del-esquema) | ARQ | [#100](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/100) |
| [ADR-20](ADR-20-formato-comun-paginacion.md) | Formato común de paginación y endpoints afectados | Aceptada | [D-RA1-01](../design-docs/documento-diseno.md#d-ra1-01-formato-común-de-paginación-y-endpoints-afectados) | RA1 | [#100](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/100) |
| [ADR-21](ADR-21-identificador-correlacion-peticiones.md) | Identificador de correlación en respuestas y logs | Aceptada | [D-RA2-02](../design-docs/documento-diseno.md#d-ra2-02-identificador-de-correlación-en-respuestas-y-logs) | RA2 | [#100](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/100) |
| [ADR-22](ADR-22-patrones-resiliencia-componentes.md) | Patrones de resiliencia por componente | Aceptada | [D-RA3-01](../design-docs/documento-diseno.md#d-ra3-01-patrones-de-resiliencia-por-componente) | RA3 | [#100](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/100) |
| [ADR-23](ADR-23-alcance-dashboard-vista-por-rol.md) | Alcance del dashboard frente a Explorar y Analítica, y vista por rol | Aceptada | [D-F1-01](../design-docs/documento-diseno.md#d-f1-01-alcance-del-dashboard-frente-a-explorar-y-analítica-y-vista-por-rol) | F1 | [#101](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/101) |
| [ADR-24](ADR-24-carga-incidencias-mapa-area-visible.md) | Carga de muchas incidencias en el mapa por área visible | Aceptada | [D-F1-03](../design-docs/documento-diseno.md#d-f1-03-carga-de-muchas-incidencias-en-el-mapa) | F1 | [#101](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/101) |
| [ADR-25](ADR-25-reporte-ciudadano-incidencia-normalizada.md) | Modelo de reporte ciudadano frente a incidencia normalizada | Aceptada | [D-F3-01](../design-docs/documento-diseno.md#d-f3-01-modelo-de-reporte-ciudadano-frente-a-incidencia-normalizada) | F3 | [#101](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/101) |
| [ADR-26](ADR-26-criterio-modo-agrupacion-reportes.md) | Criterio y modo de agrupación de reportes | Aceptada | [D-F3-02](../design-docs/documento-diseno.md#d-f3-02-criterio-y-modo-de-agrupación-de-reportes) | F3 | [#101](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/101) |
| [ADR-27](ADR-27-fusion-separacion-incidencias.md) | Reportes sobre incidencias resueltas o cerradas; fusionar y separar incidencias | Aceptada | [D-F3-03](../design-docs/documento-diseno.md#d-f3-03-reportes-sobre-incidencias-resueltas-o-cerradas-fusionar-y-separar-incidencias) | F3 | [#101](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/101) |
| [ADR-28](ADR-28-datasets-open-data-malaga.md) | Datasets de Open Data Málaga seleccionados | Aceptada | [D-F4-01](../design-docs/documento-diseno.md#d-f4-01-datasets-de-open-data-málaga-seleccionados) | F4 | [#103](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/103) |
| [ADR-29](ADR-29-integracion-aemet.md) | Integración con AEMET | Aceptada | [D-F4-02](../design-docs/documento-diseno.md#d-f4-02-integración-con-aemet) | F4 | [#103](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/103) |
| [ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md) | Base de datos propia y modelo normalizado del contexto externo | Aceptada | [D-F4-03](../design-docs/documento-diseno.md#d-f4-03-base-de-datos-propia-y-modelo-normalizado) | F4 | [#103](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/103) |
| [ADR-31](ADR-31-api-contexto-externo-monolito.md) | API que el microservicio de contexto expone al monolito | Aceptada | [D-F4-05](../design-docs/documento-diseno.md#d-f4-05-api-que-el-microservicio-expone-al-monolito) | F4 | [#103](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/103) |
| [ADR-32](ADR-32-destino-contexto-mocks-gecor.md) | Destino de UrbanContext, ExternalObservation, los adaptadores mock y GECOR | Aceptada | [D-F4-06](../design-docs/documento-diseno.md#d-f4-06-destino-de-urbancontext-externalobservation-los-adaptadores-mock-y-gecor) | F4 | [#103](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/103) |
| [ADR-33](ADR-33-degradacion-controlada-contexto-externo.md) | Comportamiento ante fallos de las fuentes externas | Aceptada | [D-F4-07](../design-docs/documento-diseno.md#d-f4-07-comportamiento-ante-fallos-de-las-fuentes-externas) | F4 | [#103](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/103) |
| [ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md) | Catálogo y esquema de los eventos de auditoría | Aceptada | [D-F5-01](../design-docs/documento-diseno.md#d-f5-01-catálogo-y-esquema-de-los-eventos-de-auditoría) | F5 | [#104](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/104) |
| [ADR-35](ADR-35-envio-eventos-sin-perdidas-outbox-broker.md) | Envío de eventos sin pérdidas con tabla de salida y broker | Aceptada | [D-F5-02](../design-docs/documento-diseno.md#d-f5-02-envío-de-eventos-sin-pérdidas) | F5 | [#104](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/104) |
| [ADR-36](ADR-36-base-datos-auditoria-solo-insercion.md) | Base de datos de auditoría de solo inserción | Aceptada | [D-F5-03](../design-docs/documento-diseno.md#d-f5-03-base-de-datos-de-solo-inserción) | F5 | [#104](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/104) |
| [ADR-37](ADR-37-rol-auditor-autorizacion-microservicio.md) | Rol AUDITOR y autorización en el microservicio | Aceptada | [D-F5-05](../design-docs/documento-diseno.md#d-f5-05-rol-auditor-y-autorización-en-el-microservicio) | F5 | [#104](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/104) |
| [ADR-38](ADR-38-cache-indicadores-panel-redis.md) | Caché de los indicadores del panel en Redis | Aceptada | [D-F1-02](../design-docs/documento-diseno.md#d-f1-02-indicadores-y-endpoint-de-agregados) | F1 | [#157](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/157) |

Las decisiones aceptadas que no figuran en la tabla no requieren ADR propio; la sección 8 del documento las recoge todas.

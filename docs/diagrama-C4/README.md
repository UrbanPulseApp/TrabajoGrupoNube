# Diagramas C4

Cada diagrama tiene su fichero editable (`.drawio`) y su exportación (`.png`), que se actualizan juntos.

| Nivel | Diagrama | Qué describe |
|---|---|---|
| 1. Contexto | [c4-nivel1](C4_nivel1/c4-nivel1.png) | Sistema implementado: actores y sistemas externos. |
| 2. Contenedores | [c4-nivel2](C4_nivel2/c4-nivel2.png) | Sistema implementado: SPA, proxy de entrada, API REST, microservicio de auditoría, sus bases de datos PostgreSQL, la caché Redis, RabbitMQ y Cloudinary. |
| 2. Contenedores, iteración 2 | [c4-nivel2-iteracion2-propuesta](C4_nivel2/c4-nivel2-iteracion2-propuesta.png) | Arquitectura aceptada por el cliente el 2026-12-01: monolito más los microservicios de contexto externo y de auditoría. Lo que aún no existe está marcado como "por implementar". |
| 3. Componentes | [c4-nivel3](C4_nivel3/c4-nivel3.png) | Componentes del backend implementado (monolito). |
| 3. Componentes, auditoría | [c4-nivel3-audit-service](C4_nivel3/c4-nivel3-audit-service.png) | Componentes del microservicio de auditoría (`audit-service`). |

## Cuándo se actualizan

La PR que implementa un elemento actualiza en la misma tarea su diagrama (épica [#135](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/135)):

- **Nivel 1:** añadir el actor Auditor cuando pueda usar el sistema ([#131](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/131)), y Open Data Málaga y AEMET como sistemas externos cuando se integren ([#125](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/125) y [#126](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/126)).
- **Nivel 2:** pasar cada contenedor al diagrama vigente a medida que se implementa. Cuando estén todos, el diagrama de la iteración 2 sustituye al vigente.
- **Nivel 3:** añadir un diagrama de componentes por microservicio cuando exista su código. Hecho el de auditoría ([#129](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/129)); falta el de contexto externo ([#124](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/124)).

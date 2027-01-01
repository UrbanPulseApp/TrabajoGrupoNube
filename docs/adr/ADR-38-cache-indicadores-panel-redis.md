# ADR-38: Caché de los indicadores del panel en Redis

- **Asunto (Issue):**
  `GET /api/dashboard/summary` calcula los indicadores del panel municipal con unas ocho consultas de agregados sobre `incidents`, `status_changes`, `assignments` y `urban_contexts`. [ADR-23](ADR-23-alcance-dashboard-vista-por-rol.md) y D-F1-02 dejaron la caché para cuando una medición con k6 la justificara. Medido sin caché, con 100.000 incidencias y 20 usuarios simultáneos, el p95 es de unos 2,4 s, casi cinco veces el objetivo de 500 ms ([resultados, sección 8](../resultados-k6.md#8-experimento-5-caché-de-los-indicadores-del-panel-issue-157)). Hay que decidir si se guarda el resultado, dónde, durante cuánto tiempo y cómo se mantiene al día.

- **Decisión (Decision):**
  - **Patrón *cache-aside* en Redis 7**, solo para los indicadores del panel. El monolito busca la respuesta en Redis; si no está, la calcula en PostgreSQL y la guarda. Se usa la abstracción de Spring (`@Cacheable`), sin acoplar el cálculo a Redis.
  - **Qué se guarda:** el DTO `DashboardSummaryResponse` en JSON. Nunca entidades JPA ni objetos Java serializados.
  - **Clave:** todos los filtros ya normalizados. "Asignadas a mí" es el UUID del usuario, no un indicador sí/no, y los resúmenes de `TECHNICIAN` llevan además el UUID de quien consulta, porque incluyen sus propias asignaciones. Nadie recibe los datos personales de otro. `OPERATOR` y `ADMIN` ven lo mismo y comparten entrada.
  - **Caducidad (TTL):** 60 s, configurable con `DASHBOARD_CACHE_TTL`.
  - **Invalidación:** al confirmar una transacción que crea, cambia o borra una `Incident` o una `Assignment` se vacían todos los resúmenes. Lo hace un *listener* de JPA (`DashboardCacheInvalidator`), así que cubre el alta y la unión de reportes, los cambios de estado, las asignaciones y, cuando existan, la fusión y la separación ([ADR-27](ADR-27-fusion-separacion-incidencias.md)).
  - **Redis es prescindible:** si no responde en 300 ms, los indicadores se calculan en PostgreSQL y se escribe un aviso en el log. Redis no cuenta para `/actuator/health` y el backend no lo necesita para arrancar.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Backend / Rendimiento.

- **Supuestos (Assumptions):**
  - Varias personas del ayuntamiento consultan a la vez las mismas vistas del panel (las de por defecto y sus accesos directos), y se consulta mucho más de lo que se modifica.
  - Un indicador con hasta 60 s de retraso es aceptable en el peor caso; el mapa y la lista siempre leen de PostgreSQL.

- **Restricciones (Constraints):**
  - Los datos de "asignadas a mí" son de cada usuario y no pueden mezclarse.
  - Ninguna dependencia auxiliar puede impedir registrar o gestionar incidencias ([ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md) y [ADR-22](ADR-22-patrones-resiliencia-componentes.md)).
  - Java 11 y Spring Boot 2.6; toda la configuración, por variables de entorno.

- **Posiciones (Positions):**
  1. **Sin caché:** nada que mantener ni datos atrasados. Con 10.000 incidencias cumple el objetivo (p95 de unos 230 ms), pero con 100.000 no (unos 2,4 s) y cada consulta del panel ocupa el mismo *pool* de conexiones que el alta de incidencias. Rechazada.
  2. **Caché local en memoria (Caffeine):** la más rápida y sin otro contenedor. Cada instancia del monolito tendría su copia: la invalidación de una no llega a las demás, dos usuarios podrían ver números distintos y cada arranque empieza en frío. Rechazada, porque la aplicación se prepara para ejecutarse en varias instancias sin estado propio (Twelve-Factor, factor VI).
  3. **Redis con *cache-aside* (Seleccionada):** una sola copia para todas las instancias, con caducidad e invalidación compartidas, y sobrevive al reinicio del monolito. A cambio, añade un contenedor y una llamada de red por consulta.
  4. **Tablas de agregados o vista materializada en PostgreSQL:** sin infraestructura nueva, pero los filtros se combinan libremente (texto, fechas, varios estados), así que no hay un conjunto cerrado de agregados que precalcular. Rechazada.

- **Argumento (Argument):**
  La medición muestra que el coste está en repetir los mismos agregados, y eso es lo que evita una caché. En la misma máquina, con 100.000 incidencias y un alta cada 5 s, el p95 baja de unos 2.400 ms a unos 31 ms, con un 99 % de aciertos, y las consultas SQL por petición pasan de 8,5 a 1,2. Entre las dos cachés, Redis mantiene los mismos números para todos aunque haya varias instancias. El *cache-aside* permite quitarla o perderla sin cambiar el resultado, solo el tiempo de respuesta.

- **Implicaciones (Implications):**
  - Servicio `redis` en `docker-compose.yml` (perfiles `app` y `full`), con *health check*, sin puerto público, sin persistencia y con 64 MB como máximo; al llenarse descarta lo menos usado (`allkeys-lru`).
  - Variables nuevas: `REDIS_HOST`, `REDIS_PORT` y `DASHBOARD_CACHE_TTL`. `SPRING_CACHE_TYPE=none` desactiva la caché.
  - Métricas de Micrometer `cache_gets_total{cache="dashboard-summary",result="hit|miss"}`, disponibles con el perfil `k6` ([ADR-13](ADR-13-observabilidad-local-actuator-prometheus.md)) para el panel de Grafana ([#133](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/133)).
  - **Inconvenientes que se aceptan:**
    - *Dato atrasado:* si una consulta empieza antes de un cambio y guarda su resultado justo después de la invalidación, o si Redis falla al invalidar, el número antiguo dura como mucho el TTL.
    - *Invalidación total:* cualquier cambio vacía todos los resúmenes, también los que no afecta. Es sencillo y nunca deja fuera un caso, pero con muchos cambios por segundo la caché aporta menos.
    - *Cálculos repetidos:* tras una invalidación, varias peticiones simultáneas pueden calcular lo mismo a la vez. Se nota en el p99 con 100.000 incidencias.
    - *Redis bloqueado:* si acepta conexiones pero no contesta, cada consulta del panel espera hasta 600 ms (leer y guardar) y cada cambio de una incidencia, hasta 300 ms.
    - Una modificación masiva con SQL o JPQL no pasa por el *listener*; quien la añada debe vaciar la caché.
  - Las pruebas usan un Redis real con Testcontainers; el resto de la suite se ejecuta sin caché.

- **Decisiones relacionadas (Related decisions):**
  - *[ADR-23](ADR-23-alcance-dashboard-vista-por-rol.md):* Panel e indicadores. Este ADR resuelve la caché que dejaba pendiente de medir.
  - *[ADR-13](ADR-13-observabilidad-local-actuator-prometheus.md):* Observabilidad local. Las métricas de la caché se publican igual que las demás.
  - *[ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md) y [ADR-22](ADR-22-patrones-resiliencia-componentes.md):* Degradación controlada y resiliencia por componente.
  - *[ADR-27](ADR-27-fusion-separacion-incidencias.md):* Fusión y separación, que también invalidan los indicadores.

- **Requisitos relacionados (Related requirements):**
  - **F1:** Dashboard con indicadores generales y filtrado.
  - **RA3 y RA4:** Degradación controlada y mediciones con k6.

- **Artefactos relacionados (Related artifacts):**
  - `com.urbanpulse.cache` y `DashboardSummaryCalculator` en el monolito.
  - `docker-compose.yml`, `.env.example` y `application.properties`.
  - `pruebas/k6/experimento5.js`, `pruebas/k6/sql/seed-dashboard.sql` y [resultados-k6.md, sección 8](../resultados-k6.md#8-experimento-5-caché-de-los-indicadores-del-panel-issue-157).
  - `docs/architecture.md` y el diagrama C4 de nivel 2.

- **Principios relacionados (Related principles):**
  - **Medir antes de optimizar:** la caché entra con una medición antes y otra después.
  - **Degradación controlada:** perder Redis cambia el tiempo de respuesta, no el resultado.

- **Notas (Notes):**
  Registrado en la Issue [#157](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/157). Condición de origen: [D-F1-02](../design-docs/documento-diseno.md#d-f1-02-indicadores-y-endpoint-de-agregados).

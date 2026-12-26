# ADR-19: Base de datos por servicio y gestión del esquema

- **Asunto (Issue):**
  F4 y F5 deben tener persistencia independiente. Compartir tablas, claves foráneas o ciclos de migración entre servicios acoplaría su evolución y permitiría que un servicio dependiera directamente del esquema de otro.

- **Decisión (Decision):**
  - Mantener la base PostgreSQL del monolito y añadir para el desarrollo local una instancia/contenedor PostgreSQL independiente para F4 y otra para F5, cada una con persistencia y credenciales propias.
  - Cada servicio es propietario exclusivo de su base y de sus migraciones versionadas. El mecanismo concreto de migración se elegirá por servicio antes de implementar.
  - F4/F5 pueden guardar referencias opacas como `incidentId`, pero no se crean claves foráneas ni consultas directas entre sus bases y la del monolito.
  - La topología de producción queda por validar; esta decisión fija el aislamiento de datos, no el proveedor ni la ubicación final de las bases.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Datos / Arquitectura de persistencia.

- **Supuestos (Assumptions):**
  - PostgreSQL es una tecnología ya utilizada por el monolito y puede reutilizarse en F4/F5.
  - El aislamiento lógico y el control independiente del esquema son necesarios aunque los servicios compartan host en un entorno local.
  - Cada servicio puede desplegar cambios de esquema de manera coordinada con su propio ciclo de versión.

- **Restricciones (Constraints):**
  - Cada servicio solo usa su propia base; el monolito conserva la autoridad sobre `Incident`.
  - No compartir entidades JPA, repositorios, credenciales ni claves foráneas entre bases.
  - Versionar y probar las migraciones de cada servicio; no usar una actualización automática global para modificar esquemas de varios servicios.
  - Guardar credenciales fuera del repositorio y definir persistencia/volúmenes independientes en el entorno local.
  - No implica mover o duplicar datos operativos del monolito ni decidir aquí la topología de producción.

- **Posiciones (Positions):**
  1. **Contenedor PostgreSQL independiente por servicio y migraciones versionadas propiedad de cada servicio (Seleccionada):** ofrece mayor aislamiento operativo y ciclos de despliegue separados; consume más recursos y configuración local.
  2. **Una instancia PostgreSQL compartida con una base lógica independiente por servicio:** reduce consumo local y conserva separación de datos, pero mantiene un punto común de fallo y menos aislamiento operativo.
  3. **Una base compartida y esquemas/tablas de varios servicios:** simplifica el arranque, pero permite acoplamiento por consultas y cambios de esquema; rechazada.

- **Argumento (Argument):**
  Instancias y credenciales independientes hacen explícita la propiedad de datos de cada servicio y reducen el riesgo de que una migración o consulta afecte al dominio de otro. Versionar las migraciones permite reconstruir y revisar cada esquema sin compartir una secuencia global.

- **Implicaciones (Implications):**
  - Añadir a Compose las bases de F4/F5 con volúmenes y secretos propios, manteniendo separada la base actual del monolito.
  - Probar migraciones e inicialización por servicio con bases de test aisladas siguiendo ADR-14.
  - F4/F5 coordinan el diseño y la herramienta de migraciones con sus ADR de persistencia, sin introducir referencias relacionales cruzadas.
  - En producción se validarán topología, copias de seguridad, secretos y operación por separado.

- **Decisiones relacionadas (Related decisions):**
  - [D-ARQ-04](../design-docs/documento-diseno.md#d-arq-04-base-de-datos-por-servicio-y-gestión-del-esquema): aislamiento y propiedad del esquema.
  - [ADR-03](ADR-03-persistencia-postgresql-docker-jpa.md): PostgreSQL/JPA continúa vigente para el monolito.
  - [ADR-14](ADR-14-aislamiento-base-datos-tests.md): aislamiento de datos de tests, replicado por servicio.
  - [ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md): base y modelo propios de F4.
  - [ADR-36](ADR-36-base-datos-auditoria-solo-insercion.md): base propia de F5.
  - [ADR-10](ADR-10-estandarizacion-identificadores-uuid-idor.md): UUID opaco como referencia entre servicios, sin convertirlo en FK compartida.

- **Requisitos relacionados (Related requirements):**
  - **D-ARQ-04:** base de datos por servicio y evolución del esquema.
  - **F4/F5:** persistencia independiente.
  - **RA2:** referencias UUID entre servicios sin bases compartidas.

- **Artefactos relacionados (Related artifacts):**
  - `docker-compose.yml`, configuración de conexión y volúmenes independientes de F4/F5.
  - Migraciones versionadas propias de cada servicio.
  - Configuración de test aislada para cada base.

- **Principios relacionados (Related principles):**
  - **Base de datos por servicio:** cada servicio es dueño exclusivo de sus datos.
  - **Bajo acoplamiento:** comunicación por contratos, no por consultas cruzadas.
  - **Configuración externalizada:** credenciales y topología fuera del código.

- **Notas (Notes):**
  **Contenedores (Issue #109):** `audit-db` (`urbanpulse_audit`, puerto 5433 en el host) y `context-db` (`urbanpulse_context`, puerto 5434), PostgreSQL 16 con volumen propio. `docker/postgres/init-service-roles.sh` crea en el primer arranque el usuario propietario (`*_owner`, ejecuta las migraciones) y el de la aplicación (`*_app`, solo `CONNECT` y `USAGE`); cada servicio concede los permisos sobre sus tablas en sus propias migraciones. Las contraseñas vienen de `.env`.

  Registrado en la Issue #100. Decisión de origen: [D-ARQ-04](../design-docs/documento-diseno.md#d-arq-04-base-de-datos-por-servicio-y-gestión-del-esquema), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  No se elige aún una herramienta de migraciones ni la topología de producción; deben validarse antes de implementar.

- **Nota de implementación (Issue #110):**
  - **Herramienta elegida: Flyway** para todos los servicios (monolito, contexto externo y auditoría), con la versión que gestiona Spring Boot 2.6 (Flyway 8.0). La propuso el microservicio de auditoría (#129) y se adopta para todo el sistema por coherencia. Se descarta Liquibase: su formato propio de *changesets* y su independencia del motor no aportan nada con un único motor (PostgreSQL), y obligaría al equipo a mantener dos herramientas.
  - **Convención:** ficheros SQL planos `V<n>__descripcion.sql` en `src/main/resources/db/migration` de cada servicio, sin migraciones en Java ni sintaxis propia de la herramienta. Una migración fusionada en `main` no se modifica nunca: cada cambio de esquema va en una migración nueva.
  - **Monolito:** `V1__baseline_schema.sql` reproduce exactamente el esquema que generaba Hibernate, incluidos los nombres de restricciones. `ddl-auto` pasa a `validate`. Las bases de desarrollo creadas antes de Flyway se adoptan como versión 1 sin ejecutar `V1` (`spring.flyway.baseline-on-migrate=true`); una base vacía ejecuta todas las migraciones. `clean` está deshabilitado fuera del perfil de test.
  - **Microservicios:** las migraciones se ejecutan con el usuario propietario del esquema y la aplicación con un usuario de privilegios mínimos (`spring.flyway.user` distinto de `spring.datasource.username`).
  - **Tests (ADR-14):** Flyway construye el esquema aislado de cada servicio desde la primera migración en cada ejecución.
  - Flyway 8.0 avisa de que no está certificado para PostgreSQL 16; funciona con las migraciones actuales. Si apareciera una incompatibilidad, se valorará fijar una versión posterior compatible con Java 11.

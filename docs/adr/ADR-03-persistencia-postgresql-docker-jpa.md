# ADR-03: Persistencia con PostgreSQL en Docker y Mapeo mediante Spring Data JPA e Hibernate

- **Asunto (Issue):** 
  El sistema UrbanPulse requiere un mecanismo de persistencia relacional robusto para almacenar de forma estructurada y consistente el modelo del dominio (entidades como `Incident`, `User`, `Assignment`, `StatusChange`, etc.).
  Debemos abordar esta decisión ahora para permitir que los desarrolladores de backend trabajen e integren entidades de forma agilizada mediante contenedores ligeros sin depender de instalaciones locales de bases de datos heterogéneas, garantizando al mismo tiempo que el esquema de la base de datos se genere y sincronice automáticamente con el modelo de objetos durante la fase de desarrollo del MVP.

- **Decisión (Decision):** 
  Utilizar **PostgreSQL** desplegado mediante contenedores **Docker** (a través de `docker-compose.yml`) como sistema de gestión de bases de datos relacionales (RDBMS) para el entorno de desarrollo y pruebas. Para la capa de acceso a datos en la aplicación Spring Boot, se adopta **Spring Data JPA** con **Hibernate** como proveedor ORM (Object-Relational Mapping), delegando en Hibernate la creación y actualización automática de esquemas DDL (`ddl-auto` / `@Entity`).

- **Estado (Status):** 
  Decidida.

- **Grupo (Group):** 
  Datos / Persistencia.

- **Supuestos (Assumptions):** 
  - Todos los desarrolladores del equipo disponen del motor de Docker y Docker Compose instalados y operativos en sus máquinas de desarrollo.
  - La versión de PostgreSQL elegida es compatible con las características del modelo de datos y las pruebas automatizadas del proyecto.
  - Durante el desarrollo del MVP, el auto-DDL de Hibernate simplifica la evolución rápida del modelo de datos de las entidades relacionales sin requerir scripts complejos de migración manual.

- **Restricciones (Constraints):** 
  - Obliga a mantener actualizado un archivo `docker-compose.yml` en la raíz del proyecto para levantar el contenedor de la base de datos de manera uniforme (`docker compose up -d`).
  - Requiere incluir el driver JDBC de PostgreSQL (`org.postgresql:postgresql`) y las dependencias de Spring Data JPA en la configuración de Maven/Gradle del backend.
  - El uso de la generación automática de esquemas de Hibernate exige un modelado cuidadoso mediante anotaciones JPA (`@Entity`, `@Table`, `@Id`, `@Enumerated`, etc.) para evitar inconsistencias en las claves primarias o foráneas.

- **Posiciones (Positions):** 
  1. **PostgreSQL en Docker + Spring Data JPA / Hibernate (Seleccionada):** Proporciona un entorno relacional portable, aislado e idéntico para todos los desarrolladores, automatizando la creación de tablas a partir del código Java.
  2. **Base de datos en memoria (H2) + JPA:** Opción extremadamente ligera, pero diferiría del comportamiento y tipos de datos relacionales reales de producción, pudiendo ocultar fallos de compatibilidad en consultas o dialectos.
  3. **PostgreSQL instalado de forma nativa en cada host + SQL/Flyway manual:** Exige la instalación y configuración manual del servicio en cada sistema operativo, aumentando la fricción en el setup del equipo y la posibilidad de discrepancias de versión o configuración local.

- **Argumento (Argument):** 
  Se adopta esta combinación por las siguientes razones:
  - **Portabilidad y Rapidez de Entorno:** Permite desplegar el motor de persistencia en segundos mediante el comando `docker compose up -d`, eliminando el clásico problema de "funciona en mi máquina" entre los miembros del equipo.
  - **Productividad en la fase MVP:** El mapeo mediante anotaciones JPA (`@Entity`) combinado con Hibernate elimina la necesidad de escribir y mantener scripts SQL DDL manuales para la creación de tablas en las etapas iniciales de prototipado.
  - **Paralelismo en el desarrollo:** Permite que integrantes que trabajan en distintas entidades (`User` en issue `#19`, `Assignment` en issue `#20`) levanten y prueben sus repositorios JPA de forma independiente en su propio contenedor Docker local.

- **Implicaciones (Implications):** 
  - Requiere documentar el procedimiento de arranque del servicio de base de datos en el `README.md` (`docker compose up -d`).
  - Es necesario configurar las variables de entorno para la conexión JDBC (`spring.datasource.url`, `username`, `password`) en `application.properties` / `.env.example`.
  - En etapas más avanzadas del proyecto hacia producción, se deberá desacoplar el auto-DDL de Hibernate y reemplazarlo por un gestor de migraciones controlado (como Flyway o Liquibase) para evitar la pérdida o alteración accidental de datos reales.

- **Decisiones relacionadas (Related decisions):** 
  - *ADR-01:* Selección de React para la Interfaz de Usuario Front-end.
  - *ADR-02:* Uso de Spring Boot y API REST en el Backend.
  - *[ADR-36](ADR-36-base-datos-auditoria-solo-insercion.md):* Base de datos de auditoría de solo inserción (amplía esta decisión a una instancia PostgreSQL propia del microservicio de auditoría).
  - *[ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md):* Base de datos propia y modelo normalizado del contexto externo (amplía esta decisión a una instancia PostgreSQL independiente de F4; ADR-03 sigue vigente para el monolito).
  - *[ADR-19](ADR-19-base-datos-por-servicio-migraciones.md):* Base de datos por servicio y gestión del esquema; las migraciones versionadas de la iteración 2 se rigen por D-ARQ-04. Desde la Issue #110 el esquema del monolito lo gestiona Flyway y Hibernate solo lo valida (`ddl-auto=validate`); la delegación del DDL en Hibernate de esta decisión queda sustituida.

- **Requisitos relacionados (Related requirements):** 
  - **RF01:** Identidad y acceso (persistencia de datos de cuenta y credenciales).
  - **RF03:** Registrar incidencia (almacenamiento de reportes urbanos).
  - **RF06:** Consulta y seguimiento (historial de datos y estado).
  - **RF12:** Ciclo de vida (persistencia de transiciones de estado).
  - **RF18:** Auditoría (registro relacional de acciones y cambios de estado).

- **Artefactos relacionados (Related artifacts):** 
  - Archivo `docker-compose.yml` en el repositorio base.
  - Módulo `backend/` (entidades en `com.urbanpulse.model` y repositorios `JpaRepository`).
  - Issues `#19` (*[Feat] Modelar entidad User y enumerado Role*) y `#20` (*[Feat] Entidad Assignment*).

- **Principios relacionados (Related principles):** 
  - **Evolución guiada por arquitectura:** "Partiremos de un monolito sencillo con tecnologías como Spring Boot y PostgreSQL".
  - **Simplicidad operativa:** "Se adopta la solución más sencilla que satisfaga los atributos de calidad medidos".

- **Notas (Notes):** 
  En las pruebas del backend con Java 11, se validó la comunicación entre Spring Boot y el contenedor PostgreSQL expuesto mediante Docker, comprobando la correcta creación automática de las tablas tras ejecutar la suite de tests del proyecto.
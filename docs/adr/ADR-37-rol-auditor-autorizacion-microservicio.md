# ADR-37: Rol AUDITOR y autorización en el microservicio

- **Asunto (Issue):** 
  El enunciado de F5 pide un rol nuevo, el de auditor, que junto con el de administrador acceda a la información de auditoría.
  El microservicio de auditoría no comparte la sesión HTTP del monolito (hoy la autenticación es por cookie de sesión de Spring Security, ADR-12), así que necesita otra forma de saber quién llama y con qué rol.

- **Decisión (Decision):** 
  - **Rol `Role.AUDITOR` en el monolito**, que pasa de cinco a seis roles. Solo `ADMIN` crea cuentas `AUDITOR` con `POST /api/admin/users`; el registro público sigue creando solo `CITIZEN`.
  - **`AUDITOR` es de solo lectura:** no crea, valida, asigna ni cierra incidencias. En el monolito ve lo mismo que un usuario anónimo, más el acceso al dashboard de auditoría.
  - **Autorización en el microservicio:** `/api/audit/**` exige `AUDITOR` o `ADMIN`; `/actuator/health` es público y el resto de Actuator queda para `ADMIN`, como en el monolito (ADR-13).
  - **Token de acceso:** el monolito emite un token de acceso que incluye el rol, y el microservicio lo valida sin consultar al monolito en cada petición. El formato, la firma, la expiración y la rotación de claves dependen de D-ARQ-02 (ADR-17), y están fijados en su nota de implementación (Issue #111): JWT RS256 de 5 minutos con `sub`, `role` y audiencia `urbanpulse-audit`, emitido solo a `AUDITOR` y `ADMIN` por `POST /api/auth/tokens`; la ruta por la que el frontend llega al microservicio, de D-ARQ-03 (ADR-18).
  - **Trazabilidad de permisos:** los cambios de rol generan un evento `UserRoleChanged` (ADR-34), así que queda registrado quién concedió permisos de auditoría a quién.

- **Estado (Status):** 
  Aceptada.

- **Grupo (Group):** 
  Seguridad / Identidad.

- **Supuestos (Assumptions):** 
  - El monolito sigue autenticando a los usuarios con su sesión, BCrypt y RBAC (ADR-12); el microservicio no gestiona usuarios ni contraseñas.
  - El token de acceso transporta solo la identidad y los roles necesarios (D-ARQ-02).

- **Restricciones (Constraints):** 
  - El acceso a la información de auditoría queda limitado a `AUDITOR` y `ADMIN` (enunciado de F5).
  - Esta decisión queda condicionada a D-ARQ-02 (ADR-17): sin un mecanismo de token acordado no se exponen las APIs del microservicio.
  - Cualquier endpoint nuevo necesita su regla en `SecurityConfiguration` y su control de visibilidad por rol en `AuthContext.jsx` (ADR-12).
  - El proxy de entrada (D-ARQ-03) no sustituye la autorización: el microservicio valida el token y el rol en cada petición.

- **Posiciones (Positions):** 
  1. **Rol `AUDITOR` nuevo y token de acceso emitido por el monolito, validado por el microservicio (Seleccionada):** cumple el enunciado, el microservicio no depende del monolito en cada petición y el mismo mecanismo sirve para F4.
  2. **Rol `AUDITOR` nuevo con el monolito como intermediario que reenvía las consultas a la auditoría:** el microservicio no gestiona identidad, pero el monolito vuelve a conocer a la auditoría, si cae no hay dashboard y se convierte en una pasarela (D-ARQ-03). Rechazada.
  3. **Reutilizar `ANALYST` o `ADMIN` con un permiso adicional:** no añade un rol, pero incumple el enunciado, mezcla la analítica territorial con la auditoría y rompe la separación de funciones. Rechazada.

- **Argumento (Argument):** 
  Un rol propio de solo lectura cumple el enunciado y mantiene la separación de funciones: quien audita no gestiona incidencias ni analiza el territorio. Validar en el microservicio un token emitido por el monolito evita compartir la sesión y que el monolito tenga que intermediar cada consulta, de modo que el dashboard de auditoría no depende de la disponibilidad del monolito en cada petición.

- **Implicaciones (Implications):** 
  - En la implementación hay que actualizar `Role`, `SecurityConfiguration`, `AuthContext.jsx` y la tabla de permisos de `acuerdo-api.md`.
  - La entrada de menú del dashboard de auditoría solo se muestra a `AUDITOR` y `ADMIN` (D-F5-06, sin ADR).
  - Concesión: hay que emitir y firmar tokens y distribuir la clave de verificación al microservicio (D-ARQ-02).
  - La sesión, BCrypt y el RBAC del monolito de ADR-12 siguen en vigor; este ADR solo añade un rol y la autorización del microservicio.

- **Decisiones relacionadas (Related decisions):** 
  - *[ADR-12](ADR-12-autenticacion-multirol-bcrypt-rbac.md):* Autenticación multirol con sesiones, BCrypt y RBAC. Amplía ADR-12: pasa de cinco a seis roles; la sesión, BCrypt y el RBAC del monolito siguen vigentes.
  - *[ADR-13](ADR-13-observabilidad-local-actuator-prometheus.md):* Observabilidad local con Actuator. El microservicio aplica la misma política: `/actuator/health` público y el resto de Actuator para `ADMIN`.
  - *[ADR-17](ADR-17-autenticacion-entre-servicios.md):* Autenticación entre servicios y usuarios de microservicios; el flujo de tokens se concreta en su nota de implementación (Issue #111).
  - *[ADR-18](ADR-18-proxy-entrada-servicios.md):* Proxy de entrada para el acceso del dashboard al microservicio.
  - *[ADR-34](ADR-34-catalogo-esquema-eventos-auditoria.md):* Catálogo y esquema de los eventos de auditoría. Incluye `UserRoleChanged` y el rol del actor en cada evento.
  - *[ADR-36](ADR-36-base-datos-auditoria-solo-insercion.md):* Base de datos de auditoría de solo inserción. Los datos que protege esta autorización.

- **Requisitos relacionados (Related requirements):** 
  - **RF01:** Gestión de identidad y usuarios (alta de cuentas `AUDITOR` por `ADMIN`).
  - **RF02:** Permisos por rol.
  - **RF18:** Auditoría (acceso restringido al registro).
  - **F5:** Nuevo rol de auditor que, junto con los administradores, accede a la información de auditoría.

- **Artefactos relacionados (Related artifacts):** 
  Previstos para la implementación; ninguno está implementado todavía:
  - `Role` (valor `AUDITOR`), `SecurityConfiguration` y `POST /api/admin/users` en el monolito.
  - `frontend/src/context/AuthContext.jsx` (visibilidad por rol).
  - `docs/api/acuerdo-api.md` (tabla de permisos por rol).
  - Endpoints `/api/audit/**` y `/actuator/health` del microservicio.
  - Evento `UserRoleChanged` en el tema `urbanpulse.user-events`.

- **Principios relacionados (Related principles):** 
  - **Mínimo privilegio:** `AUDITOR` solo lee, y solo `ADMIN` crea auditores.
  - **Separación de funciones:** auditar, gestionar incidencias y analizar el territorio son roles distintos.
  - **Defensa en profundidad:** cada servicio valida el token y el rol aunque haya un proxy de entrada.

- **Notas (Notes):** 
  Registrado en la Issue #104. Decisión de origen: [D-F5-05](../design-docs/documento-diseno.md#d-f5-05-rol-auditor-y-autorización-en-el-microservicio), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  D-F5-05 dejaba abierto si ADR-12 se sustituía o se complementaba; se complementa, como propone la [sección 5.1](../design-docs/documento-diseno.md#51-adrs-existentes-afectados) del documento.
  Cuestiones abiertas de la sección 6.6 que afectan a este ADR:
  - Mecanismo del token de acceso (D-ARQ-02).
  - Si el auditor debe ver el nombre y el email de quien hizo cada cambio, o le basta con su UUID y su rol.
  - Si hay que auditar también las consultas de los auditores (quién consultó qué).

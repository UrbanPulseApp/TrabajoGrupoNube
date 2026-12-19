# ADR-17: Autenticación entre servicios y de los usuarios en los microservicios

- **Asunto (Issue):**
  F4 y F5 necesitan autorizar peticiones sin compartir la sesión HTTP del monolito. Deben distinguirse la identidad de un usuario y la identidad técnica de una llamada entre servicios, manteniendo el RBAC y el principio de mínimo privilegio.

- **Decisión (Decision):**
  Mantener la sesión/cookie actual para la SPA y el monolito; no compartirla con F4/F5. Adoptar JWT firmados de vida limitada como formato de token candidato:
  - El monolito emite tokens de usuario para los microservicios con solo la identidad y los roles necesarios.
  - Las llamadas técnicas usan una identidad de servicio y permisos mínimos, diferenciados de la identidad de usuario.
  - Cada microservicio valida localmente la firma, el emisor, la audiencia y los permisos antes de autorizar cada endpoint.
  - F5 limita `/api/audit/**` a `AUDITOR` y `ADMIN`; F4 autoriza la identidad técnica prevista para consultar contexto.
  El algoritmo, la duración exacta, la distribución/rotación de claves y el mecanismo de revocación quedan pendientes de acuerdo antes de exponer las APIs. Se fijan en la nota de implementación de la Issue #111 (al final de este documento).

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Seguridad / Identidad entre servicios.

- **Supuestos (Assumptions):**
  - El monolito sigue siendo la autoridad de identidad de los usuarios durante esta iteración.
  - F4 y F5 pueden validar tokens localmente sin consultar la sesión del monolito en cada petición.
  - El proxy de entrada no sustituye la autenticación ni la autorización en cada servicio.

- **Restricciones (Constraints):**
  - No compartir cookies de sesión entre el monolito y los microservicios.
  - No tratar `incidentId`, `eventId` ni `X-Request-ID` como credenciales; conocer un UUID no concede acceso.
  - Validar firma, emisor, audiencia y permisos en cada microservicio, y aplicar autorización por recurso.
  - Mantener TLS en los entornos expuestos y custodiar claves/tokens fuera del repositorio y de los logs.
  - No almacenar tokens de usuario persistentes en el navegador; acordar el flujo de entrega y renovación con la arquitectura de acceso antes de implementar.

- **Posiciones (Positions):**
  1. **JWT de vida limitada para usuarios y tokens de identidad técnica para servicios (Seleccionada):** desacopla sesiones, permite validación local y soporta privilegios específicos; requiere gestionar claves, expiración y revocación.
  2. **Compartir la sesión/cookie del monolito:** reutiliza el login existente, pero acopla los servicios a la sesión y amplía la frontera de confianza y la complejidad de CSRF/CORS.
  3. **Claves estáticas compartidas:** es sencilla inicialmente, pero no establece una identidad de usuario verificable, dificulta la rotación y tiene un impacto alto si se filtra una clave.

- **Argumento (Argument):**
  Los tokens firmados separan autenticación de usuario y de servicio, y evitan propagar sesiones a nuevos componentes. La validación local y la autorización explícita en F4/F5 mantienen el aislamiento de cada servicio; los permisos mínimos reducen el impacto de una credencial comprometida.

- **Implicaciones (Implications):**
  - El monolito necesita un mecanismo de emisión de tokens y F4/F5 validadores configurados con sus audiencias y permisos.
  - La integración debe definir rotación y distribución de claves, expiración, renovación y revocación antes del despliegue.
  - Actualizar el RBAC de F5 con `AUDITOR` y `ADMIN`; el rol `AUDITOR` no recibe permisos operativos sobre incidencias.
  - Coordinar cómo llega la SPA al dashboard de auditoría con ADR-18, sin debilitar la validación del token en F5.

- **Decisiones relacionadas (Related decisions):**
  - [D-ARQ-02](../design-docs/documento-diseno.md#d-arq-02-autenticación-entre-servicios-y-de-los-usuarios-en-los-microservicios): identidad de usuario y técnica, validación local y JWT candidato.
  - [ADR-12](ADR-12-autenticacion-multirol-bcrypt-rbac.md): sesión, BCrypt y RBAC vigentes para el monolito.
  - [ADR-10](ADR-10-estandarizacion-identificadores-uuid-idor.md): UUID opacos que no sustituyen autorización.
  - [ADR-37](ADR-37-rol-auditor-autorizacion-microservicio.md): roles y permisos del microservicio de auditoría.
  - [ADR-18](ADR-18-proxy-entrada-servicios.md): punto de entrada para el frontend.

- **Requisitos relacionados (Related requirements):**
  - **RF01:** identidad y acceso.
  - **RF02:** permisos por rol.
  - **F4/F5:** autenticación y autorización de los microservicios.
  - **RA2:** trazabilidad separada de identidad/autorización.

- **Artefactos relacionados (Related artifacts):**
  - Emisión de tokens en el monolito y validadores en F4/F5.
  - Reglas de autorización de F4 y `/api/audit/**` de F5.
  - Tabla de permisos de `docs/api/acuerdo-api.md`.

- **Principios relacionados (Related principles):**
  - **Mínimo privilegio:** cada identidad recibe solo los permisos necesarios.
  - **Defensa en profundidad:** cada servicio valida y autoriza sus peticiones.
  - **Separación de identidades:** usuario autenticado y servicio llamante son principales distintos.

- **Notas (Notes):**
  Registrado en la Issue #100. Decisión de origen: [D-ARQ-02](../design-docs/documento-diseno.md#d-arq-02-autenticación-entre-servicios-y-de-los-usuarios-en-los-microservicios), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  JWT es el formato candidato aprobado en el diseño; el diseño no seleccionó el algoritmo, la expiración ni la gestión de claves, que fija la nota siguiente.

  **Nota de implementación (Issue #111, monolito):** fija los puntos que la decisión dejaba pendientes.
  - **Algoritmo: RS256** (firma asimétrica RSA de 2048 bits). Solo el monolito tiene la clave privada; F4 y F5 reciben solo la pública, así que un microservicio comprometido puede validar tokens pero no fabricarlos. Con HS256 (secreto compartido) cualquier servicio que valida también podría firmar.
  - **Duración: 5 minutos** para tokens de usuario y técnicos (`urbanpulse.security.tokens.*-token-ttl`). No hay token de refresco: la SPA pide otro con su sesión cuando caduca.
  - **Revocación:** por expiración corta, sin lista negra. Un cambio de rol o el cierre de sesión se aplican, como mucho, a los 5 minutos; el rol se lee de la base de datos cada vez que se emite un token.
  - **Distribución de claves:** variables de entorno con la clave en Base64 (DER) en una línea, o PEM. `JWT_PRIVATE_KEY` (PKCS#8) solo en el monolito; `JWT_PUBLIC_KEY` (X.509) en F4 y F5. `scripts/generate-jwt-keys.sh` genera una pareja de desarrollo; nunca se versionan. Se descarta publicar un endpoint JWKS en el monolito: añadiría una dependencia en tiempo de ejecución de F4/F5 hacia el monolito para algo que cambia muy pocas veces.
  - **Rotación:** la cabecera lleva `kid` = huella RFC 7638 de la clave pública. `JWT_PUBLIC_KEY` admite varias claves separadas por comas: se añade la nueva en los servicios, se cambia la privada del monolito y, pasados 5 minutos, se retira la antigua.
  - **Contenido del token:** `iss=urbanpulse-monolith`, una sola `aud`, `iat`, `exp`, `jti` y `sub`. Token de usuario: `sub` = UUID del usuario y `role`; sin correo ni nombre. Token técnico: `sub=urbanpulse-monolith` y `scope`.
  - **Audiencias y permisos:** `urbanpulse-audit` solo se emite a `AUDITOR` y `ADMIN` (ADR-37); `urbanpulse-context` solo como token técnico con `scope=context:read`, nunca a un usuario. Un token de una audiencia no sirve en el otro servicio.
  - **Emisión a la SPA:** `POST /api/auth/tokens` con la sesión y CSRF, respuesta con `Cache-Control: no-store`. El frontend lo guarda solo en memoria (`ServiceTokenService.js`), lo renueva 30 s antes de caducar y lo borra al cerrar sesión. Sin clave configurada el endpoint responde `503` y el resto del monolito funciona igual.
  - **Identidad técnica:** `ServiceTokenProvider` reutiliza el token hasta 30 s antes de caducar y `ServiceAuthorizationInterceptor` lo añade como `Authorization: Bearer`. Se registra solo en el cliente de F4 (#127), no en todos los `RestTemplate`, para no enviar credenciales a APIs externas.
  - **Validación en F4/F5:** `com.urbanpulse.security.token.JwtValidation` es la implementación de referencia (firma RS256 por `kid`, emisor, audiencia, expiración y conversión de `role`/`scope` en autoridades `ROLE_*`/`SCOPE_*`), con sus pruebas. Cada microservicio la copia en vez de compartir una librería, igual que el filtro de ADR-21.

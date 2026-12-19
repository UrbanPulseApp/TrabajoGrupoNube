# ADR-18: Acceso del frontend a los servicios mediante un proxy de entrada

- **Asunto (Issue):**
  La SPA necesita acceder a las funciones de F5 sin conocer nombres DNS internos de Docker ni depender de las direcciones de despliegue de cada servicio. La exposición de varias APIs también afecta a TLS, CORS y la configuración del origen web.

- **Decisión (Decision):**
  Usar un punto de entrada/reverse proxy mínimo que enruta por prefijo las peticiones del mismo origen hacia el monolito y los microservicios que necesite el frontend. El proxy no agrega respuestas ni contiene lógica de negocio. La tecnología, los prefijos públicos y el lugar de despliegue se acuerdan antes de implementar; esta decisión no afirma que el proxy ya exista.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Arquitectura / Acceso a servicios.

- **Supuestos (Assumptions):**
  - La SPA del dashboard de auditoría debe consumir la API de F5 desde el origen público aprobado.
  - Las APIs internas de F4 no se exponen directamente al navegador; el monolito las consume según ADR-31.
  - El proxy enruta y termina/configura el tráfico de entrada según el despliegue, pero cada servicio conserva la responsabilidad de autorizar sus recursos.

- **Restricciones (Constraints):**
  - Mantener rutas estables para el frontend y evitar nombres DNS de contenedores en el código cliente.
  - No implementar en el proxy reglas de negocio, agregación de servicios ni autorización sustitutiva de la validación en F5.
  - Usar TLS en los entornos expuestos y limitar CORS al origen aprobado si corresponde; CORS no es un control de acceso.
  - No fijar tecnología ni topología no seleccionadas en D-ARQ-03.

- **Posiciones (Positions):**
  1. **Proxy de entrada por prefijos, sin lógica de negocio (Seleccionada):** proporciona un origen y rutas públicas estables, evitando que el frontend conozca la topología interna; añade un componente que mantener.
  2. **Llamadas directas del navegador a cada servicio:** reduce infraestructura, pero expone cada API y exige coordinar direcciones, TLS, CORS y credenciales por servicio.

- **Argumento (Argument):**
  Un proxy limitado a enrutamiento desacopla el frontend de la topología de despliegue sin convertirse en un segundo backend. Mantener autorización en cada servicio conserva la defensa en profundidad aunque todas las peticiones entren por el mismo punto.

- **Implicaciones (Implications):**
  - Configurar el enrutamiento y TLS en desarrollo/despliegue, y acordar las rutas públicas con los responsables de F5.
  - Configurar el cliente React para usar rutas del mismo origen, no hostnames de Docker ni URLs de servicios internos.
  - F5 valida el token y el rol del usuario aunque la petición llegue a través del proxy.
  - El mecanismo para proporcionar/renovar el token de usuario de ADR-17 debe acordarse con la implementación del frontend; el proxy no lo resuelve por sí solo. Acordado en la Issue #111: la SPA lo pide a `POST /api/auth/tokens`, lo guarda solo en memoria y lo envía como `Authorization: Bearer` a `/api/audit/**`, que el proxy reenvía sin tocar la cabecera.

- **Decisiones relacionadas (Related decisions):**
  - [D-ARQ-03](../design-docs/documento-diseno.md#d-arq-03-acceso-del-frontend-a-los-servicios-api-gateway): proxy/reverse proxy mínimo.
  - [ADR-17](ADR-17-autenticacion-entre-servicios.md): autenticación del usuario y validación de tokens en los servicios.
  - [ADR-37](ADR-37-rol-auditor-autorizacion-microservicio.md): autorización del dashboard de auditoría.
  - [ADR-31](ADR-31-api-contexto-externo-monolito.md): F4 se consulta desde el monolito, no desde el navegador.

- **Requisitos relacionados (Related requirements):**
  - **D-ARQ-03:** acceso del frontend a los servicios.
  - **F5:** acceso del dashboard de auditoría a la API de F5.

- **Artefactos relacionados (Related artifacts):**
  - Configuración del reverse proxy y rutas por prefijo.
  - Cliente `AuditService.js` previsto para la SPA.
  - Configuración de TLS, origen y CORS del entorno.

- **Principios relacionados (Related principles):**
  - **Bajo acoplamiento:** el frontend no conoce la topología interna.
  - **Defensa en profundidad:** el proxy no reemplaza la autorización de los servicios.
  - **Simplicidad:** el punto de entrada solo enruta y no replica lógica de aplicación.

- **Notas (Notes):**
  Registrado en la Issue #100. Decisión de origen: [D-ARQ-03](../design-docs/documento-diseno.md#d-arq-03-acceso-del-frontend-a-los-servicios-api-gateway), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  La tecnología, las rutas y la ubicación del proxy permanecen pendientes de validación técnica.

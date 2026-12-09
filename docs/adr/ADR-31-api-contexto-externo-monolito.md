# ADR-31: API que el microservicio de contexto expone al monolito

- **Asunto (Issue):**
  El monolito necesita obtener contexto para una incidencia sin compartir bases de datos ni obligar al navegador a consultar F4. La arquitectura aprobada distingue REST síncrono para F4 y eventos para auditoría.

- **Decisión (Decision):**
  - **REST interno:** `GET /internal/context/incidents/{incidentId}?latitude=...&longitude=...&radiusMeters=100`, con UUID del monolito, coordenadas válidas y radio acotado.
  - **DTO `ExternalContextResponse`:** `incidentId`, `district`, `neighborhood`, `address`, `weatherSummary`, `trafficStatus`, `capturedAt`, `observations`, `nearbyAssets`, `availability` y estado/fecha por fuente. Consultar polígonos, activos y observaciones persistidos en F4; utilizar el último dato meteorológico válido no posterior a la consulta.
  - **Respuesta acotada:** hasta los 50 activos más próximos y `truncated` si se supera el límite; radio de 100 m y máximo de activos como valores iniciales a validar. No es lectura masiva; otros listados nuevos siguen D-RA1-01 (ADR-20).
  - **Seguridad:** validar token técnico con audiencia F4 y permiso de lectura según D-ARQ-02 (ADR-17). Propagar `X-Request-ID` según D-RA2-02 (ADR-21). El UUID no autentica ni exige consultar la BD de incidencias.
  - **Contrato de fallos:** consulta válida sin datos devuelve disponibilidad explícita, no `404` de incidencia; `400` para coordenadas/radio inválidos, `401/403` para falta de autenticación/autorización y `503` si F4 no puede consultar su BD.
  - El navegador sigue llamando a `GET /api/incidents/{id}/context` del monolito; adaptar `UrbanContextResponse` de forma aditiva, conservando campos existentes y añadiendo procedencia, fechas, disponibilidad por fuente y `truncated`.

- **Estado (Status):**
  Aceptada.

- **Grupo (Group):**
  Integración / Comunicación entre servicios.

- **Supuestos (Assumptions):**
  - El monolito es propietario del UUID y de la incidencia.
  - F4 puede responder desde su BD sin llamar a proveedores durante el alta.

- **Restricciones (Constraints):**
  - API interna, no expuesta al navegador; identidad técnica y privilegios mínimos.
  - DTOs sin entidades JPA, credenciales ni datos del ciudadano.
  - Correlación uniforme y errores acordes con ADR-06 y RA2; aplicar límites de espera y degradación de ADR-33.

- **Posiciones (Positions):**
  1. **REST interno con consulta acotada por incidencia y ubicación (Seleccionada):** respuesta agregada y contrato sencillo; requiere timeout y respuestas parciales.
  2. **Publicar cambios de fuentes para replicarlos en el monolito:** consultas locales, pero duplica datos externos, complica sincronización y difumina la titularidad. Rechazada.

- **Argumento (Argument):**
  REST se ajusta al patrón de consulta-respuesta de F4. Mantiene una única autoridad sobre los datos externos y evita acoplar el frontend a contenedores o a esquemas de BD. El contrato permite distinguir la falta de datos de un error del servicio.

- **Implicaciones (Implications):**
  - Implementar controlador y cliente REST, autorización técnica y mapeo de DTOs.
  - Definir el contrato definitivo en `docs/api/acuerdo-api.md`, coordinar con frontend y arquitectura; conservar API pública existente.
  - Probar autorización, correlación, coordenadas/radio inválidos, ausencia de datos, truncamiento y caída de BD.

- **Decisiones relacionadas (Related decisions):**
  - *[ADR-16](ADR-16-estilo-comunicacion-servicios.md):* Estilo mixto de comunicación; REST para F4.
  - *[ADR-17](ADR-17-autenticacion-entre-servicios.md):* Autenticación entre servicios.
  - *[ADR-20](ADR-20-formato-comun-paginacion.md):* Paginación común para listados masivos.
  - *[ADR-21](ADR-21-identificador-correlacion-peticiones.md):* Correlación de peticiones.
  - *[ADR-22](ADR-22-patrones-resiliencia-componentes.md):* Límites de espera y resiliencia en llamadas a F4.
  - *[ADR-06](ADR-06-manejador-global-excepciones-api.md):* Formato de errores.
  - *[ADR-10](ADR-10-estandarizacion-identificadores-uuid-idor.md):* UUID y autorización.
  - *[ADR-30](ADR-30-base-datos-contexto-externo-modelo-normalizado.md):* Datos consultados en F4.
  - *[ADR-32](ADR-32-destino-contexto-mocks-gecor.md):* Snapshot y API del monolito.
  - *[ADR-33](ADR-33-degradacion-controlada-contexto-externo.md):* Degradación y límites de espera.

- **Requisitos relacionados (Related requirements):**
  - **RF21:** Contexto urbano.
  - **RF23:** Contexto externo.
  - **F4:** Consulta de contexto por el monolito.
  - **RA1:** Paginación de lecturas masivas.
  - **RA2:** Trazabilidad por UUID.
  - **RA3:** Resiliencia.

- **Artefactos relacionados (Related artifacts):**
  Previstos para la implementación; los cambios descritos aún no están implementados:
  - Endpoint interno `GET /internal/context/incidents/{incidentId}` y DTO `ExternalContextResponse`.
  - Cliente REST del monolito y `UrbanContextResponse`.
  - `docs/api/acuerdo-api.md`, `UrbanContextPanel` y pruebas de contrato.

- **Principios relacionados (Related principles):**
  - **Mínimo privilegio:** identidad técnica y autorización por recurso.
  - **Design-First y Repo-as-Context:** mantener contrato, diseño y código coherentes.
  - **Separación de responsabilidades:** el frontend no accede directamente a F4.

- **Notas (Notes):**
  Registrado en la Issue #103. Decisión de origen: [D-F4-05](../design-docs/documento-diseno.md#d-f4-05-api-que-el-microservicio-expone-al-monolito), aceptada por el cliente el 2026-12-01 ([acta](../design-docs/validacion-cliente.md)).
  Los parámetros definitivos, nombres de permisos, contrato de errores y mecanismo de tokens se coordinan con arquitectura antes de implementar. Los valores 100 m y 50 activos son iniciales, no umbrales de rendimiento verificados.

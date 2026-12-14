# ADR-15: Imágenes de incidencias en Cloudinary y transición de adjuntos

- **Asunto (Issue):**
  F2 solicita almacenar externamente las imágenes adjuntas a incidencias. Las decisiones D-F2-01, D-F2-02 y D-F2-03 fueron aceptadas por el cliente en [#81](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/81) y se describen en el [documento de diseño](../design-docs/documento-diseno.md#63-imágenes-en-un-servicio-externo-f2). Este ADR cubre las fases B y C de F2 en [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86) y forma parte de [#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80).

- **Decisión (Decision):**
  Usar Cloudinary para las imágenes nuevas asociadas a incidencias. El navegador envía el archivo al backend, que valida el tamaño, el contenido y el formato antes de subirlo con el SDK del servidor. Cloudinary recibe solo `jpg`, `jpeg`, `png` o `webp`, con un `public_id` único generado en backend y ligado a la incidencia. El API secret permanece exclusivamente en backend.

  Antes de iniciar la carga, PostgreSQL reserva un cupo bajo bloqueo de la incidencia. El máximo de cuatro cuenta adjuntos confirmados y cargas pendientes. Solo se crea `Attachment` tras verificar la respuesta de Cloudinary. Una reserva caducada mantiene el identificador necesario para conciliar y borrar activos huérfanos; los fallos de borrado registran el error e intentos y se reintentan periódicamente.

  PostgreSQL conserva los metadatos y referencias del proveedor, pero no los bytes. La galería usa la URL HTTPS de Cloudinary. Los PDF y los adjuntos creados antes de esta decisión permanecen en el sistema de archivos local y siguen sirviéndose desde el backend. No se realizará una migración masiva como parte de esta decisión.

- **Estado (Status):**
  Aceptada. Validada por el cliente en [#81](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/81); ADR-15 reservado en [#82](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/82).

- **Grupo (Group):**
  Datos / Almacenamiento / Integración externa.

- **Supuestos (Assumptions):**
  - Cloudinary es el proveedor acordado; `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` y `CLOUDINARY_API_SECRET` se configuran por entorno.
  - Se mantienen los límites actuales de cuatro evidencias por incidencia y 10 MB por archivo.
  - Las imágenes admitidas son JPEG, PNG y WEBP. PDF continúa local.
  - Una incidencia puede registrarse aunque no se adjunte una foto o Cloudinary no esté disponible.
  - La política de acceso público/privado, retención, región de tratamiento y datos personales sigue abierta según §7.6 del documento de diseño.

- **Restricciones (Constraints):**
  - `CLOUDINARY_API_SECRET` nunca se envía al navegador, se persiste en la base de datos o se escribe en logs.
  - Solo los roles `CITIZEN`, `OPERATOR` y `ADMIN` pueden subir evidencias.
  - El identificador Cloudinary se genera en el servidor bajo la carpeta de la incidencia y no se sobrescribe.
  - El backend valida los bytes antes de contactar Cloudinary; no confía en el MIME declarado por el navegador. El parámetro del proveedor `allowed_formats` aplica además la lista permitida durante la subida.
  - Si Cloudinary no está configurado o falla, la carga devuelve un error recuperable y no crea metadatos de un activo no verificado. El alta de la incidencia no depende de la carga de la imagen.
  - La entrega actual usa URLs públicas de Cloudinary para conservar el comportamiento previo de consulta de evidencias. No habilitar el proveedor en un despliegue público hasta acordar acceso, retención y tratamiento de datos personales con el cliente.
  - Una reserva expira tras un intervalo acotado y es conciliada por una tarea periódica. El fallo de compensación se registra y mantiene la reserva para reintento.

- **Posiciones (Positions):**
  1. **Enviar la imagen al backend y reenviarla a Cloudinary (Seleccionada):** permite rechazar el tamaño antes de almacenar el objeto remoto y validar el contenido en el límite de confianza. Añade ancho de banda y memoria temporal en el monolito.
  2. **Subida directa firmada del navegador a Cloudinary:** reduce el tráfico del monolito, pero no permite aplicar el límite estricto de 10 MB a cada carga mediante una firma; la validación del cliente puede eludirse.
  3. **Mantener todas las imágenes en el disco local:** evita dependencia externa, pero no resuelve el almacenamiento compartido entre réplicas ni ofrece CDN y transformaciones gestionadas.
  4. **Guardar los bytes en PostgreSQL:** simplifica el despliegue de ficheros, pero incrementa el tamaño de la base y de sus copias de seguridad.

- **Argumento (Argument):**
  La opción seleccionada cumple F2 y mantiene el API secret en backend. La API recibe y valida los bytes antes de enviarlos al proveedor, de modo que el tamaño y formato se aplican antes de guardar el objeto remoto. Las reservas persistentes hacen atómico el cupo entre solicitudes simultáneas y sirven como cola de conciliación si la base de datos o el borrado compensatorio fallan. Cloudinary sirve las imágenes por HTTPS y mantiene sus bytes fuera de PostgreSQL. El tratamiento diferenciado permite que el cambio no rompa adjuntos existentes ni el flujo de PDF.

- **Implicaciones (Implications):**
  - Añadir el SDK Java de Cloudinary y configuración de servidor mediante variables de entorno.
  - Mantener `POST /api/incidents/{id}/attachments` como carga multipart autenticada; validar tamaño máximo de 10 MB, magic bytes y MIME antes de llamar al proveedor.
  - Añadir `AttachmentUploadReservation`, bloqueo pesimista por incidencia y conciliación periódica que borra cargas caducadas, registra errores e intenta de nuevo.
  - Añadir a `Attachment` el proveedor, los identificadores Cloudinary y la URL HTTPS. Las filas antiguas sin proveedor se interpretan como `LOCAL`.
  - Adaptar el frontend para enviar imágenes al backend y mostrar la URL de entrega; PDF conserva la subida y descarga del backend.
  - Una caída de Cloudinary produce un error recuperable en la carga de imagen; el reporte se puede conservar sin foto, de acuerdo con ADR-04.
  - No se añade en esta fase un endpoint para borrar adjuntos por el usuario.

- **Decisiones relacionadas (Related decisions):**
  - [D-F2-01, D-F2-02 y D-F2-03](../design-docs/documento-diseno.md#63-imágenes-en-un-servicio-externo-f2): elección de Cloudinary, límites y transición de adjuntos.
  - [ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md): la indisponibilidad de imagen no bloquea la creación de la incidencia; las compensaciones fallidas quedan para reintento.
  - [ADR-07](ADR-07-almacenamiento-adjuntos-evidencias.md): sigue vigente para adjuntos locales antiguos y PDF.
  - [ADR-12](ADR-12-autenticacion-multirol-bcrypt-rbac.md): roles permitidos para cargar evidencias.

- **Requisitos relacionados (Related requirements):**
  - F2: servicio externo para almacenar las imágenes de incidencias.
  - F2/RA3: degradación ante indisponibilidad del proveedor.
  - RF05 y RF13: evidencias de incidencias y resolución.

- **Artefactos relacionados (Related artifacts):**
  - `Attachment`, `AttachmentUploadReservation`, `AttachmentService`, `AttachmentController` y `AttachmentResponse`.
  - `CloudinaryConfiguration`, `AttachmentUploadReconciliationJob` y variables de entorno documentadas en `.env.example`.
  - `IncidentService.js` y `Gallery.jsx`.
  - [Documento de diseño, §6.3](../design-docs/documento-diseno.md#63-imágenes-en-un-servicio-externo-f2) y registro de decisiones, §8.1.

- **Principios relacionados (Related principles):**
  - **Separación de datos relacionales y binarios:** los bytes permanecen fuera de PostgreSQL.
  - **Seguridad por defecto:** secretos solo en backend, validación en servidor, autorización y formatos permitidos.
  - **Degradación controlada:** la indisponibilidad de un proveedor opcional de imágenes no invalida el reporte.
  - **Recuperación explícita:** un activo remoto no se abandona sin una reserva y un proceso de reintento.

- **Notas (Notes):**
  Este ADR amplía ADR-07; no lo elimina ni lo sustituye. Los adjuntos antiguos y PDF continúan en disco. La carga directa se descartó en la implementación para que el límite de 10 MB no dependa de la validación del navegador; Cloudinary indica que su control de tamaño de Widget es del lado del cliente y que el límite de servidor depende de la cuenta ([documentación](https://cloudinary.com/documentation/upload_widget_reference)). La política de privacidad pendiente de §7.6 del documento de diseño debe acordarse antes de habilitar el proveedor en producción.

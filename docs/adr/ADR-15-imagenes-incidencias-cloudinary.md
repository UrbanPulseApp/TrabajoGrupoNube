# ADR-15: Imágenes de incidencias en Cloudinary y transición de adjuntos

- **Asunto (Issue):**
  F2 solicita almacenar externamente las imágenes adjuntas a incidencias. Las decisiones D-F2-01, D-F2-02 y D-F2-03 fueron aceptadas por el cliente en [#81](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/81) y se describen en el [documento de diseño](../design-docs/documento-diseno.md#63-imágenes-en-un-servicio-externo-f2). Este ADR cubre las fases B y C de F2 en [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86) y forma parte de [#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80).

- **Decisión (Decision):**
  Usar Cloudinary para las imágenes nuevas asociadas a incidencias. El navegador sube el archivo directamente mediante una firma temporal generada por el backend para un `public_id` único ligado al UUID de la incidencia. El API secret permanece exclusivamente en el backend. Tras la carga, el cliente comunica el `public_id`, la versión y la firma de respuesta; el backend verifica la firma, consulta el activo y valida su pertenencia, formato y tamaño antes de crear `Attachment`.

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
  - Solo los roles `CITIZEN`, `OPERATOR` y `ADMIN` pueden solicitar la firma o confirmar una carga.
  - El identificador firmado se genera en el servidor bajo la carpeta de la incidencia. La confirmación rechaza identificadores que no pertenezcan a ella.
  - El backend verifica la respuesta del proveedor y consulta el activo; no confía en el MIME, tamaño o URL declarados por el navegador.
  - Si Cloudinary no está configurado o falla, la carga devuelve un error recuperable y no crea metadatos de un activo no verificado. El alta de la incidencia no depende de la carga de la imagen.
  - La entrega actual usa URLs públicas de Cloudinary para conservar el comportamiento previo de consulta de evidencias. No habilitar el proveedor en un despliegue público hasta acordar acceso, retención y tratamiento de datos personales con el cliente.
  - Si falla la persistencia local tras la carga remota, se intenta borrar el activo remoto. Un fallo de compensación requiere conciliación de activos huérfanos.

- **Posiciones (Positions):**
  1. **Subida directa firmada a Cloudinary y metadatos en PostgreSQL (Seleccionada):** reduce el tráfico del monolito; el secreto no sale del servidor y el backend verifica el activo antes de asociarlo.
  2. **Enviar la imagen al backend y reenviarla a Cloudinary:** permite validar los bytes antes de enviarlos, pero duplica el tráfico y carga la memoria/ancho de banda del monolito.
  3. **Mantener todas las imágenes en el disco local:** evita dependencia externa, pero no resuelve el almacenamiento compartido entre réplicas ni ofrece CDN y transformaciones gestionadas.
  4. **Guardar los bytes en PostgreSQL:** simplifica el despliegue de ficheros, pero incrementa el tamaño de la base y de sus copias de seguridad.

- **Argumento (Argument):**
  La opción seleccionada cumple F2 y mantiene el API secret en backend. La subida directa evita transportar imágenes por el monolito; la firma y la verificación posterior evitan aceptar referencias arbitrarias. Cloudinary sirve las imágenes por HTTPS y mantiene sus bytes fuera de PostgreSQL. El tratamiento diferenciado permite que el cambio no rompa adjuntos existentes ni el flujo de PDF.

- **Implicaciones (Implications):**
  - Añadir el SDK Java de Cloudinary y configuración de servidor mediante variables de entorno.
  - Añadir endpoints autenticados para generar la firma y confirmar la carga.
  - Añadir a `Attachment` el proveedor, los identificadores Cloudinary y la URL HTTPS. Las filas antiguas sin proveedor se interpretan como `LOCAL`.
  - Adaptar el frontend para enviar imágenes a Cloudinary y mostrar la URL de entrega; PDF conserva la subida y descarga del backend.
  - Una caída de Cloudinary produce un error recuperable en la carga de imagen; el reporte se puede conservar sin foto, de acuerdo con ADR-04.
  - No se añade en esta fase un endpoint para borrar adjuntos. Si se incorpora, tendrá que autorizarse y borrar el activo remoto, con reintentos ante fallos.

- **Decisiones relacionadas (Related decisions):**
  - [D-F2-01, D-F2-02 y D-F2-03](../design-docs/documento-diseno.md#63-imágenes-en-un-servicio-externo-f2): elección de Cloudinary, flujo firmado, límites y transición de adjuntos.
  - [ADR-04](ADR-04-degradacion-controlada-fuentes-externas.md): la indisponibilidad de imagen no bloquea la creación de la incidencia.
  - [ADR-07](ADR-07-almacenamiento-adjuntos-evidencias.md): sigue vigente para adjuntos locales antiguos y PDF.
  - [ADR-12](ADR-12-autenticacion-multirol-bcrypt-rbac.md): roles permitidos para cargar evidencias.

- **Requisitos relacionados (Related requirements):**
  - F2: servicio externo para almacenar las imágenes de incidencias.
  - F2/RA3: degradación ante indisponibilidad del proveedor.
  - RF05 y RF13: evidencias de incidencias y resolución.

- **Artefactos relacionados (Related artifacts):**
  - `Attachment`, `AttachmentService`, `AttachmentController` y `AttachmentResponse`.
  - `CloudinaryConfiguration` y variables de entorno documentadas en `.env.example`.
  - `IncidentService.js` y `Gallery.jsx`.
  - [Documento de diseño, §6.3](../design-docs/documento-diseno.md#63-imágenes-en-un-servicio-externo-f2) y registro de decisiones, §8.1.

- **Principios relacionados (Related principles):**
  - **Separación de datos relacionales y binarios:** los bytes permanecen fuera de PostgreSQL.
  - **Seguridad por defecto:** secretos solo en backend, firma limitada, autorización y verificación del activo.
  - **Degradación controlada:** la indisponibilidad de un proveedor opcional de imágenes no invalida el reporte.

- **Notas (Notes):**
  Este ADR amplía ADR-07; no lo elimina ni lo sustituye. Los adjuntos antiguos y PDF continúan en disco. La integración sigue la guía oficial de [subida directa firmada de Cloudinary](https://cloudinary.com/documentation/java_image_and_video_upload). La política de privacidad pendiente de §7.6 del documento de diseño debe acordarse antes de habilitar el proveedor en producción.

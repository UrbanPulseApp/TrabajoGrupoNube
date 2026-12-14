# Acta de validación con el cliente: iteración 2

Validación del [documento de diseño](documento-diseno.md) de la iteración 2, registrada en la issue [#81](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/81). Solo las decisiones Aceptadas o Modificadas por el cliente pasan a ADR.

| Dato | Valor |
|---|---|
| Fecha | 2026-12-01 |
| Cliente | Profesor de la asignatura |
| Asistentes del equipo | @NachoGarcia15, @JavierSantiburcio, @MarioMerZap, @IvanPDcode y @GregorioMerchan |
| Versión presentada | 0.1 (entregada en el Campus Virtual el 2026-11-30) |
| Resultado | Aprobado sin cambios |

## 1. Comentarios

| Sección o decisión | Tipo | Comentario | Respuesta o acción |
|---|---|---|---|
| Documento completo | Aclaración | El cliente da por bueno el documento tal como se entregó, sin objeciones ni cambios. | Todas las decisiones pasan a Aceptada y el documento se marca como aprobado (versión 1.0). |
| Preguntas Q-1 a Q-5 (sección 11) | Aclaración | Al aprobar el documento sin cambios, se aplica lo que ya proponía cada decisión. | Se pasan a la sección 11.1, Problemas resueltos, con la decisión final de cada una. |

## 2. Estado final de las decisiones

| Decisiones | Sección | Estado final | Cambios pedidos | ADR |
|---|---|---|---|---|
| D-ARQ-01 a D-ARQ-05 | 6.1 | Aceptada | Ninguno | ADR-16 a ADR-19 (D-ARQ-05 no requiere) |
| D-F1-01 a D-F1-03 | 6.2 | Aceptada | Ninguno | ADR-23 y ADR-24 (D-F1-02 no requiere) |
| D-F2-01 a D-F2-03 | 6.3 | Aceptada | Ninguno | ADR-15 (D-F2-02 y D-F2-03 no requieren) |
| D-F3-01 a D-F3-05 | 6.4 | Aceptada | Ninguno | ADR-25 a ADR-27 (D-F3-04 y D-F3-05 no requieren) |
| D-F4-01 a D-F4-07 | 6.5 | Aceptada | Ninguno | ADR-28 a ADR-33 (D-F4-04 no requiere) |
| D-F5-01 a D-F5-06 | 6.6 | Aceptada | Ninguno | ADR-34 a ADR-37 (D-F5-04 y D-F5-06 no requieren) |
| D-RA1-01 | 6.7 | Aceptada | Ninguno | ADR-20 |
| D-RA2-01 a D-RA2-02 | 6.8 | Aceptada | Ninguno | ADR-21 (D-RA2-01 no requiere) |
| D-RA3-01 a D-RA3-02 | 6.9 | Aceptada | Ninguno | ADR-22 (D-RA3-02 no requiere) |
| D-RA4-01 a D-RA4-02 | 6.10 | Aceptada | Ninguno | No requieren; amplían ADR-13 |

La columna "¿Requiere ADR?" de la sección 8 del documento indica qué decisiones se convierten en ADR.

## 3. Acuerdos y siguientes pasos

- **Fase B:** cada responsable escribe los ADR de sus decisiones aceptadas que lo requieren, con el número reservado antes en [#82](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/82): arquitectura y RA1 a RA4 en [#83](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/83), contexto externo en [#84](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/84), auditoría en [#85](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/85) y panel, imágenes y unificación de reportes en [#86](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/86).
- **Fase C:** cada responsable revisa los ADR antiguos afectados según la sección 5.1 del documento.
- **Consolidación:** índice de ADR y documentación viva en [#82](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/82); los ADR creados se enlazan en la sección 8.1 del documento.
- **Implementación:** crear las issues `[Feat]` y `[Chore]` a partir de los planes de la sección 9 del documento ([#80](https://github.com/UrbanPulseApp/TrabajoGrupoNube/issues/80)).

# context-service

Microservicio de contexto externo de UrbanPulse (F4). Guarda los datos de Open Data Málaga y AEMET que dan contexto a las incidencias.

**Estado (#125):** importa y mantiene al día los datos de Open Data Málaga. Todavía no descarga datos de AEMET (#126) ni sirve el contexto al monolito (#127).

## Arrancar y probar

Desde la raíz del repositorio, con Docker en marcha:

```bash
mvn -B verify --file context-service/pom.xml
docker compose --profile context up -d --build --wait
docker compose exec context-service wget -qO- http://127.0.0.1:8083/actuator/health/readiness
```

Para arrancarlo desde el IDE, levanta solo su base (`docker compose --profile context up -d context-db`) y ejecuta `ContextServiceApplication`. Para cambiar los valores por defecto, copia `.env.example` a `.env` en esta carpeta.

## Base de datos

`urbanpulse_context` es independiente de la del monolito ([ADR-19](../docs/adr/ADR-19-base-datos-por-servicio-migraciones.md) y [ADR-30](../docs/adr/ADR-30-base-datos-contexto-externo-modelo-normalizado.md)). Flyway la crea como `context_owner`; el servicio se conecta como `context_app`, que no puede cambiar el esquema.

| Tabla | Contenido |
|---|---|
| `urban_areas` | Barrios y distritos, con su límite en GeoJSON |
| `urban_assets` | Paradas de autobús y semáforos |
| `weather_stations` | Estaciones de AEMET |
| `external_observations` | Medidas de cada estación |
| `source_sync_states` | Último intento y último éxito de cada fuente, con su URL, licencia, atribución, fecha de publicación y versión |

**Sin PostGIS:** se usa el PostgreSQL 16 que ya define `docker-compose.yml`. Los límites se guardan como GeoJSON y los cálculos espaciales se harán en Java, la alternativa que prevé el ADR-30. Si el equipo adopta PostGIS más adelante, el cambio va en una migración nueva.

## Datos de Open Data Málaga

| Fuente | Conjunto de datos | Identificador | Se comprueba cada |
|---|---|---|---|
| `MALAGA_NEIGHBOURHOODS` | [Barrios](https://datosabiertos.malaga.eu/dataset/sistema-de-informacion-cartografica-barrio) (GeoJSON) | `ID_BARRIO` | 7 días |
| `MALAGA_DISTRICTS` | [Distritos municipales](https://datosabiertos.malaga.eu/dataset/sistema-de-informacion-cartografica-distrito-municipal) (GeoJSON) | `ID_DISMUNI` | 7 días |
| `MALAGA_BUS_STOPS` | [Paradas de la EMT](https://datosabiertos.malaga.eu/es/dataset/lineas-y-horarios-bus-paradas) (CSV) | `stop_code` | 24 horas |
| `MALAGA_TRAFFIC_LIGHTS` | [Semáforos acústicos](https://datosabiertos.malaga.eu/es/dataset/semaforos) (GeoJSON) | `ID` | 24 horas |

Cómo se actualizan:

1. Al arrancar se descargan en segundo plano las fuentes que no tienen datos. Después, cada minuto se mira si a alguna le toca comprobarse.
2. Se pregunta al portal si el fichero ha cambiado (`ETag` y `Last-Modified`). Si no ha cambiado, o su huella SHA-256 es la misma, solo se anota la fecha de comprobación.
3. Si ha cambiado, se valida antes de guardar. Se rechaza el fichero entero si no se puede leer, si no tiene registros válidos, si más del 10 % son inválidos o si trae menos de la mitad que la versión anterior.
4. La versión nueva se guarda en una sola transacción. Los registros que siguen existiendo conservan su UUID.
5. Si algo falla, se conserva la última versión válida y se reintenta al cabo de una hora.

Los intervalos se cambian con las variables de `.env.example`. Con `OPENDATA_SYNC_ENABLED=false` no se descarga nada.

Para ver el resultado:

```bash
docker compose exec context-db psql -U postgres -d urbanpulse_context -c "SELECT source, result, valid_records, last_success_at FROM source_sync_states"
```

**Atribución:** datos del Ayuntamiento de Málaga, publicados en [datosabiertos.malaga.eu](https://datosabiertos.malaga.eu) con licencia [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.es). Se han normalizado las coordenadas y los nombres. Los ficheros de `src/test/resources/opendata` son extractos de esos conjuntos; los límites de los distritos de prueba son inventados.

## Salud

- `/actuator/health/liveness`: el proceso está vivo.
- `/actuator/health/readiness`: además, su base de datos responde. Si no, devuelve 503.

El resto de rutas están cerradas hasta la #127.

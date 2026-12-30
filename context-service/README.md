# context-service

Microservicio de contexto externo de UrbanPulse (F4). Guardará los datos de Open Data Málaga y AEMET que dan contexto a las incidencias.

**Estado (#124):** arranca, crea su propia base de datos e informa de su salud. Todavía no descarga datos (#125 y #126) ni los sirve al monolito (#127).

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
| `source_sync_states` | Último intento y último éxito de cada fuente |

**Sin PostGIS:** se usa el PostgreSQL 16 que ya define `docker-compose.yml`. Los límites se guardan como GeoJSON y los cálculos espaciales se harán en Java, la alternativa que prevé el ADR-30. Si el equipo adopta PostGIS más adelante, el cambio va en una migración nueva.

## Salud

- `/actuator/health/liveness`: el proceso está vivo.
- `/actuator/health/readiness`: además, su base de datos responde. Si no, devuelve 503.

El resto de rutas están cerradas hasta la #127.

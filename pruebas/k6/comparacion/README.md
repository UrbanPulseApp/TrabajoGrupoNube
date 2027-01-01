# Comparación entre el baseline y la arquitectura final

Estos ficheros miden una versión de UrbanPulse con los experimentos 1 a 4 en un entorno aislado (issue #158). Los resultados están en la sección 9 de [`docs/resultados-k6.md`](../../../docs/resultados-k6.md).

| Fichero | Uso |
|---|---|
| `compose.yml`, `prometheus.yml` | Proyecto de Compose `urbanpulse-k6`, con volúmenes propios: no toca la base de desarrollo. |
| `run.mjs` | Siembra la base, ejecuta las pasadas de una en una y guarda un JSON por pasada. |
| `summarize.mjs` | Genera las tablas del informe y el JSON unido. |
| `resultados/baseline-864bcf9.json` | Pasadas usadas en las tablas. |
| `resultados/baseline-864bcf9-descartadas.json` | Pasadas descartadas. El campo `discarded` indica la serie y el motivo. |
| `resultados/explain-864bcf9/` | Salidas de `explain-volume.sql` con 1.000.000 de filas, sin y con índices (3 de cada). |

Hacen falta Docker, Node.js 20 o posterior y k6, y tener libres los puertos 8081, 9090 y 3000. El registro de la carga del equipo usa PowerShell, así que `run.mjs` está pensado para Windows.

## Repetir la medición del baseline

Los comandos son para PowerShell y se ejecutan desde la raíz del repositorio, en una rama que contenga esta carpeta.

1. Saca una copia del código de la versión antigua:

   ```powershell
   git worktree add --detach ../urbanpulse-baseline 864bcf9
   ```

2. Construye su imagen. `docker/spring-boot.Dockerfile` no existe en `864bcf9`, así que se usa el de la rama actual con el backend de ese commit:

   ```powershell
   docker build -t urbanpulse-k6/backend:baseline-864bcf9 -f docker/spring-boot.Dockerfile ../urbanpulse-baseline/backend
   ```

3. Levanta el entorno. La variable también la necesita `run.mjs`, en la misma terminal:

   ```powershell
   $env:BACKEND_IMAGE = 'urbanpulse-k6/backend:baseline-864bcf9'
   docker compose -f pruebas/k6/comparacion/compose.yml up -d
   ```

4. Ejecuta los cuatro experimentos y los `EXPLAIN` (unas tres horas, con el equipo sin otros programas):

   ```powershell
   node pruebas/k6/comparacion/run.mjs --scripts ../urbanpulse-baseline/pruebas/k6 --out ../urbanpulse-k6-resultados --rates "10,25,50,100,500,600,700,750,800,1000,1200,1500"
   ```

   **Sin `--rates`, el experimento 2 solo llega a 800 it/s.** Las comillas son necesarias: sin ellas, PowerShell separa la lista. Con `--only "exp2"` se ejecuta solo ese experimento. Las pasadas ya medidas se saltan, así que para repetir una hay que mover su JSON a otra carpeta y lanzar el mismo comando.

5. Genera las tablas y, si se quiere, el JSON unido:

   ```powershell
   node pruebas/k6/comparacion/summarize.mjs ../urbanpulse-k6-resultados ../urbanpulse-k6-resultados/unido.json
   ```

6. Al terminar, elimina los contenedores. Con `-v` se borran también los datos de Prometheus y Grafana de este proyecto:

   ```powershell
   docker compose -f pruebas/k6/comparacion/compose.yml down
   ```

## Regenerar las tablas del informe

No hace falta volver a medir, porque `summarize.mjs` también lee el JSON unido:

```powershell
node pruebas/k6/comparacion/summarize.mjs pruebas/k6/comparacion/resultados/baseline-864bcf9.json
node pruebas/k6/comparacion/summarize.mjs pruebas/k6/comparacion/resultados/baseline-864bcf9-descartadas.json
```

En la segunda salida, el nombre de cada grupo incluye la serie: `serie-1`, `serie-1-repetida` o `serie-2`.

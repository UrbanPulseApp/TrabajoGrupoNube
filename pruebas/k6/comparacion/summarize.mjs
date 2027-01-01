// Prints the report tables (mean and range) from the passes measured by run.mjs. The source is either
// its output directory or a merged JSON from resultados/. With a second argument it also writes the
// merged JSON, without the host process names.
//   node pruebas/k6/comparacion/summarize.mjs <run.mjs output dir | merged.json> [merged.json]
import { readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const [, , source, merged] = process.argv;
const readJson = (path) => JSON.parse(readFileSync(path, 'utf8'));
const passes = (statSync(source).isDirectory()
    ? readdirSync(source).filter((name) => /^exp\d.*-r\d+\.json$/.test(name)).map((name) => readJson(join(source, name)))
    : readJson(source))
    .sort((a, b) => a.id.localeCompare(b.id, 'en', { numeric: true }));
if (merged) writeFileSync(merged, `[\n${passes.map((pass) => JSON.stringify({ ...pass, host: { cpu: pass.host.cpu } })).join(',\n')}\n]\n`);

const groups = new Map();
for (const pass of passes) {
    // Discarded passes are grouped by series, so they are never mixed with each other.
    const key = pass.id.replace(/-r\d+$/, '') + (pass.discarded ? ` [${pass.discarded.series}]` : '');
    groups.set(key, [...(groups.get(key) || []), pass]);
}
const number = (value, digits) => value.toLocaleString('es-ES', { minimumFractionDigits: digits, maximumFractionDigits: digits, useGrouping: 'always' });
function range(list, read, digits = 1) {
    const values = list.map(read);
    if (values.some((value) => value === undefined || value === null)) return '-';
    const mean = values.reduce((a, b) => a + b, 0) / values.length;
    return `${number(mean, digits)} (${number(Math.min(...values), digits)}–${number(Math.max(...values), digits)})`;
}
const trend = (name, stat) => (pass) => pass.metrics[name]?.[stat];
const latencies = (list, name) => ['med', 'p(95)', 'p(99)'].map((stat) => range(list, trend(name, stat)));
const dropped = (pass) => pass.metrics.dropped_iterations?.count || 0;
const failures = (list) => list.reduce((sum, pass) => sum + pass.metrics.http_req_failed.passes, 0);
const row = (...cells) => console.log(`| ${cells.join(' | ')} |`);
const select = (prefix) => [...groups].filter(([key]) => key.startsWith(prefix));

console.log('\nExp. 1: operation | requests | req/s | p50 | p95 | p99 | errors');
for (const [key, list] of select('exp1')) {
    for (const name of ['listado_incidencias', 'busqueda_duplicados', 'detalle_incidencia']) {
        const seconds = Number(list[0].env.DURATION_SECONDS || 120);
        row(key, name, range(list, trend(`${name}_requests`, 'count'), 0),
            range(list, (pass) => pass.metrics[`${name}_requests`].count / seconds), ...latencies(list, `${name}_latency`),
            list.reduce((sum, pass) => sum + pass.metrics[`${name}_errors`].count, 0));
    }
}
console.log('\nExp. 2: rate | req/s | p50 | p95 | p95 per pass | p99 | dropped | failed requests');
for (const [key, list] of select('exp2')) {
    const [p50, p95, p99] = latencies(list, 'http_req_duration{operation:listado_incidencias}');
    row(key, range(list, trend('http_reqs', 'rate')), p50, p95,
        list.map((pass) => number(pass.metrics['http_req_duration{operation:listado_incidencias}']['p(95)'], 1)).join(' / '),
        p99, range(list, dropped, 0), failures(list));
}
console.log('\nExp. 3: variant | phase | creation p50 | p95 | p99 | map p50 | p95 | p99');
for (const [key, list] of select('exp3')) {
    for (const phase of ['pre-pico', 'pico', 'recuperacion']) {
        row(key, phase, ...latencies(list, `creacion_incidencia_latency{phase:${phase}}`), ...latencies(list, `consulta_mapa_latency{phase:${phase}}`));
    }
    row(key, 'dropped', range(list, dropped, 0), 'created', range(list, trend('creacion_incidencia_requests', 'count'), 0), 'failed', failures(list));
}
console.log('\nExp. 4 (p95): volume | filtered | deep page | analytics | POST | PATCH | failed requests');
for (const [key, list] of select('exp4')) {
    row(key, ...['consulta_filtrada', 'paginacion_profunda', 'consulta_analitica', 'escritura_incidencia', 'modificacion_incidencia']
        .map((name) => range(list, trend(`${name}_latency`, 'p(95)'))), failures(list));
}
console.log('\nInternal: pass group | JVM CPU % avg | max | heap MB max | Hikari active max | pending max | PostgreSQL cores avg | host CPU %');
for (const [key, list] of groups) {
    row(key, range(list, (pass) => pass.internal.process_cpu?.avg * 100), range(list, (pass) => pass.internal.process_cpu?.max * 100),
        range(list, (pass) => pass.internal.heap_mb?.max, 0), range(list, (pass) => pass.internal.hikari_active?.max, 0),
        range(list, (pass) => pass.internal.hikari_pending?.max, 0), range(list, (pass) => pass.internal.postgres_cpu_percent?.avg / 100),
        range(list, (pass) => pass.host.cpu * 100, 0));
}

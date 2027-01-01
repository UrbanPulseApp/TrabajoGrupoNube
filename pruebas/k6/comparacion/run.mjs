// Runs the four k6 experiments against one version of UrbanPulse and stores one JSON per pass.
// Used to compare the baseline with the final architecture under the same conditions (issue #158).
//
//   BACKEND_IMAGE=urbanpulse-k6/backend:<label> \
//   node pruebas/k6/comparacion/run.mjs --scripts <version>/pruebas/k6 --out <dir>
//     [--only exp1,exp2] [--rounds 3] [--rates "10,25,...,1500"] [--volumes "1000,...,1000000"]
//
// Full steps in README.md. In PowerShell, quote the comma-separated lists.
// The scripts and the seed come from the measured version. Finished passes are skipped, so an
// interrupted run can be resumed with the same command.
import { spawn, spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, writeFileSync, appendFileSync, rmSync } from 'node:fs';
import { cpus } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';

const { values: args } = parseArgs({
    options: Object.fromEntries(['scripts', 'out', 'only', 'rounds', 'rates', 'volumes'].map((name) => [name, { type: 'string' }])),
});
if (!args.scripts || !args.out) throw new Error('--scripts and --out are required, see README.md');
const HERE = dirname(fileURLToPath(import.meta.url));
const COMPOSE = join(HERE, 'compose.yml');
const SCRIPTS = resolve(args.scripts);
const OUT = resolve(args.out);
const ONLY = args.only ? args.only.split(',') : ['exp1', 'exp2', 'exp3', 'exp4', 'explain'];
const ROUNDS = Number(args.rounds || 3);
const BASE_URL = 'http://127.0.0.1:8081';
const PROMETHEUS = 'http://127.0.0.1:9090';
const APP = 'application="urbanpulse-backend"';
const INTERNAL = {
    process_cpu: `process_cpu_usage{${APP}}`,
    heap_mb: `sum(jvm_memory_used_bytes{${APP},area="heap"}) / 1048576`,
    hikari_active: `hikaricp_connections_active{${APP}}`,
    hikari_pending: `hikaricp_connections_pending{${APP}}`,
};

mkdirSync(OUT, { recursive: true });
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));
const log = (text) => {
    const line = `${new Date().toISOString()} ${text}`;
    console.log(line);
    appendFileSync(join(OUT, 'run.log'), `${line}\n`);
};

function compose(parts, input) {
    const result = spawnSync('docker', ['compose', '-f', COMPOSE, ...parts], { input, encoding: 'utf8', maxBuffer: 1 << 26 });
    if (result.status !== 0) throw new Error(`docker compose ${parts.join(' ')}: ${result.stderr || result.stdout}`);
    return result.stdout;
}

function psql(sql, variables = []) {
    return compose(['exec', '-T', 'postgres', 'psql', '-U', 'postgres', '-d', 'urbanpulse_k6',
        '-v', 'ON_ERROR_STOP=1', ...variables, '-At', '-f', '-'], sql);
}
const sqlFile = (name) => readFileSync(join(SCRIPTS, 'sql', name), 'utf8');

// Same steps before every pass: exact volume, exact indexes, clean statistics and no pending writes.
function prepare(rows, indexed = false) {
    psql(sqlFile('drop-indexes.sql'));
    psql(sqlFile('seed-volume.sql'), ['-v', `target_rows=${rows}`]);
    if (indexed) psql(sqlFile('create-indexes.sql'));
    psql('VACUUM ANALYZE;');
    psql('CHECKPOINT;');
    const count = Number(psql('SELECT count(*) FROM incidents;').trim());
    if (count !== rows) throw new Error(`Expected ${rows} incidents, found ${count}`);
}

function k6(script, env, summary) {
    const parts = ['run', '--quiet', '--no-usage-report', '--summary-export', summary, '--env', `BASE_URL=${BASE_URL}`];
    for (const [key, value] of Object.entries(env)) parts.push('--env', `${key}=${value}`);
    return new Promise((done, fail) => {
        const child = spawn('k6', [...parts, join(SCRIPTS, script)], { stdio: ['ignore', 'pipe', 'pipe'] });
        let output = '';
        for (const stream of [child.stdout, child.stderr]) stream.on('data', (data) => { output = (output + data).slice(-20000); });
        child.on('error', fail);
        child.on('close', (code) => done({ code, output }));
    });
}

async function waitForBackend() {
    for (let i = 0; i < 120; i += 1) {
        try { if ((await fetch(`${BASE_URL}/actuator/health`)).ok) return; } catch { /* still starting */ }
        await sleep(1000);
    }
    throw new Error('The backend did not start in 120 s');
}

// Every round starts with a new JVM and the same warm-up, which also exercises the write endpoints.
async function restartAndWarmUp() {
    compose(['restart', 'backend']);
    await waitForBackend();
    prepare(5000);
    const summary = join(OUT, 'warmup.tmp.json');
    const writes = await k6('experimento4.js', { STAGE_SECONDS: 5 }, summary);
    const reads = await k6('experimento2.js', { MODE: 'constant', RATE: 200, DURATION: '30s', PREALLOCATED_VUS: 200, MAX_VUS: 500 }, summary);
    rmSync(summary, { force: true });
    log(`restart + warm-up (k6 exit codes ${writes.code}, ${reads.code})`);
    for (const run of [writes, reads]) if (![0, 99].includes(run.code)) throw new Error(run.output);
}

async function internalMetrics(start, end) {
    const result = {};
    for (const [name, query] of Object.entries(INTERNAL)) {
        const url = `${PROMETHEUS}/api/v1/query_range?query=${encodeURIComponent(query)}&start=${start / 1000}&end=${end / 1000}&step=5`;
        const values = ((await (await fetch(url)).json()).data.result[0]?.values || []).map(([, value]) => Number(value));
        result[name] = values.length
            ? { avg: values.reduce((a, b) => a + b, 0) / values.length, max: Math.max(...values), samples: values.length }
            : null;
    }
    return result;
}

// Host load, to detect other programs that could alter a pass (CPU seconds per process).
function processCpu() {
    const { stdout } = spawnSync('powershell', ['-NoProfile', '-Command',
        'Get-Process | Where-Object CPU | ForEach-Object { "$($_.Id)|$($_.ProcessName)|$([math]::Round($_.CPU,2).ToString([cultureinfo]::InvariantCulture))" }'],
    { encoding: 'utf8' });
    return new Map((stdout || '').split(/\r?\n/).filter(Boolean).map((line) => {
        const [id, name, cpu] = line.split('|');
        return [`${id}|${name}`, Number(cpu)];
    }));
}
function hostTimes() {
    let idle = 0; let total = 0;
    for (const { times } of cpus()) { idle += times.idle; total += times.user + times.nice + times.sys + times.idle + times.irq; }
    return { idle, total };
}

async function pass(id, script, env, rows, indexed = false) {
    const file = join(OUT, `${id}.json`);
    if (existsSync(file)) { log(`${id} skipped, already measured`); return; }
    prepare(rows, indexed);
    await sleep(5000);

    const stats = [];
    let sampling = true;
    const sampler = (async () => {
        while (sampling) {
            await new Promise((done) => {
                const child = spawn('docker', ['stats', '--no-stream', '--format', '{{.Name}}|{{.CPUPerc}}'], { stdio: ['ignore', 'pipe', 'ignore'] });
                let text = '';
                child.stdout.on('data', (data) => { text += data; });
                child.on('close', () => { stats.push(text); done(); });
            });
            for (let i = 0; i < 10 && sampling; i += 1) await sleep(1000);
        }
    })();

    const before = processCpu();
    const hostBefore = hostTimes();
    const start = Date.now();
    const summary = join(OUT, `${id}.tmp.json`);
    const { code, output } = await k6(script, env, summary);
    const end = Date.now();
    const hostAfter = hostTimes();
    const after = processCpu();
    sampling = false;
    await sampler;
    // 99 means that a threshold was not met: it is a valid result.
    if (![0, 99].includes(code)) throw new Error(`${id}: k6 exited with ${code}\n${output}`);
    await sleep(6000);

    const seconds = (end - start) / 1000;
    const containerCpu = (name) => {
        const values = stats.flatMap((text) => text.split('\n')).filter((line) => line.startsWith(`urbanpulse-k6-${name}-`))
            .map((line) => parseFloat(line.split('|')[1]));
        return values.length ? { avg: values.reduce((a, b) => a + b, 0) / values.length, max: Math.max(...values), samples: values.length } : null;
    };
    const others = [...after].map(([key, cpu]) => ({ name: key.split('|')[1], cores: (cpu - (before.get(key) || 0)) / seconds }))
        .filter(({ name, cores }) => cores > 0.05 && !/^(k6|vmmem|vmmemWSL|com\.docker.*|docker.*|wslservice)$/i.test(name))
        .sort((a, b) => b.cores - a.cores).slice(0, 6);
    const record = {
        id, script, env, rows, indexed, exitCode: code,
        start: new Date(start).toISOString(), end: new Date(end).toISOString(),
        internal: { ...await internalMetrics(start, end), postgres_cpu_percent: containerCpu('postgres'), backend_cpu_percent: containerCpu('backend') },
        host: { cpu: 1 - (hostAfter.idle - hostBefore.idle) / (hostAfter.total - hostBefore.total), otherProcesses: others },
        metrics: JSON.parse(readFileSync(summary, 'utf8')).metrics,
    };
    writeFileSync(file, `${JSON.stringify(record, null, 1)}\n`);
    rmSync(summary, { force: true });
    log(`${id} exit=${code} host=${Math.round(record.host.cpu * 100)}% others=${others.map(({ name, cores }) => `${name}:${cores.toFixed(2)}`).join(',') || '-'}`);
}

const SPIKE = {
    BASELINE_RATE: 2, SPIKE_RATE: 800, RECOVERY_RATE: 2, PRELUDE_SECONDS: 30, BASELINE_SECONDS: 30, SPIKE_RAMP_SECONDS: 15,
    SPIKE_HOLD_SECONDS: 75, RECOVERY_SECONDS: 75, PREALLOCATED_VUS: 100, SPIKE_PREALLOCATED_VUS: 800, MAX_VUS: 2000,
};
const RATES = (args.rates || '10,25,50,100,500,600,700,750,800').split(',').map(Number);
const VOLUMES = (args.volumes || '1000,10000,100000,1000000').split(',').map(Number);
const alternate = (list, round) => (round % 2 === 0 ? [...list].reverse() : list);

const experiments = {
    async exp1(round) {
        await pass(`exp1-pausa-r${round}`, 'experimento1.js', {}, 5000);
        await pass(`exp1-sin-pausa-r${round}`, 'experimento1.js', { SLEEP_SECONDS: 0, DURATION_SECONDS: 60 }, 5000);
    },
    async exp2(round) {
        for (const rate of alternate(RATES, round)) {
            await pass(`exp2-${rate}-r${round}`, 'experimento2.js',
                { MODE: 'constant', RATE: rate, PREALLOCATED_VUS: 800, MAX_VUS: 2000, DURATION: '1m' }, 5000);
        }
    },
    async exp3(round) {
        for (const variant of alternate(['mapa', 'control'], round)) {
            await pass(`exp3-${variant}-r${round}`, 'experimento3.js',
                variant === 'mapa' ? { ...SPIKE, MAP_VUS: 30 } : { ...SPIKE, INCLUDE_MAP: 'false' }, 5000);
        }
    },
    async exp4(round) {
        for (const rows of VOLUMES) {
            for (const indexed of alternate([false, true], round)) {
                await pass(`exp4-${rows}-${indexed ? 'con' : 'sin'}-indices-r${round}`, 'experimento4.js',
                    { STAGE_SECONDS: 30, VUS: 15, WRITER_VUS: 3 }, rows, indexed);
            }
        }
    },
    async explain(round) {
        for (const indexed of [false, true]) {
            const file = join(OUT, `explain-${indexed ? 'con' : 'sin'}-indices-r${round}.txt`);
            if (existsSync(file)) continue;
            prepare(1000000, indexed);
            writeFileSync(file, psql(sqlFile('explain-volume.sql')));
            log(`explain ${indexed ? 'with' : 'without'} indexes, round ${round}`);
        }
    },
};

for (const name of ONLY) {
    for (let round = 1; round <= ROUNDS; round += 1) {
        if (name !== 'explain') await restartAndWarmUp();
        await experiments[name](round);
    }
}
log('DONE');

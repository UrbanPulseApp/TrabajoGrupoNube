import http from 'k6/http';
import { check, sleep } from 'k6';
import { login } from './lib/auth.js';

// Experiment 5: indicators of the panel with and without the Redis cache (ADR-38).
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const OPERATOR_EMAIL = __ENV.OPERATOR_EMAIL || 'carlos.rodriguez@urbanpulse.es';
const TECHNICIAN_EMAIL = __ENV.TECHNICIAN_EMAIL || 'laura.gomez@tecnicos.urbanpulse.es';
const USER_PASSWORD = __ENV.USER_PASSWORD || 'contrasenasegura123';
const VUS = Number(__ENV.VUS || 20);
const DURATION_SECONDS = Number(__ENV.DURATION_SECONDS || 30);
// Every change of an incident clears the cached indicators. 0 disables the writer.
const SECONDS_BETWEEN_CHANGES = Number(__ENV.SECONDS_BETWEEN_CHANGES || 5);

if (!Number.isInteger(VUS) || VUS < 1 || !Number.isInteger(DURATION_SECONDS) || DURATION_SECONDS < 1
    || !(SECONDS_BETWEEN_CHANGES >= 0)) {
    throw new Error('VUS y DURATION_SECONDS deben ser enteros positivos y SECONDS_BETWEEN_CHANGES, 0 o más.');
}

const ACTIVE = 'status=REPORTED,VALIDATED,ASSIGNED,IN_PROGRESS,REOPENED';
// Views of the panel: the default ones of each role, its shortcuts and some usual filters.
const OPERATOR_VIEWS = [
    ACTIVE,
    ACTIVE,
    'status=REPORTED',
    '',
    `${ACTIVE}&minReports=2`,
    `${ACTIVE}&district=Distrito%20Centro`,
    `${ACTIVE}&category=LIGHTING`,
];
const TECHNICIAN_VIEWS = ['assignedToMe=true', `assignedToMe=true&${ACTIVE}`, ACTIVE];

const scenarios = {
    indicadores: {
        executor: 'constant-vus',
        vus: VUS,
        duration: `${DURATION_SECONDS}s`,
        gracefulStop: '10s',
        exec: 'indicators',
    },
};
if (SECONDS_BETWEEN_CHANGES > 0) {
    scenarios.cambios = {
        executor: 'constant-vus',
        vus: 1,
        duration: `${DURATION_SECONDS}s`,
        gracefulStop: '10s',
        exec: 'changes',
    };
}

export const options = {
    summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
    thresholds: {
        checks: ['rate>0.99'],
        http_req_failed: ['rate<0.01'],
        // Listed as a threshold so that the summary separates this operation from the changes.
        'http_req_duration{operation:indicadores}': ['p(95)<500'],
        'http_reqs{operation:indicadores}': ['count>0'],
        'http_req_duration{operation:cambio}': [{ threshold: 'p(95)<500' }],
    },
    scenarios,
};

export function setup() {
    const operator = login(BASE_URL, OPERATOR_EMAIL, USER_PASSWORD);
    // Without the cookie of the first session, or the second login would replace that session.
    http.cookieJar().clear(BASE_URL);
    return { operator, technician: login(BASE_URL, TECHNICIAN_EMAIL, USER_PASSWORD) };
}

export function indicators(data) {
    // One of every four users is a technician.
    const technician = __VU % 4 === 0;
    const views = technician ? TECHNICIAN_VIEWS : OPERATOR_VIEWS;
    const response = http.get(`${BASE_URL}/api/dashboard/summary?${views[__ITER % views.length]}`, {
        cookies: { JSESSIONID: (technician ? data.technician : data.operator).sessionId },
        tags: { operation: 'indicadores' },
    });
    check(response, { 'los indicadores responden 200': (res) => res.status === 200 });
}

export function changes(data) {
    sleep(SECONDS_BETWEEN_CHANGES);
    const headers = { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': data.operator.xsrfToken };
    const cookies = { JSESSIONID: data.operator.sessionId, 'XSRF-TOKEN': data.operator.xsrfToken };
    const response = http.post(`${BASE_URL}/api/incidents`, JSON.stringify({
        title: 'Incidencia de prueba k6 del panel',
        description: 'Cambio que invalida los indicadores guardados.',
        category: 'STREET',
        latitude: 36.7201,
        longitude: -4.4214,
    }), { headers, cookies, tags: { operation: 'cambio' } });
    check(response, { 'el alta responde 201': (res) => res.status === 201 });
}

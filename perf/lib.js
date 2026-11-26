import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';

export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const MAX_ERROR_RATE = __ENV.MAX_ERROR_RATE || '0.01';
const P95_MS = __ENV.P95_MS || '500';

// Escribe datos reales: solo contra una API local salvo ALLOW_REMOTE=1.
const LOCAL = /^https?:\/\/(localhost|127\.0\.0\.1|\[::1\]|host\.docker\.internal)(:\d+)?(\/|$)/;

export function guard() {
  if (!LOCAL.test(BASE_URL) && __ENV.ALLOW_REMOTE !== '1') {
    const msg = `BASE_URL=${BASE_URL} no es local: estos scripts escriben datos. Si de verdad querés correrlo, ALLOW_REMOTE=1.`;
    exec.test.abort(msg);
    throw new Error(msg);
  }
}

const JSON_H = { 'Content-Type': 'application/json' };

export function req(method, path, name, token, body, phase) {
  const headers = token ? Object.assign({ Authorization: `Bearer ${token}` }, JSON_H) : JSON_H;
  return http.request(method, BASE_URL + path, body === undefined ? null : JSON.stringify(body),
    { headers, tags: { name: `${method} ${name}`, phase: phase || 'setup' } });
}

export function must(r, status, what) {
  if (r.status !== status) throw new Error(`${what}: ${r.status} ${r.body}`);
  return r.body ? r.json() : null;
}

export function login() {
  const r = http.post(`${BASE_URL}/api/auth/login`,
    JSON.stringify({ email: __ENV.ADMIN_EMAIL, password: __ENV.ADMIN_PASSWORD }),
    { headers: JSON_H, tags: { name: 'POST /api/auth/login' } });
  return must(r, 200, 'login (ADMIN_EMAIL / ADMIN_PASSWORD)').accessToken;
}

export const create = (token, path, body) => must(req('POST', path, path, token, body), 201, path).id;

// Catálogo + producción cerrada con 100000 packs (StockRules.MAX_QUANTITY, el máximo aceptado) en la sede.
export function seed(token) {
  const n = Math.random().toString(36).slice(2, 10);
  const supplier = create(token, '/api/suppliers', { name: `Prov ${n}` });
  const flour = create(token, '/api/supplies', { name: `Harina ${n}`, unit: 'g', supplierId: supplier, content: 1000, packagePrice: 9500 });
  let tray = 0;
  for (const s of must(req('GET', '/api/supplies?size=200', '/api/supplies', token), 200, 'supplies').items) {
    if (s.packagingType === 'tray') tray = s.id;
  }
  if (!tray) tray = create(token, '/api/supplies', { name: `Bandeja ${n}`, unit: 'u', supplierId: supplier, content: 50, packagePrice: 5000, packagingType: 'tray' });
  const dish = create(token, '/api/dishes', { name: `Plato ${n}`, recipe: [
    { supplyId: flour, quantity: 200, unit: 'g' }, { supplyId: tray, quantity: 1, unit: 'u' }] });
  const pack = create(token, '/api/packs', { name: `Pack ${n}` });
  const menus = [1, 2, 3, 4, 5].map((number) => ({ number, dishId: dish }));
  create(token, `/api/packs/${pack}/versions`, { menus });
  const branch = create(token, '/api/branches', { name: `Perf ${n}`, capacity: 1000000 });
  let kitchen = 0;
  for (const b of must(req('GET', '/api/branches?size=200', '/api/branches', token), 200, 'branches').items) {
    if (b.kitchen) kitchen = b.id;
  }
  if (!kitchen) throw new Error('seed: no hay sede cocina (kitchen:true); los traslados fallarían');
  const production = create(token, '/api/productions', { lines: [{ packId: pack, planned: 100000 }] });
  must(req('POST', `/api/productions/${production}/close`, '/api/productions/{id}/close', token, {
    lines: [{ packId: pack, actual: 100000 }],
    distribution: [{ branchId: branch, packId: pack, quantity: 100000 }] }), 200, 'close');
  return { pack, branch, kitchen, production };
}

const ENDPOINTS = ['GET /api/stock', 'GET /api/dashboard', 'GET /api/sales', 'GET /api/finance/monthly',
  'POST /api/sales', 'POST /api/transfers', 'POST /api/stock-adjustments'];

export function thresholds() {
  // solo el tráfico de la prueba (phase:load): el seed de setup() no cuenta; delayAbortEval evita cortar en los primeros segundos
  const t = {
    'http_req_failed{phase:load}': [{ threshold: 'rate<' + MAX_ERROR_RATE, abortOnFail: true, delayAbortEval: '30s' }],
    'http_req_duration{phase:load}': [{ threshold: 'p(95)<' + P95_MS, abortOnFail: true, delayAbortEval: '30s' }],
  };
  // umbral que nunca falla: solo hace que k6 imprima p95 por endpoint en el resumen
  for (const e of ENDPOINTS) t[`http_req_duration{name:${e}}`] = ['max>=0'];
  return t;
}

const ok = (r) => check(r, { 'status 2xx': (x) => x.status >= 200 && x.status < 300 });

export function read(token, data) {
  const paths = ['/api/stock', '/api/dashboard', '/api/sales', '/api/finance/monthly'];
  const p = paths[Math.floor(Math.random() * paths.length)];
  ok(req('GET', p, p, token, undefined, 'load'));
}

const line = (d) => ({ productionId: d.production, packId: d.pack, quantity: 1 });

export const sale = (token, d) => ok(req('POST', '/api/sales', '/api/sales', token,
  { branchId: d.branch, type: 'retail', method: 'cash', lines: [line(d)] }, 'load'));
export const transfer = (token, d) => ok(req('POST', '/api/transfers', '/api/transfers', token,
  { originBranchId: d.branch, destinationBranchId: d.kitchen, lines: [line(d)] }, 'load'));
export const adjustment = (token, d) => ok(req('POST', '/api/stock-adjustments', '/api/stock-adjustments', token,
  { branchId: d.branch, packId: d.pack, productionId: d.production, quantity: 1, reason: 'Carga' }, 'load'));

export function write(token, data) {
  (Math.random() < 0.5 ? sale : transfer)(token, data);
}

export function writeStock(token, data) {
  [sale, transfer, adjustment][Math.floor(Math.random() * 3)](token, data);
}

export function mix(token, data) {
  (Math.random() < 0.8 ? read : write)(token, data);
}

export function setup() {
  guard();
  const token = login();
  return Object.assign({ token }, seed(token));
}

export function ramp() {
  const max = Number(__ENV.MAX_RATE || 300);
  const dur = __ENV.DURATION || '10m';
  return {
    executor: 'ramping-arrival-rate', startRate: 5, timeUnit: '1s', preAllocatedVUs: 50, maxVUs: 500,
    stages: [{ target: max, duration: dur }],
  };
}

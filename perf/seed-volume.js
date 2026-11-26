import exec from 'k6/execution';
import { Counter } from 'k6/metrics';
import { guard, login, req, must, create } from './lib.js';

// Volumen fijo para comparar mediciones: catálogo, sedes, WEEKS producciones semanales cerradas, SALES ventas.
// Carga de datos, no de rendimiento: sin umbrales.
const VUS = Number(__ENV.VUS || 10);
const SALES = Number(__ENV.SALES || 20000);
const WEEKS = Number(__ENV.WEEKS || 52);
const SEED = Number(__ENV.SEED || 42);
const DAY = 86400000;

export const options = {
  setupTimeout: '30m',
  // un error que no sea falta de stock rompe el seed
  thresholds: { seed_errors: [{ threshold: 'count==0', abortOnFail: true }] },
  scenarios: { sales: { executor: 'shared-iterations', vus: VUS, iterations: SALES, maxDuration: '6h' } },
};

const sales = new Counter('seed_sales');
const transfers = new Counter('seed_transfers');
const expenses = new Counter('seed_expenses');
const skipped = new Counter('seed_skipped');
const errors = new Counter('seed_errors');
const productionsC = new Counter('seed_productions');

// k6 no tiene Math.random con semilla: mulberry32 por iteración => mismos datos en cada corrida.
function rng(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6D2B79F5) >>> 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const iso = (ms) => new Date(ms).toISOString().slice(0, 10);
// "hoy" en la zona del negocio (America/Argentina/Buenos_Aires, UTC-3 fijo), no en UTC: si no, a la noche la API rechaza la fecha por futura
const today = () => { const n = new Date(Date.now() - 3 * 3600000); return Date.UTC(n.getUTCFullYear(), n.getUTCMonth(), n.getUTCDate()); };
// lunes de la semana que contiene a ms (UTC)
const monday = (ms) => ms - ((new Date(ms).getUTCDay() + 6) % 7) * DAY;
// semana w (0 = hace WEEKS semanas)
const closeOf = (t, w) => monday(t - (WEEKS - w) * 7 * DAY);

export function setup() {
  guard();
  const token = login();
  const n = Math.random().toString(36).slice(2, 10);
  const t = today();
  const supplier = create(token, '/api/suppliers', { name: `Prov ${n}` });
  const flour = create(token, '/api/supplies', { name: `Harina ${n}`, unit: 'g', supplierId: supplier, content: 1000, packagePrice: 9500 });
  let tray = 0;
  for (const s of must(req('GET', '/api/supplies?size=200', '/api/supplies', token), 200, 'supplies').items) {
    if (s.packagingType === 'tray') tray = s.id;
  }
  if (!tray) tray = create(token, '/api/supplies', { name: `Bandeja ${n}`, unit: 'u', supplierId: supplier, content: 50, packagePrice: 5000, packagingType: 'tray' });
  const dish = create(token, '/api/dishes', { name: `Plato ${n}`, recipe: [
    { supplyId: flour, quantity: 200, unit: 'g' }, { supplyId: tray, quantity: 1, unit: 'u' }] });
  const packs = [1, 2].map((i) => {
    const pack = create(token, '/api/packs', { name: `Pack ${i} ${n}` });
    create(token, `/api/packs/${pack}/versions`, { validFrom: iso(closeOf(t, 0) - 7 * DAY), menus: [1, 2, 3, 4, 5].map((number) => ({ number, dishId: dish })) });
    return pack;
  });
  const branches = [1, 2, 3].map((i) => create(token, '/api/branches', { name: `Sede ${i} ${n}`, capacity: 1000000 }));
  let kitchen = 0;
  for (const b of must(req('GET', '/api/branches?size=200', '/api/branches', token), 200, 'branches').items) {
    if (b.kitchen) kitchen = b.id;
  }
  if (!kitchen) throw new Error('seed: no hay sede cocina (kitchen:true)');

  const lots = [];
  for (let w = 0; w < WEEKS; w++) {
    const day = iso(closeOf(t, w));
    const id = create(token, '/api/productions', { start: day, lines: packs.map((p) => ({ packId: p, planned: 600 })) });
    must(req('POST', `/api/productions/${id}/close`, '/api/productions/{id}/close', token, {
      date: day,
      lines: packs.map((p) => ({ packId: p, actual: 600 })),
      distribution: branches.flatMap((b) => packs.map((p) => ({ branchId: b, packId: p, quantity: 150 }))) }), 200, 'close');
    lots.push({ id, close: closeOf(t, w) });
  }
  return { token, packs, branches, lots, t };
}

// token por VU, renovado cada 10 min (el seed puede durar más que el TTL del access token)
let token = null;
let loggedAt = 0;
function freshToken() {
  if (!token || Date.now() - loggedAt > 10 * 60 * 1000) { token = login(); loggedAt = Date.now(); }
  return token;
}

// 201 cuenta; falta de stock ("Solo hay N packs...", 400) se saltea; cualquier otra cosa es error
function count(res, ok) {
  if (res.status === 201) ok.add(1);
  else if (res.status === 400 && String(res.body).includes('Solo hay')) skipped.add(1);
  else { errors.add(1); console.error(`${res.status} ${res.body}`); }
}

export default function (d) {
  const tk = freshToken();
  const i = exec.scenario.iterationInTest;
  const r = rng(SEED * 1000003 + i);
  const pick = (a) => a[Math.floor(r() * a.length)];
  const qty = 1 + Math.floor(r() * 2);
  const branch = pick(d.branches);
  const pack = pick(d.packs);
  const lot = pick(d.lots);
  const days = Math.floor((d.t - lot.close) / DAY);
  const date = iso(lot.close + Math.floor(r() * (days + 1)) * DAY);
  const line = { productionId: lot.id, packId: pack, quantity: qty };

  const s = req('POST', '/api/sales', '/api/sales', tk,
    { date, branchId: branch, type: 'retail', method: 'cash', lines: [line] }, 'seed');
  count(s, sales);

  if (i % 10 === 0) {
    const dest = pick(d.branches.filter((b) => b !== branch));
    const tr = req('POST', '/api/transfers', '/api/transfers', tk,
      { originBranchId: branch, destinationBranchId: dest, lines: [{ productionId: lot.id, packId: pack, quantity: 1 }] }, 'seed');
    count(tr, transfers);
  }
  if (i % 70 === 0) {
    const e = req('POST', '/api/expenses', '/api/expenses', tk,
      { date, type: 'personal', detail: `Gasto ${i}`, amount: 1000, paid: true, method: 'cash' }, 'seed');
    count(e, expenses);
  }
}

export function handleSummary(data) {
  const c = (m) => (data.metrics[m] ? data.metrics[m].values.count : 0);
  return { stdout: `\nSEED: producciones=${WEEKS} ventas=${c('seed_sales')} traslados=${c('seed_transfers')} gastos=${c('seed_expenses')} salteadas=${c('seed_skipped')} errores=${c('seed_errors')}\n` };
}

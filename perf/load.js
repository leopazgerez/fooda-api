// Carga sostenida: 80% lecturas, 20% escrituras. Escribe datos: solo local (ver README).
import { setup as s, thresholds, mix } from './lib.js';

export const options = {
  scenarios: { load: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 20), timeUnit: '1s',
    duration: '5m', preAllocatedVUs: 50, maxVUs: 500 } },
  thresholds: thresholds(),
};
export const setup = s;
export default (data) => mix(data.token, data);

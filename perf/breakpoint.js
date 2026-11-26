// Rampa hasta MAX_RATE req/s en DURATION; corta con abortOnFail al pasar el umbral. Mezcla 80/20.
import { setup as s, thresholds, mix, ramp } from './lib.js';

export const options = { scenarios: { breakpoint: ramp() }, thresholds: thresholds() };
export const setup = s;
export default (data) => mix(data.token, data);

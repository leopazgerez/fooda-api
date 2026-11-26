// Igual que breakpoint pero solo escrituras de stock (venta, traslado, ajuste).
import { setup as s, thresholds, writeStock, ramp } from './lib.js';

export const options = { scenarios: { writes: ramp() }, thresholds: thresholds() };
export const setup = s;
export default (data) => writeStock(data.token, data);

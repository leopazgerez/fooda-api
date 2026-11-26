import { guard, login, req, must, create } from './lib.js';

// Catálogo real de la planilla de noviembre (docs/FOODA_PLANILLA_CORREGIDA_NOVIEMBRE.pdf), tal como lo tipó
// el mock del front (fooda-admin/src/lib/mock/seed.ts). Sobre una base recién creada: no es idempotente.
// Solo catálogo: nada de producciones, ventas ni gastos de ejemplo.
export const options = { vus: 1, iterations: 1 };

const SINCE = __ENV.SINCE || '2026-11-01'; // fecha de los precios y de la versión de cada pack

const SUPPLIERS = [['Súper', 'jueves'], ['Cofruthos', 'lunes'], ['Vegetales'], ['Pollo'], ['Cerdo'], ['Res'], ['El Milagro'], ['Belén']];

// [nombre, proveedor, unidad, presentación, precio envase, contenido]
const SUPPLIES = [
  ['Tallarines', 'Belén', 'g', '1kg', 1800, 1000],
  ['Bondiola', 'Cerdo', 'g', '1kg', 10000, 1000],
  ['Carne (roast beef/aguja)', 'Res', 'g', '1kg', 16500, 1000],
  ['Carne molida', 'Res', 'g', '1kg', 12500, 1000],
  ['Carré', 'Cerdo', 'g', '1kg', 12000, 1000],
  ['Pollo', 'Pollo', 'g', '1kg', 9500, 1000],
  ['Solomillo', 'Cerdo', 'g', '1kg', 8000, 1000],
  ['Miel', 'Cofruthos', 'g', '0,5kg', 4000, 500],
  ['Pimentón ahumado', 'Cofruthos', 'g', '0,1kg', 500, 100],
  ['Garbanzos', 'Cofruthos', 'g', '1kg', 3000, 1000],
  ['Lentejas', 'Cofruthos', 'g', '1kg', 3000, 1000],
  ['Nueces', 'Cofruthos', 'g', '0,1kg', 1400, 100],
  ['Pesto', 'Cofruthos', 'g', '250g', 3000, 250],
  ['Quinoa', 'Cofruthos', 'g', '1kg', 7000, 1000],
  ['Soja texturizada', 'Cofruthos', 'g', '1kg', 2500, 1000],
  ['Leche', 'El Milagro', 'ml', '1 litro', 1550, 1000],
  ['Manteca', 'El Milagro', 'g', '1kg', 9900, 1000],
  ['Muzzarella', 'El Milagro', 'g', '1kg', 7400, 1000],
  ['Queso azul', 'El Milagro', 'g', '1kg', 19200, 1000],
  ['Queso crema', 'El Milagro', 'g', '1kg', 7000, 1000],
  ['Queso sardo', 'El Milagro', 'g', '1kg', 9900, 1000],
  ['Aceite', 'Súper', 'ml', '1,5 litros', 4800, 1500],
  ['Azúcar', 'Súper', 'g', '1kg', 1500, 1000],
  ['Mostaza', 'Súper', 'g', '0,5kg', 2600, 500],
  ['Salsa BBQ', 'Súper', 'g', '0,25kg', 2200, 250],
  ['Salsa de soja', 'Súper', 'ml', '5 litros', 31700, 5000],
  ['Salsa de tomate', 'Súper', 'g', '2,9kg', 12100, 2900],
  ['Arroz', 'Súper', 'g', '1kg', 1200, 1000],
  ['Maicena', 'Súper', 'g', '1kg', 4500, 1000],
  ['Pan rallado', 'Súper', 'g', '1kg', 2900, 1000],
  ['Ravioles', 'Súper', 'g', '2kg', 10700, 2000],
  ['Champiñones', 'Súper', 'g', '230g', 3200, 230],
  ['Ajo', 'Vegetales', 'u', '1 cabeza', 1000, 1],
  ['Albahaca', 'Vegetales', 'u', '1 u', 4000, 1],
  ['Batata', 'Vegetales', 'g', '1kg', 2000, 1000],
  ['Berenjena', 'Vegetales', 'g', '1kg', 2500, 1000],
  ['Zapallo', 'Vegetales', 'g', '1kg', 1800, 1000],
  ['Calabaza', 'Vegetales', 'g', '1kg', 2500, 1000],
  ['Cebolla', 'Vegetales', 'g', '10kg', 12000, 10000],
  ['Coliflor o brócoli', 'Vegetales', 'u', 'unidad', 2500, 1],
  ['Espinaca', 'Vegetales', 'u', 'atado', 2500, 1],
  ['Limón', 'Vegetales', 'u', 'docena', 1000, 12],
  ['Pimiento verde', 'Vegetales', 'g', '1kg', 2000, 1000],
  ['Pimiento rojo', 'Vegetales', 'g', '1kg', 3000, 1000],
  ['Papa', 'Vegetales', 'g', '1kg', 2000, 1000],
  ['Repollo morado', 'Vegetales', 'g', 'unidad (~1kg)', 2500, 1000], // gramsPerUnit 1000: se usa en g y en u
  ['Repollo blanco', 'Vegetales', 'u', 'unidad', 2500, 1],
  ['Zanahoria', 'Vegetales', 'g', '1kg', 14000, 1000],
  ['Zapallitos', 'Vegetales', 'u', '~8kg / 60u', 7500, 60],
  ['Zucchini', 'Vegetales', 'g', '1kg', 2500, 1000],
  ['Huevo', 'Vegetales', 'u', '30u', 5000, 30],
  ['Harina', 'Súper', 'g', '1kg', 0, 1000], // sin cotizar en la planilla
];
const PIMIENTO = 'Pimiento (50% rojo + 50% verde)';
const CALABAZA = 'Calabaza/zapallo';
const COMPOSITES = [[PIMIENTO, 'average', ['Pimiento rojo', 'Pimiento verde']], [CALABAZA, 'max', ['Zapallo', 'Calabaza']]];
const PACKAGING = [['Bandeja', 'tray', 'Súper', 750], ['Sticker', 'sticker', 'Belén', 1500]];

// [insumo, cantidad, unidad?, porciones?]; unidad por defecto la del insumo
const DISHES = [
  { menus: [1], name: 'Ravioles con Queso Azul y Nueces', recipe: [['Ravioles', 320], ['Queso crema', 30], ['Queso azul', 25], ['Leche', 60], ['Queso sardo', 35], ['Maicena', 10], ['Nueces', 20]] },
  { menus: [2], name: 'Estofado de Carne con Papas y Batatas', recipe: [['Carne (roast beef/aguja)', 150], ['Papa', 120], ['Batata', 100], ['Zanahoria', 60], ['Cebolla', 60], [PIMIENTO, 40], ['Salsa de tomate', 50]] },
  { menus: [3], name: 'Bondiola Braseada con Tallarines al Pesto', recipe: [['Bondiola', 180], ['Tallarines', 200], ['Pesto', 35], ['Albahaca', 0.25]] },
  { menus: [4, 21], name: 'Canelones de Crema de Calabaza, Quinoa y Muzzarella Gratinados', recipe: [['Leche', 112.5], ['Huevo', 0.45], ['Harina', 56.25], ['Manteca', 1.125], [CALABAZA, 190], ['Quinoa', 70], ['Muzzarella', 50], ['Cebolla', 40], ['Leche', 300], ['Huevo', 1], ['Manteca', 80], ['Maicena', 30]] },
  { menus: [5], name: 'Pollo en Salsa Roja con Arroz y Legumbres', recipe: [['Pollo', 180], ['Arroz', 60], ['Lentejas', 50], ['Cebolla', 75], ['Zanahoria', 80], ['Salsa de tomate', 80], [PIMIENTO, 40]] },
  { menus: [6, 11], name: 'Wok Oriental de Pollo y Vegetales', recipe: [['Pollo', 190], ['Cebolla', 60], ['Zanahoria', 60], ['Repollo morado', 60], [PIMIENTO, 60], ['Salsa de soja', 20], ['Pimentón ahumado', 5], ['Maicena', 10]] },
  { menus: [7], name: 'Solomillo BBQ con Vegetales Asados', recipe: [['Solomillo', 200], ['Zucchini', 100], ['Cebolla', 100], ['Coliflor o brócoli', 0.25], [CALABAZA, 100], ['Salsa BBQ', 40]] },
  { menus: [8, 15], name: 'Tortilla de Espinaca y Muzzarella', recipe: [['Huevo', 2, 'u', 2], ['Espinaca', 0.5], ['Muzzarella', 50], ['Cebolla', 30], ['Queso crema', 20]] },
  { menus: [9], name: 'Zapallitos Rellenos Low', recipe: [['Carne molida', 150], ['Zapallitos', 3], ['Zanahoria', 50], ['Cebolla', 50], ['Salsa de tomate', 50], ['Leche', 90], ['Maicena', 10], ['Manteca', 10], ['Queso sardo', 15]] },
  { menus: [10], name: 'Soufflé de Calabaza con Quinoa y Legumbres', recipe: [['Lentejas', 120], ['Quinoa', 60], [CALABAZA, 250], ['Queso crema', 40], ['Queso sardo', 40], ['Huevo', 2]] },
  { menus: [12], name: 'Bondiola Desmenuzada con Vegetales Salteados y Quinoa', recipe: [['Bondiola', 200], ['Quinoa', 60], ['Zucchini', 60], ['Zanahoria', 50], ['Cebolla', 40], [PIMIENTO, 40], ['Salsa de soja', 10]] },
  { menus: [13], name: 'Albóndigas en Salsa Roja con Vegetales y Quinoa', recipe: [['Carne molida', 180], ['Cebolla', 50], ['Zanahoria', 50], ['Pan rallado', 15], ['Huevo', 0.5], ['Salsa de tomate', 150], ['Quinoa', 60], ['Zucchini', 50], [PIMIENTO, 50]] },
  { menus: [14], name: 'Cerdo Teriyaki con Vegetales y Legumbres', recipe: [['Carré', 200], ['Cebolla', 60], ['Zanahoria', 60], [PIMIENTO, 50], ['Repollo blanco', 0.25], ['Garbanzos', 120], ['Salsa de soja', 50], ['Miel', 20], ['Azúcar', 10]] },
  { menus: [16], name: 'Pollo Teriyaki con Vegetales y Garbanzos Salteados', recipe: [['Pollo', 200], ['Cebolla', 60], ['Zanahoria', 60], [PIMIENTO, 50], ['Repollo blanco', 0.25], ['Garbanzos', 120], ['Salsa de soja', 50], ['Miel', 20], ['Azúcar', 10]] },
  { menus: [17], name: 'Solomillo al Limón y Mostaza con Quinoa Cremosa', recipe: [['Solomillo', 200], [CALABAZA, 100], ['Repollo blanco', 0.3], ['Zanahoria', 60], ['Zucchini', 70], ['Quinoa', 30], ['Limón', 1], ['Mostaza', 20], ['Queso crema', 30]] },
  { menus: [18], name: 'Albóndigas en Salsa Roja con Arroz/Legumbres', recipe: [['Carne molida', 180], ['Zanahoria', 60], ['Cebolla', 50], ['Pan rallado', 15], ['Huevo', 0.5], ['Arroz', 60], ['Lentejas', 100], ['Salsa de tomate', 200]] },
  { menus: [19], name: 'Chop Suey de Pollo con Tallarines', recipe: [['Pollo', 180], ['Repollo blanco', 0.25], ['Repollo morado', 0.25, 'u'], ['Cebolla', 30], ['Zanahoria', 70], ['Tallarines', 50], ['Salsa de soja', 30], ['Pimentón ahumado', 3]] },
  { menus: [20], name: 'Risotto quinoa con calabaza y cerdo', recipe: [['Carré', 180], ['Quinoa', 70], [CALABAZA, 100], ['Cebolla', 60], ['Queso crema', 30]] },
  { menus: [22], name: 'Zapallitos Rellenos Vegetarianos', recipe: [['Zapallitos', 3], ['Quinoa', 60], ['Soja texturizada', 40], ['Zanahoria', 50], ['Cebolla', 50], ['Salsa de tomate', 100], ['Leche', 90], ['Maicena', 10], ['Manteca', 10], ['Queso sardo', 15]] },
  { menus: [23], name: 'Ravioles con Crema de Morrones Asados y Manteca', recipe: [['Ravioles', 320], ['Pimiento rojo', 150], ['Manteca', 25], ['Queso crema', 30], ['Leche', 60], ['Queso sardo', 20]] },
  { menus: [24], name: 'Pastel de Berenjenas Gratinado con Champiñones', recipe: [['Berenjena', 300], ['Champiñones', 100], ['Cebolla', 80], ['Queso crema', 40], ['Leche', 100], ['Maicena', 10], ['Manteca', 10], ['Muzzarella', 60], ['Queso sardo', 15]] },
  { menus: [25], name: 'Chop Suey Vegetariano', recipe: [['Repollo blanco', 0.25], ['Repollo morado', 0.25, 'u'], ['Cebolla', 40], ['Zanahoria', 80], ['Zucchini', 70], ['Tallarines', 50], ['Salsa de soja', 30], ['Pimentón ahumado', 3]] },
];
const PACKS = ['Caserito', 'Low Carb', 'Proteico', 'Equilibrio', 'Full Veggie'];

export default function () {
  guard();
  const token = login();
  const post = (path, body) => create(token, path, body);

  const supplier = {};
  SUPPLIERS.forEach(([name, purchaseDay], i) => { supplier[name] = post('/api/suppliers', { name, purchaseDay, sortOrder: i + 1 }); });

  const supply = {};
  const unitOf = {};
  const price = (id, packagePrice) => must(req('POST', `/api/supplies/${id}/prices`, '/api/supplies/{id}/prices', token,
    { packagePrice, date: SINCE }), 201, 'price');
  for (const [name, s, unit, presentation, packagePrice, content] of SUPPLIES) {
    supply[name] = post('/api/supplies', { name, unit, supplierId: supplier[s], presentation, content,
      gramsPerUnit: name === 'Repollo morado' ? 1000 : undefined });
    unitOf[name] = unit;
    price(supply[name], packagePrice);
  }
  for (const [name, rule, parts] of COMPOSITES) {
    supply[name] = post('/api/supplies', { name, unit: 'g', supplierId: supplier.Vegetales, content: 1,
      composite: { rule, supplyIds: parts.map((p) => supply[p]) } });
    unitOf[name] = 'g';
  }
  for (const [name, packagingType, s, packagePrice] of PACKAGING) {
    supply[name] = post('/api/supplies', { name, unit: 'u', supplierId: supplier[s], presentation: 'unidad', content: 1, packagingType });
    price(supply[name], packagePrice);
  }

  const dishOfMenu = {};
  for (const d of DISHES) {
    const id = post('/api/dishes', { name: d.name, recipe: d.recipe.map(([n, quantity, unit, portions]) =>
      ({ supplyId: supply[n], quantity, unit: unit || unitOf[n], portions: portions || 1 })) });
    for (const m of d.menus) dishOfMenu[m] = id;
  }
  PACKS.forEach((name, i) => {
    const pack = post('/api/packs', { name });
    must(req('POST', `/api/packs/${pack}/versions`, '/api/packs/{id}/versions', token, { validFrom: SINCE,
      menus: [1, 2, 3, 4, 5].map((k) => ({ number: i * 5 + k, dishId: dishOfMenu[i * 5 + k] })) }), 201, 'version');
  });

  // parámetros de la planilla (precio 45000, aceite 20 ml, 5 bandejas, 1 sticker, indirecto 1000) + insumo aceite
  const settings = must(req('GET', '/api/settings', '/api/settings', token), 200, 'settings');
  must(req('PUT', '/api/settings', '/api/settings', token, Object.assign({}, settings, { packPrice: 45000, oilMlPerPack: 20,
    oilSupplyId: supply.Aceite, traysPerPack: 5, stickersPerPack: 1, referenceOverhead: 1000 })), 200, 'settings');

  // la cocina (Salta) la crea el arranque; falta el punto de entrega
  post('/api/branches', { name: 'J.V. González', address: 'Punto de entrega, Joaquín V. González', capacity: 60,
    stockThreshold: 8, freeSlotsThreshold: 20, shipping: { type: 'amount', value: 9000 }, affectsPrice: false, kitchen: false });

  console.log(`PLANILLA: proveedores=${SUPPLIERS.length} insumos=${Object.keys(supply).length} platos=${DISHES.length} packs=${PACKS.length}`);
}

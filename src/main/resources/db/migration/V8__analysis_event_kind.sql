-- Tipos de evento de GET /api/analysis/events. El código los emite por EventKind; acá viven sus nombres.
CREATE TABLE analysis_event_kind (
    code        VARCHAR(20)  PRIMARY KEY,
    name        VARCHAR(60)  NOT NULL,
    description VARCHAR(200) NOT NULL,
    sort_order  SMALLINT     NOT NULL UNIQUE
);

INSERT INTO analysis_event_kind (code, name, description, sort_order) VALUES
    ('composition',   'Cambio de composición', 'Versión nueva del pack: cambian sus menús', 1),
    ('recipe',        'Cambio de receta',      'Un plato del pack tiene otra receta que en la producción anterior', 2),
    ('pack_price',    'Precio del pack',       'Cambió el precio del pack entre una producción y la siguiente', 3),
    ('charged_price', 'Precio cobrado',        'El precio medio cobrado cambió al menos 1 % contra el período anterior', 4),
    ('supply_price',  'Precio de insumo',      'Un insumo subió o bajó más que el umbral de alerta de precios', 5);

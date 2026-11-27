-- Tipos con más de 2 valores: de CHECK a tablas. Los códigos los usa la lógica (enums en core/domain), así que
-- son fijos; la API solo edita nombre, orden y activo (GET/PATCH /api/lookups/{type}).

CREATE TABLE stock_movement_type (
    code       VARCHAR(20) PRIMARY KEY,
    name       VARCHAR(60) NOT NULL,
    sort_order INT         NOT NULL DEFAULT 0,
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    version    BIGINT      NOT NULL DEFAULT 0
);
INSERT INTO stock_movement_type (code, name, sort_order) VALUES
    ('production',   'Producción',           1),
    ('transfer_in',  'Entrada por traslado', 2),
    ('transfer_out', 'Salida por traslado',  3),
    ('sale',         'Venta',                4),
    ('adjustment',   'Ajuste',               5);

CREATE TABLE sale_type (
    code       VARCHAR(20) PRIMARY KEY,
    name       VARCHAR(60) NOT NULL,
    sort_order INT         NOT NULL DEFAULT 0,
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    version    BIGINT      NOT NULL DEFAULT 0
);
INSERT INTO sale_type (code, name, sort_order) VALUES
    ('retail',          'Minorista',      1),
    ('wholesale',       'Mayorista',      2),
    ('consignment',     'Consignación',   3),
    ('internal_use',    'Uso interno',    4),
    ('paid_with_packs', 'Pago con packs', 5);

CREATE TABLE payment_method (
    code       VARCHAR(20) PRIMARY KEY,
    name       VARCHAR(60) NOT NULL,
    sort_order INT         NOT NULL DEFAULT 0,
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    version    BIGINT      NOT NULL DEFAULT 0
);
INSERT INTO payment_method (code, name, sort_order) VALUES
    ('transfer',     'Transferencia', 1),
    ('cash',         'Efectivo',      2),
    ('mercado_pago', 'Mercado Pago',  3),
    ('other',        'Otro',          4),
    ('packs',        'Packs',         5);

CREATE TABLE unit (
    code       VARCHAR(2)  PRIMARY KEY,
    name       VARCHAR(60) NOT NULL,
    sort_order INT         NOT NULL DEFAULT 0,
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    version    BIGINT      NOT NULL DEFAULT 0
);
INSERT INTO unit (code, name, sort_order) VALUES
    ('g',  'Gramos',     1),
    ('ml', 'Mililitros', 2),
    ('u',  'Unidades',   3);

ALTER TABLE stock_movement DROP CONSTRAINT stock_movement_type_check,
    ADD CONSTRAINT stock_movement_type_fk FOREIGN KEY (type) REFERENCES stock_movement_type (code);
ALTER TABLE sale DROP CONSTRAINT sale_type_check,
    ADD CONSTRAINT sale_type_fk FOREIGN KEY (type) REFERENCES sale_type (code);
ALTER TABLE sale DROP CONSTRAINT sale_payment_method_check,
    ADD CONSTRAINT sale_payment_method_fk FOREIGN KEY (payment_method) REFERENCES payment_method (code);
ALTER TABLE payment DROP CONSTRAINT payment_method_check,
    ADD CONSTRAINT payment_method_fk FOREIGN KEY (method) REFERENCES payment_method (code);
ALTER TABLE expense DROP CONSTRAINT expense_method_check,
    ADD CONSTRAINT expense_method_fk FOREIGN KEY (method) REFERENCES payment_method (code);
ALTER TABLE supply DROP CONSTRAINT supply_unit_check,
    ADD CONSTRAINT supply_unit_fk FOREIGN KEY (unit) REFERENCES unit (code);
ALTER TABLE recipe_line DROP CONSTRAINT recipe_line_unit_check,
    ADD CONSTRAINT recipe_line_unit_fk FOREIGN KEY (unit) REFERENCES unit (code);

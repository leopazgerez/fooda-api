-- Las tablas de valores (V8, V9) pasan a tener id y las columnas de auditoría estándar.
-- El código sigue siendo único y es lo que referencian las claves foráneas (lo usa la lógica).
-- created_by/updated_by/deleted_by sin FK a app_user: las filas las siembra la migración, antes de que exista
-- un usuario (quedan con created_by NULL), y una FK haría que TRUNCATE app_user CASCADE las vacíe.

ALTER TABLE stock_movement DROP CONSTRAINT stock_movement_type_fk;
ALTER TABLE sale DROP CONSTRAINT sale_type_fk, DROP CONSTRAINT sale_payment_method_fk;
ALTER TABLE payment DROP CONSTRAINT payment_method_fk;
ALTER TABLE expense DROP CONSTRAINT expense_method_fk;
ALTER TABLE supply DROP CONSTRAINT supply_unit_fk;
ALTER TABLE recipe_line DROP CONSTRAINT recipe_line_unit_fk;

ALTER TABLE analysis_event_kind ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

DO $$
DECLARE t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['analysis_event_kind', 'stock_movement_type', 'sale_type', 'payment_method', 'unit'] LOOP
        EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', t, t || '_pkey');
        EXECUTE format('ALTER TABLE %I ADD COLUMN %I BIGSERIAL PRIMARY KEY', t, t || '_id');
        EXECUTE format('ALTER TABLE %I ADD CONSTRAINT %I UNIQUE (code)', t, t || '_code_key');
        EXECUTE format('ALTER TABLE %I'
            || ' ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now(), ADD COLUMN created_by BIGINT,'
            || ' ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now(), ADD COLUMN updated_by BIGINT,'
            || ' ADD COLUMN deleted_at TIMESTAMPTZ, ADD COLUMN deleted_by BIGINT', t);
    END LOOP;
END $$;

ALTER TABLE stock_movement ADD CONSTRAINT stock_movement_type_fk FOREIGN KEY (type) REFERENCES stock_movement_type (code);
ALTER TABLE sale ADD CONSTRAINT sale_type_fk FOREIGN KEY (type) REFERENCES sale_type (code),
    ADD CONSTRAINT sale_payment_method_fk FOREIGN KEY (payment_method) REFERENCES payment_method (code);
ALTER TABLE payment ADD CONSTRAINT payment_method_fk FOREIGN KEY (method) REFERENCES payment_method (code);
ALTER TABLE expense ADD CONSTRAINT expense_method_fk FOREIGN KEY (method) REFERENCES payment_method (code);
ALTER TABLE supply ADD CONSTRAINT supply_unit_fk FOREIGN KEY (unit) REFERENCES unit (code);
ALTER TABLE recipe_line ADD CONSTRAINT recipe_line_unit_fk FOREIGN KEY (unit) REFERENCES unit (code);

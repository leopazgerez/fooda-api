package com.fooda.api.core.domain.catalog;

import java.util.Arrays;
import java.util.Optional;

/** Listas de valores fijos (tablas de V9) con nombre editable; {@code path} es el {type} de /api/lookups. */
public enum LookupType {
    STOCK_MOVEMENT_TYPES("stock-movement-types"), SALE_TYPES("sale-types"), PAYMENT_METHODS("payment-methods"),
    UNITS("units");

    private final String path;

    LookupType(String path) {
        this.path = path;
    }

    public String path() {
        return path;
    }

    public static Optional<LookupType> of(String path) {
        return Arrays.stream(values()).filter(t -> t.path.equals(path)).findFirst();
    }
}

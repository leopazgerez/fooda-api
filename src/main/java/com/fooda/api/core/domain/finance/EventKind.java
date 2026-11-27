package com.fooda.api.core.domain.finance;

/** Tipos de evento de análisis; nombres y descripciones en la tabla {@code analysis_event_kind}, mismo orden. */
public enum EventKind {
    COMPOSITION("composition"), RECIPE("recipe"), PACK_PRICE("pack_price"), CHARGED_PRICE("charged_price"),
    SUPPLY_PRICE("supply_price");

    private final String code;

    EventKind(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}

package com.fooda.api.finance.application.port.in;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record PriceChanges(LocalDate from, LocalDate to, List<SupplyChange> supplies) {

    @Schema(name = "SupplyPriceChange")
    public record SupplyChange(long supplyId, String supply, BigDecimal firstPrice, BigDecimal lastPrice,
                               BigDecimal changePct, List<PackImpact> impactPerPack) {
    }

    /** Cuánto cambia el costo por pack con la receta de la última producción cerrada. */
    @Schema(name = "PackImpact")
    public record PackImpact(long packId, String pack, BigDecimal amount) {
    }
}

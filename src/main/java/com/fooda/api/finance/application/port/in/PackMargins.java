package com.fooda.api.finance.application.port.in;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record PackMargins(LocalDate from, LocalDate to, List<PackMarginRow> packs, List<ProductionCost> productions) {

    @Schema(name = "PackMarginRow")
    public record PackMarginRow(long packId, String pack, int sold, BigDecimal avgPrice, BigDecimal avgCost,
                                BigDecimal profitPerPack, BigDecimal margin) {
    }

    @Schema(name = "AnalysisProductionCost")
    public record ProductionCost(long productionId, String code, LocalDate closedOn, long packId, String pack,
                                 BigDecimal costPerPack) {
    }
}

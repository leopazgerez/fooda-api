package com.fooda.api.finance.application.port.in;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record AnalysisEvents(LocalDate from, LocalDate to, List<Event> events) {

    /** {@code kind}: composition, recipe, pack_price, charged_price, supply_price. Nulos donde no aplica. */
    @Schema(name = "AnalysisEvent")
    public record Event(LocalDate date, String kind, Long packId, String pack, Long dishId, String dish, Long supplyId,
                        String supply, Long productionId, String production, Long versionId, BigDecimal before,
                        BigDecimal after) {
    }
}

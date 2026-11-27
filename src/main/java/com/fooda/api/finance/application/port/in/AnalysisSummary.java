package com.fooda.api.finance.application.port.in;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AnalysisSummary(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo,
                              Totals current, Totals previous) {

    @Schema(name = "AnalysisTotals")
    public record Totals(int packs, BigDecimal amount, BigDecimal profit, BigDecimal margin) {
    }
}

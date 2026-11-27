package com.fooda.api.finance.application.port.in;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/** Sin producción anterior con ese pack: {@code previous*} y {@code totalBefore} nulos, {@code drivers} vacío. */
public record CostDrivers(long productionId, String code, Long previousProductionId, String previousCode, long packId,
                          String pack, BigDecimal totalBefore, BigDecimal totalAfter, List<Driver> drivers) {

    /** {@code supplyId = 0}: gastos fijos del mes. */
    @Schema(name = "CostDriver")
    public record Driver(long supplyId, String supply, BigDecimal priceEffect, BigDecimal quantityEffect,
                         BigDecimal total) {
    }
}

package com.fooda.api.finance.application.port.in;

import java.time.LocalDate;

/** Null dates default to: to = today, from = first day of the month two months back. Unknown branch → 404. */
public interface AnalysisUseCase {

    PackAnalysis packs(LocalDate from, LocalDate to, String groupBy, Long branchId);

    /** Null date = today. */
    VersionAt versionAt(long packId, LocalDate date);

    AnalysisSummary summary(LocalDate from, LocalDate to, Long branchId);

    PackMargins margin(LocalDate from, LocalDate to, Long branchId);

    /** {@code branchId} solo filtra el precio cobrado (los demás cambios no dependen de la sede). */
    AnalysisEvents events(LocalDate from, LocalDate to, String groupBy, Long branchId);

    /** {@code packId} obligatorio y presente en la producción (400 field packId). */
    CostDrivers costDrivers(long productionId, Long packId);

    PriceChanges priceChanges(LocalDate from, LocalDate to);
}

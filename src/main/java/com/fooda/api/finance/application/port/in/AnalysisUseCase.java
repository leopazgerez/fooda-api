package com.fooda.api.finance.application.port.in;

import com.fooda.api.core.domain.finance.EventKindLabel;

import java.time.LocalDate;
import java.util.List;

/** Null dates default to: to = today, from = first day of the month two months back. Unknown branch → 404. */
public interface AnalysisUseCase {

    PackAnalysis packs(LocalDate from, LocalDate to, String groupBy, Long branchId);

    /** Null date = today. */
    VersionAt versionAt(long packId, LocalDate date);

    AnalysisSummary summary(LocalDate from, LocalDate to, Long branchId);

    PackMargins margin(LocalDate from, LocalDate to, Long branchId);

    /** {@code branchId} solo filtra el precio cobrado (los demás cambios no dependen de la sede). */
    AnalysisEvents events(LocalDate from, LocalDate to, String groupBy, Long branchId);

    /** Tipos de evento de {@link #events}, de la tabla analysis_event_kind. */
    List<EventKindLabel> eventKinds();

    /** {@code packId} obligatorio y presente en la producción (400 field packId). */
    CostDrivers costDrivers(long productionId, Long packId);

    PriceChanges priceChanges(LocalDate from, LocalDate to);
}

package com.fooda.api.finance.infrastructure.in.web;

import com.fooda.api.core.domain.finance.EventKindLabel;
import com.fooda.api.finance.application.port.in.AnalysisEvents;
import com.fooda.api.finance.application.port.in.AnalysisSummary;
import com.fooda.api.finance.application.port.in.AnalysisUseCase;
import com.fooda.api.finance.application.port.in.CostDrivers;
import com.fooda.api.finance.application.port.in.PackMargins;
import com.fooda.api.finance.application.port.in.PriceChanges;
import com.fooda.api.finance.application.port.in.PackAnalysis;
import com.fooda.api.finance.application.port.in.VersionAt;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private final AnalysisUseCase analysis;

    public AnalysisController(AnalysisUseCase analysis) {
        this.analysis = analysis;
    }

    @GetMapping("/packs")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public PackAnalysis packs(@RequestParam(required = false) LocalDate from,
                              @RequestParam(required = false) LocalDate to,
                              @RequestParam(required = false) String groupBy,
                              @RequestParam(required = false) Long branchId) {
        return analysis.packs(from, to, groupBy, branchId);
    }

    @GetMapping("/event-kinds")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public List<EventKindLabel> eventKinds() {
        return analysis.eventKinds();
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public AnalysisSummary summary(@RequestParam(required = false) LocalDate from,
                                   @RequestParam(required = false) LocalDate to,
                                   @RequestParam(required = false) Long branchId) {
        return analysis.summary(from, to, branchId);
    }

    @GetMapping("/packs/margin")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public PackMargins margin(@RequestParam(required = false) LocalDate from,
                              @RequestParam(required = false) LocalDate to,
                              @RequestParam(required = false) Long branchId) {
        return analysis.margin(from, to, branchId);
    }

    @GetMapping("/events")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public AnalysisEvents events(@RequestParam(required = false) LocalDate from,
                                 @RequestParam(required = false) LocalDate to,
                                 @RequestParam(required = false) String groupBy,
                                 @RequestParam(required = false) Long branchId) {
        return analysis.events(from, to, groupBy, branchId);
    }

    @GetMapping("/productions/{id}/cost-drivers")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public CostDrivers costDrivers(@PathVariable long id, @RequestParam(required = false) Long packId) {
        return analysis.costDrivers(id, packId);
    }

    @GetMapping("/supplies/price-changes")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public PriceChanges priceChanges(@RequestParam(required = false) LocalDate from,
                                     @RequestParam(required = false) LocalDate to) {
        return analysis.priceChanges(from, to);
    }

    @GetMapping("/packs/{id}/version-at")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    public VersionAt versionAt(@PathVariable long id, @RequestParam(required = false) LocalDate date) {
        return analysis.versionAt(id, date);
    }
}

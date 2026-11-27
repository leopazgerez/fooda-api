package com.fooda.api.finance.infrastructure.in.web;

import com.fooda.api.config.SecurityConfig;
import com.fooda.api.config.TimeConfig;
import com.fooda.api.core.domain.catalog.MenuSlot;
import com.fooda.api.core.domain.catalog.PackVersion;
import com.fooda.api.core.domain.finance.EventKindLabel;
import com.fooda.api.finance.application.port.in.AnalysisEvents;
import com.fooda.api.finance.application.port.in.AnalysisSummary;
import com.fooda.api.finance.application.port.in.AnalysisUseCase;
import com.fooda.api.finance.application.port.in.CostDrivers;
import com.fooda.api.finance.application.port.in.PackMargins;
import com.fooda.api.finance.application.port.in.PriceChanges;
import com.fooda.api.shared.domain.ValidationException;
import com.fooda.api.finance.application.port.in.PackAnalysis;
import com.fooda.api.finance.application.port.in.VersionAt;
import com.fooda.api.shared.infrastructure.in.web.GlobalExceptionHandler;
import com.fooda.api.user.application.port.out.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AnalysisController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, TimeConfig.class})
class AnalysisControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean AnalysisUseCase analysis;
    @MockitoBean UserRepository users;

    private static RequestPostProcessor as(String authority) {
        return jwt().jwt(j -> j.subject("5")).authorities(new SimpleGrantedAuthority(authority));
    }

    @Test
    void analysisNeedsFinanceRead() throws Exception {
        var from = LocalDate.of(2026, 9, 1);
        var to = LocalDate.of(2026, 11, 16);
        given(analysis.packs(from, to, "week", null)).willReturn(new PackAnalysis(from, to, "week",
                List.of(new PackAnalysis.Row("2026-11-09", 5, "Clásico", 2, "JVG", 3, new BigDecimal("270"))),
                List.of(new PackAnalysis.Change(5, "Clásico", LocalDate.of(2026, 10, 5), 9))));
        var v = new PackVersion(9L, 5, LocalDate.of(2026, 10, 5), List.of(new MenuSlot(1, 1), new MenuSlot(2, 2),
                new MenuSlot(3, 3), new MenuSlot(4, 4), new MenuSlot(5, 5)));
        given(analysis.versionAt(5, LocalDate.of(2026, 10, 6))).willReturn(new VersionAt(v, null,
                List.of(new VersionAt.Menu(1, "Tarta")), null, List.of()));

        mvc.perform(get("/api/analysis/packs").param("from", "2026-09-01").param("to", "2026-11-16")
                .param("groupBy", "week").with(as("SALES_READ"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/analysis/packs").param("from", "2026-09-01").param("to", "2026-11-16")
                        .param("groupBy", "week").with(as("FINANCE_READ"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].branch").value("JVG"))
                .andExpect(jsonPath("$.changes[0].versionId").value(9));
        mvc.perform(get("/api/analysis/packs/5/version-at").param("date", "2026-10-06").with(as("FINANCE_READ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version.id").value(9))
                .andExpect(jsonPath("$.version.menus[0].dishId").value(1))
                .andExpect(jsonPath("$.menus[0].dish").value("Tarta"))
                .andExpect(jsonPath("$.previous").doesNotExist());
    }

    @Test
    void eventKindsNeedFinanceRead() throws Exception {
        given(analysis.eventKinds()).willReturn(List.of(
                new EventKindLabel(1L, "recipe", "Cambio de receta", "Un plato del pack cambió de receta")));
        mvc.perform(get("/api/analysis/event-kinds").with(as("SALES_READ"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/analysis/event-kinds").with(as("FINANCE_READ"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("recipe"))
                .andExpect(jsonPath("$[0].name").value("Cambio de receta"));
    }

    @Test
    void newAnalysisRoutesNeedFinanceRead() throws Exception {
        var from = LocalDate.of(2026, 11, 1);
        var to = LocalDate.of(2026, 11, 16);
        var t = new AnalysisSummary.Totals(3, new BigDecimal("3000"), new BigDecimal("1200"), new BigDecimal("0.4"));
        given(analysis.summary(from, to, 2L)).willReturn(new AnalysisSummary(from, to, from, to, t, t));
        given(analysis.margin(from, to, null)).willReturn(new PackMargins(from, to, List.of(), List.of(
                new PackMargins.ProductionCost(4, "1 NOV 26", from, 5, "Clásico", new BigDecimal("400")))));
        given(analysis.events(from, to, null, null)).willReturn(new AnalysisEvents(from, to, List.of(
                new AnalysisEvents.Event(from, "supply_price", null, null, null, null, 1L, "Harina", null, null, null,
                        new BigDecimal("1000"), new BigDecimal("800")))));
        given(analysis.costDrivers(4, 5L)).willReturn(new CostDrivers(4, "2 NOV 26", 3L, "1 NOV 26", 5, "Clásico",
                new BigDecimal("400"), new BigDecimal("500"), List.of(new CostDrivers.Driver(0, "Gastos fijos del mes",
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("100")))));
        given(analysis.costDrivers(4, null)).willThrow(new ValidationException("packId", "Elegí un pack de esta producción"));
        given(analysis.events(from, to, "year", null)).willThrow(new ValidationException("groupBy", "Agrupá por month o week"));
        given(analysis.priceChanges(from, to)).willReturn(new PriceChanges(from, to, List.of()));

        mvc.perform(get("/api/analysis/summary").param("from", "2026-11-01").param("to", "2026-11-16")
                .param("branchId", "2").with(as("SALES_READ"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/analysis/summary").param("from", "2026-11-01").param("to", "2026-11-16")
                        .param("branchId", "2").with(as("FINANCE_READ"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.current.margin").value(0.4));
        mvc.perform(get("/api/analysis/packs/margin").param("from", "2026-11-01").param("to", "2026-11-16")
                        .with(as("FINANCE_READ"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.productions[0].code").value("1 NOV 26"));
        mvc.perform(get("/api/analysis/events").param("from", "2026-11-01").param("to", "2026-11-16")
                        .with(as("FINANCE_READ"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].supply").value("Harina"));
        mvc.perform(get("/api/analysis/events").param("from", "2026-11-01").param("to", "2026-11-16")
                        .param("groupBy", "year").with(as("FINANCE_READ"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("groupBy"));
        mvc.perform(get("/api/analysis/productions/4/cost-drivers").param("packId", "5").with(as("FINANCE_READ")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.drivers[0].supplyId").value(0));
        mvc.perform(get("/api/analysis/productions/4/cost-drivers").with(as("FINANCE_READ")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("packId"));
        mvc.perform(get("/api/analysis/supplies/price-changes").param("from", "2026-11-01").param("to", "2026-11-16")
                .with(as("FINANCE_READ"))).andExpect(status().isOk()).andExpect(jsonPath("$.supplies").isArray());
        mvc.perform(get("/api/analysis/supplies/price-changes").with(as("SALES_READ")))
                .andExpect(status().isForbidden());
    }
}

package com.fooda.api.core.domain.finance;

import com.fooda.api.core.domain.catalog.Dish;
import com.fooda.api.core.domain.catalog.MenuSlot;
import com.fooda.api.core.domain.catalog.PackVersion;
import com.fooda.api.core.domain.catalog.RecipeLine;
import com.fooda.api.core.domain.catalog.Settings;
import com.fooda.api.core.domain.catalog.Supply;
import com.fooda.api.core.domain.catalog.SupplyPrice;
import com.fooda.api.core.domain.catalog.Unit;
import com.fooda.api.core.domain.production.Production;
import com.fooda.api.core.domain.production.ProductionSnapshot;
import com.fooda.api.core.domain.production.ProductionStatus;
import com.fooda.api.core.domain.production.SnapshotPack;
import com.fooda.api.core.domain.sales.Sale;
import com.fooda.api.core.domain.sales.SaleLine;
import com.fooda.api.core.domain.sales.SaleType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AnalysisInsightsTest {

    private static final long PACK = 7L;
    private static final LocalDate NOV1 = LocalDate.of(2026, 11, 1);
    private static final LocalDate NOV30 = LocalDate.of(2026, 11, 30);
    private static final Supply FLOUR = new Supply(1L, "Harina", Unit.G, 1, null, BigDecimal.ONE, null, null, null,
            true, null);

    private static final List<MenuSlot> FIVE = List.of(new MenuSlot(1, 1L), new MenuSlot(2, 1L),
            new MenuSlot(3, 1L), new MenuSlot(4, 1L), new MenuSlot(5, 1L));

    private static Settings settings(String packPrice) {
        return new Settings(new BigDecimal(packPrice), null, null, 0, 0, BigDecimal.ZERO, 3, 30,
                new BigDecimal("0.15"), List.of(), List.of(Settings.FIXED_EXPENSE_TYPE), null);
    }

    private static Production lot(long id, LocalDate day, String cost, String grams, String packPrice) {
        Dish dish = new Dish(1L, "Plato", List.of(new RecipeLine(1L, new BigDecimal(grams), Unit.G, BigDecimal.ONE)),
                null);
        var snap = new ProductionSnapshot(Map.of(1L, new BigDecimal(cost)), Map.of(1L, dish),
                List.of(new SnapshotPack(PACK, 1L, List.of(new MenuSlot(1, 1L)))), settings(packPrice), List.of(FLOUR));
        return new Production(id, id + " NOV 26", (int) id, ProductionStatus.CLOSED, day, day, List.of(), snap,
                Map.of(), null, null);
    }

    private static Sale sale(LocalDate d, long branch, SaleType type, SaleLine... lines) {
        return new Sale(null, d, branch, null, type, null, null, null, null, null, List.of(lines));
    }

    private static SaleLine line(long lot, int qty, String price) {
        return new SaleLine(lot, PACK, qty, new BigDecimal(price));
    }

    private static SaleProfits profits(List<Production> lots) {
        return new SaleProfits(lots, List.of(FLOUR), List.of(),
                m -> Optional.of(new MonthClose(m, BigDecimal.ZERO, NOV1)), settings("1000"), List.of());
    }

    @Test
    void previousRangeHasSameLength() {
        LocalDate[] r = Analysis.previousRange(NOV1, NOV30);
        assertThat(r[0]).isEqualTo(LocalDate.of(2026, 10, 2));
        assertThat(r[1]).isEqualTo(LocalDate.of(2026, 10, 31));
    }

    @Test
    void totalsSkipNonIncomeAndFilterBranch() {
        List<Sale> sales = List.of(sale(NOV1, 1, SaleType.RETAIL, line(1, 2, "1000")),
                sale(NOV1, 1, SaleType.INTERNAL_USE, line(1, 1, "0")),
                sale(NOV1, 2, SaleType.RETAIL, line(1, 5, "1000")));
        var t = Analysis.totals(sales, NOV1, NOV30, 1L, profits(List.of()));
        assertThat(t.packs()).isEqualTo(2);
        assertThat(t.amount()).isEqualByComparingTo("2000");
        assertThat(t.profit()).isEqualByComparingTo("2000");
        assertThat(t.margin()).isEqualByComparingTo("1");
        assertThat(Analysis.totals(sales, NOV1, NOV30, null, profits(List.of())).packs()).isEqualTo(7);
    }

    @Test
    void marginIsZeroWithoutSales() {
        var t = Analysis.totals(List.of(), NOV1, NOV30, null, profits(List.of()));
        assertThat(t.packs()).isZero();
        assertThat(t.amount()).isEqualByComparingTo("0");
        assertThat(t.margin()).isEqualByComparingTo("0");
        assertThat(Analysis.packMargins(List.of(), NOV1, NOV30, null, profits(List.of()))).isEmpty();
    }

    @Test
    void packMarginWeightsCostBySoldLots() {
        Production a = lot(1, NOV1, "400", "1", "1000");
        Production b = lot(2, NOV1, "800", "1", "1000");
        List<Sale> sales = List.of(sale(NOV1, 1, SaleType.RETAIL, line(1, 3, "1000"), line(2, 1, "1000")));
        var m = Analysis.packMargins(sales, NOV1, NOV30, null, profits(List.of(a, b)));
        assertThat(m).singleElement().satisfies(x -> {
            assertThat(x.sold()).isEqualTo(4);
            assertThat(x.avgPrice()).isEqualByComparingTo("1000");
            assertThat(x.avgCost()).isEqualByComparingTo("500");
            assertThat(x.profitPerPack()).isEqualByComparingTo("500");
            assertThat(x.margin()).isEqualByComparingTo("0.5");
        });
    }

    @Test
    void eventsDetectRecipeAndPackPriceChanges() {
        Production a = lot(1, LocalDate.of(2026, 11, 2), "10", "100", "9000");
        Production b = lot(2, LocalDate.of(2026, 11, 20), "10", "120", "9500");
        var e = Analysis.events(List.of(), List.of(b, a), List.of(), Analysis.GroupBy.MONTH, List.of(),
                new BigDecimal("0.15"), NOV1, NOV30);
        assertThat(e).anySatisfy(x -> {
            assertThat(x.kind()).isEqualTo(EventKind.RECIPE);
            assertThat(x.dishId()).isEqualTo(1L);
            assertThat(x.productionId()).isEqualTo(2L);
        });
        assertThat(e).anySatisfy(x -> {
            assertThat(x.kind()).isEqualTo(EventKind.PACK_PRICE);
            assertThat(x.before()).isEqualByComparingTo("9000");
            assertThat(x.after()).isEqualByComparingTo("9500");
        });
    }

    @Test
    void eventsIncludeCompositionSkippingFirstVersion() {
        var v = List.of(new PackVersion(10L, PACK, LocalDate.of(2026, 9, 1), FIVE),
                new PackVersion(11L, PACK, LocalDate.of(2026, 11, 5), FIVE));
        var e = Analysis.events(v, List.of(), List.of(), Analysis.GroupBy.MONTH, List.of(), null, NOV1, NOV30);
        assertThat(e).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo(EventKind.COMPOSITION);
            assertThat(x.versionId()).isEqualTo(11L);
        });
    }

    @Test
    void eventsIncludeSupplyDropsAboveAlert() {
        var prices = List.of(new SupplyPrice(1L, 1, LocalDate.of(2026, 10, 1), new BigDecimal("1000")),
                new SupplyPrice(2L, 1, LocalDate.of(2026, 11, 3), new BigDecimal("800")),
                new SupplyPrice(3L, 2, LocalDate.of(2026, 10, 1), new BigDecimal("1000")),
                new SupplyPrice(4L, 2, LocalDate.of(2026, 11, 3), new BigDecimal("1100")));
        var e = Analysis.events(List.of(), List.of(), List.of(), Analysis.GroupBy.MONTH, prices,
                new BigDecimal("0.15"), NOV1, NOV30);
        assertThat(e).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo(EventKind.SUPPLY_PRICE);
            assertThat(x.supplyId()).isEqualTo(1L);
            assertThat(x.after()).isEqualByComparingTo("800");
        });
    }

    @Test
    void chargedPriceEventNeedsOnePercent() {
        Sale oct = sale(LocalDate.of(2026, 10, 5), 1, SaleType.RETAIL, line(1, 2, "1000"));
        var sales = List.of(oct, sale(LocalDate.of(2026, 11, 5), 1, SaleType.RETAIL, line(1, 1, "1005")),
                sale(LocalDate.of(2026, 11, 6), 2, SaleType.RETAIL, line(1, 1, "1005")));
        assertThat(Analysis.events(List.of(), List.of(), sales, Analysis.GroupBy.MONTH, List.of(), null,
                LocalDate.of(2026, 10, 1), NOV30)).isEmpty();
        var up = List.of(oct, sale(LocalDate.of(2026, 11, 5), 1, SaleType.RETAIL, line(1, 1, "1100")));
        assertThat(Analysis.events(List.of(), List.of(), up, Analysis.GroupBy.MONTH, List.of(), null,
                LocalDate.of(2026, 10, 1), NOV30))
                .singleElement().satisfies(x -> {
                    assertThat(x.kind()).isEqualTo(EventKind.CHARGED_PRICE);
                    assertThat(x.date()).isEqualTo(NOV1);
                    assertThat(x.before()).isEqualByComparingTo("1000");
                    assertThat(x.after()).isEqualByComparingTo("1100");
                });
    }

    @Test
    void priceChangeUsesLastPriceBeforeRange() {
        var prices = List.of(new SupplyPrice(1L, 1, LocalDate.of(2026, 9, 10), new BigDecimal("1000")),
                new SupplyPrice(2L, 1, LocalDate.of(2026, 11, 10), new BigDecimal("1300")),
                new SupplyPrice(3L, 2, LocalDate.of(2026, 11, 12), new BigDecimal("500")));
        var c = Analysis.priceChanges(prices, NOV1, NOV30);
        assertThat(c).singleElement().satisfies(x -> {
            assertThat(x.supplyId()).isEqualTo(1L);
            assertThat(x.firstPrice()).isEqualByComparingTo("1000");
            assertThat(x.lastPrice()).isEqualByComparingTo("1300");
            assertThat(x.changePct()).isEqualByComparingTo("0.3");
        });
    }

    private static Production lotStartedEarlier(long id, LocalDate start, LocalDate closed, String grams) {
        Production p = lot(id, closed, "10", grams, "1000");
        return new Production(p.id(), p.code(), p.number(), p.status(), start, closed, p.lines(), p.snapshot(),
                p.paidCosts(), p.leftovers(), p.version());
    }

    @Test
    void recipeEventsUseClosingDateAndNameThePack() {
        Production a = lot(1, LocalDate.of(2026, 10, 10), "10", "100", "1000");
        Production b = lotStartedEarlier(2, LocalDate.of(2026, 10, 28), LocalDate.of(2026, 11, 3), "120");
        var e = Analysis.events(List.of(), List.of(a, b), List.of(), Analysis.GroupBy.MONTH, List.of(), null,
                NOV1, NOV30);
        assertThat(e).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo(EventKind.RECIPE);
            assertThat(x.date()).isEqualTo(LocalDate.of(2026, 11, 3));
            assertThat(x.packId()).isEqualTo(PACK);
        });
    }

    @Test
    void priceChangesSkipUnchangedPrices() {
        var prices = List.of(new SupplyPrice(1L, 1, LocalDate.of(2026, 10, 1), new BigDecimal("1000")),
                new SupplyPrice(2L, 1, LocalDate.of(2026, 11, 10), new BigDecimal("1000")));
        assertThat(Analysis.priceChanges(prices, NOV1, NOV30)).isEmpty();
    }
}

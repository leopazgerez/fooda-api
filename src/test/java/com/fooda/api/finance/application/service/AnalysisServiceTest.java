package com.fooda.api.finance.application.service;

import com.fooda.api.catalog.fakes.InMemoryBranchRepository;
import com.fooda.api.catalog.fakes.InMemoryDishRepository;
import com.fooda.api.catalog.fakes.InMemoryPackRepository;
import com.fooda.api.catalog.fakes.InMemorySettingsRepository;
import com.fooda.api.catalog.fakes.InMemorySupplyRepository;
import com.fooda.api.core.domain.finance.EventKindLabel;
import com.fooda.api.core.domain.finance.MonthClose;
import com.fooda.api.core.domain.production.Production;
import com.fooda.api.core.domain.production.ProductionLine;
import com.fooda.api.core.domain.production.ProductionSnapshot;
import com.fooda.api.core.domain.production.ProductionStatus;
import com.fooda.api.core.domain.production.SnapshotPack;
import com.fooda.api.finance.application.port.in.AnalysisEvents;
import com.fooda.api.finance.application.port.in.PackMargins;
import com.fooda.api.production.fakes.FixedMonthCloses;
import com.fooda.api.production.fakes.InMemoryExpenseRepository;
import com.fooda.api.production.fakes.InMemoryProductionRepository;
import com.fooda.api.core.domain.catalog.*;
import com.fooda.api.core.domain.sales.Sale;
import com.fooda.api.core.domain.sales.SaleLine;
import com.fooda.api.core.domain.sales.SaleType;
import com.fooda.api.finance.application.port.in.VersionAt;
import com.fooda.api.sales.fakes.InMemorySaleRepository;
import com.fooda.api.shared.application.BusinessCalendar;
import com.fooda.api.shared.application.exception.ResourceNotFoundException;
import com.fooda.api.shared.domain.ValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalysisServiceTest {

    private final InMemorySaleRepository sales = new InMemorySaleRepository();
    private final InMemoryPackRepository packs = new InMemoryPackRepository();
    private final InMemoryDishRepository dishes = new InMemoryDishRepository();
    private final InMemoryBranchRepository branches = new InMemoryBranchRepository();
    private final InMemoryProductionRepository productions = new InMemoryProductionRepository();
    private final InMemorySupplyRepository supplies = new InMemorySupplyRepository();
    private final InMemoryExpenseRepository expenses = new InMemoryExpenseRepository();
    private final FixedMonthCloses closes = new FixedMonthCloses();
    private final InMemorySettingsRepository settings = new InMemorySettingsRepository();
    private final AnalysisService service = new AnalysisService(sales, packs, dishes, branches, productions, supplies,
            expenses, closes, settings,
            () -> List.of(new EventKindLabel(1L, "recipe", "Cambio de receta", "Un plato cambió de receta")),
            new BusinessCalendar(Clock.fixed(Instant.parse("2026-11-16T15:00:00Z"), ZoneOffset.UTC)));

    {
        settings.save(new Settings(new BigDecimal("1000"), null, null, 0, 0, BigDecimal.ZERO, 3, 30,
                new BigDecimal("0.15"), List.of(), List.of(Settings.FIXED_EXPENSE_TYPE), null));
        closes.closes.put(java.time.YearMonth.of(2026, 10), new MonthClose(java.time.YearMonth.of(2026, 10),
                BigDecimal.ZERO, LocalDate.of(2026, 11, 1)));
        closes.closes.put(java.time.YearMonth.of(2026, 11), new MonthClose(java.time.YearMonth.of(2026, 11),
                BigDecimal.ZERO, LocalDate.of(2026, 11, 16)));
        supplies.save(new Supply(1L, "Harina", Unit.G, 1, null, BigDecimal.ONE, null, null, null, true, null));
    }

    private static final LocalDate NOV1 = LocalDate.of(2026, 11, 1);
    private static final LocalDate NOV16 = LocalDate.of(2026, 11, 16);

    private Production lot(long id, int number, String closedOn, String cost) {
        Dish d = new Dish(dishA, "Milanesa", List.of(new RecipeLine(1L, BigDecimal.ONE, Unit.G, BigDecimal.ONE)), null);
        var snap = new ProductionSnapshot(Map.of(1L, new BigDecimal(cost)), Map.of(dishA, d),
                List.of(new SnapshotPack(pack, 1L, List.of(new MenuSlot(1, dishA)))), settings.require(),
                supplies.findAll());
        LocalDate day = LocalDate.parse(closedOn);
        return productions.save(new Production(id, number + " NOV 26", number, ProductionStatus.CLOSED, day, day,
                List.of(new ProductionLine(pack, 10, 10)), snap, Map.of(), null, null));
    }

    private long branch(String name) {
        return branches.save(new Branch(null, name, "", 10, 1, 1, new Shipping(ShippingType.AMOUNT, BigDecimal.ZERO),
                false, false, null)).id();
    }

    private void sell(LocalDate day, long branchId, long lot, int qty) {
        sales.add(new Sale(null, day, branchId, null, SaleType.RETAIL, null, null, null, null, null,
                List.of(new SaleLine(lot, pack, qty, new BigDecimal("1000")))));
    }

    @Test
    void summaryComparesWithPreviousRange() {
        long b = branch("JVG");
        lot(1, 1, "2026-10-10", "400");
        sell(LocalDate.of(2026, 10, 20), b, 1, 1);
        sell(LocalDate.of(2026, 11, 5), b, 1, 3);
        var r = service.summary(NOV1, NOV16, null);
        assertThat(r.previousFrom()).isEqualTo(LocalDate.of(2026, 10, 16));
        assertThat(r.previousTo()).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(r.current().packs()).isEqualTo(3);
        assertThat(r.current().profit()).isEqualByComparingTo("1800");
        assertThat(r.previous().packs()).isEqualTo(1);
    }

    @Test
    void unknownBranchIs404() {
        assertThatThrownBy(() -> service.summary(NOV1, NOV16, 999L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.packs(NOV1, NOV16, null, 999L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void branchWithoutSalesKeepsCostSections() {
        long b = branch("JVG");
        long empty = branch("Metán");
        lot(1, 1, "2026-11-03", "400");
        sell(LocalDate.of(2026, 11, 5), b, 1, 3);
        assertThat(service.summary(NOV1, NOV16, empty).current().packs()).isZero();
        var m = service.margin(NOV1, NOV16, empty);
        assertThat(m.packs()).isEmpty();
        assertThat(m.productions()).singleElement().satisfies(x -> {
            assertThat(x.code()).isEqualTo("1 NOV 26");
            assertThat(x.costPerPack()).isEqualByComparingTo("400");
        });
    }

    @Test
    void marginProductionsExcludeInitialLot() {
        lot(1, 0, "2026-11-02", "400");
        lot(2, 1, "2026-11-03", "500");
        assertThat(service.margin(NOV1, NOV16, null).productions()).extracting(PackMargins.ProductionCost::productionId)
                .containsExactly(2L);
    }

    @Test
    void costDriversWithoutPreviousProductionAreEmpty() {
        lot(1, 1, "2026-11-03", "400");
        var d = service.costDrivers(1, pack);
        assertThat(d.previousProductionId()).isNull();
        assertThat(d.drivers()).isEmpty();
    }

    @Test
    void costDriversCompareWithPreviousLotOfThatPack() {
        lot(1, 1, "2026-10-03", "400");
        lot(2, 2, "2026-11-03", "500");
        var d = service.costDrivers(2, pack);
        assertThat(d.previousCode()).isEqualTo("1 NOV 26");
        assertThat(d.totalAfter().subtract(d.totalBefore())).isEqualByComparingTo("100");
        assertThat(d.drivers()).singleElement().satisfies(x -> assertThat(x.supply()).isEqualTo("Harina"));
    }

    @Test
    void costDriversRequirePackInProduction() {
        lot(1, 1, "2026-11-03", "400");
        assertThatThrownBy(() -> service.costDrivers(1, null)).isInstanceOf(ValidationException.class)
                .extracting("field").isEqualTo("packId");
        assertThatThrownBy(() -> service.costDrivers(1, 999L)).isInstanceOf(ValidationException.class)
                .extracting("field").isEqualTo("packId");
        assertThatThrownBy(() -> service.costDrivers(99, pack)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void priceChangesCarryImpactPerPack() {
        lot(1, 1, "2026-11-03", "1");
        supplies.addPrice(new SupplyPrice(null, 1L, LocalDate.of(2026, 10, 1), new BigDecimal("1")));
        supplies.addPrice(new SupplyPrice(null, 1L, LocalDate.of(2026, 11, 10), new BigDecimal("1.5")));
        var r = service.priceChanges(NOV1, NOV16);
        assertThat(r.supplies()).singleElement().satisfies(x -> {
            assertThat(x.supply()).isEqualTo("Harina");
            assertThat(x.changePct()).isEqualByComparingTo("0.5");
            assertThat(x.impactPerPack()).singleElement()
                    .satisfies(i -> assertThat(i.amount()).isEqualByComparingTo("0.5"));
        });
    }

    @Test
    void priceChangeOfACompositePartReachesThePacksUsingTheComposite() {
        supplies.save(new Supply(2L, "Pimiento rojo", Unit.G, 1, null, BigDecimal.ONE, null, null, null, true, null));
        supplies.save(new Supply(3L, "Pimiento verde", Unit.G, 1, null, BigDecimal.ONE, null, null, null, true, null));
        supplies.save(new Supply(4L, "Pimiento", Unit.G, 1, null, BigDecimal.ONE, null, null,
                new Composite(CompositeRule.AVERAGE, List.of(2L, 3L)), true, null));
        Dish d = new Dish(dishA, "Wok", List.of(new RecipeLine(4L, new BigDecimal("2"), Unit.G, BigDecimal.ONE)), null);
        var snap = new ProductionSnapshot(Map.of(2L, BigDecimal.ONE, 3L, BigDecimal.ONE, 4L, BigDecimal.ONE),
                Map.of(dishA, d), List.of(new SnapshotPack(pack, 1L, List.of(new MenuSlot(1, dishA)))),
                settings.require(), supplies.findAll());
        LocalDate day = LocalDate.of(2026, 11, 3);
        productions.save(new Production(1L, "1 NOV 26", 1, ProductionStatus.CLOSED, day, day,
                List.of(new ProductionLine(pack, 10, 10)), snap, Map.of(), null, null));
        supplies.addPrice(new SupplyPrice(null, 2L, LocalDate.of(2026, 10, 1), new BigDecimal("1")));
        supplies.addPrice(new SupplyPrice(null, 2L, LocalDate.of(2026, 11, 10), new BigDecimal("3")));
        // 2 g del compuesto promedio = 1 g de rojo; +2 por gramo
        assertThat(service.priceChanges(NOV1, NOV16).supplies()).singleElement()
                .satisfies(x -> assertThat(x.impactPerPack()).singleElement()
                        .satisfies(i -> assertThat(i.amount()).isEqualByComparingTo("2")));
    }

    @Test
    void priceChangeImpactUsesTheContentFrozenWithTheQuantities() {
        lot(1, 1, "2026-11-03", "1");
        supplies.save(new Supply(1L, "Harina", Unit.G, 1, null, new BigDecimal("2"), null, null, null, true, null));
        supplies.addPrice(new SupplyPrice(null, 1L, LocalDate.of(2026, 10, 1), new BigDecimal("1")));
        supplies.addPrice(new SupplyPrice(null, 1L, LocalDate.of(2026, 11, 10), new BigDecimal("1.5")));
        assertThat(service.priceChanges(NOV1, NOV16).supplies()).singleElement()
                .satisfies(x -> assertThat(x.impactPerPack()).singleElement()
                        .satisfies(i -> assertThat(i.amount()).isEqualByComparingTo("0.5")));
    }

    @Test
    void rangeStartingAfterItsEndIs400() {
        for (Runnable call : List.<Runnable>of(() -> service.summary(NOV16, NOV1, null),
                () -> service.margin(NOV16, NOV1, null), () -> service.events(NOV16, NOV1, null, null),
                () -> service.priceChanges(NOV16, NOV1), () -> service.packs(NOV16, NOV1, null, null))) {
            assertThatThrownBy(call::run).isInstanceOf(ValidationException.class).extracting("field", "message")
                    .containsExactly("from", "La fecha desde no puede ser posterior a la fecha hasta");
        }
    }

    @Test
    void chargedPriceChangeOnTheFirstPeriodOfTheRangeIsAnEvent() {
        long a = branch("JVG");
        lot(1, 1, "2026-09-03", "400");
        sales.add(new Sale(null, LocalDate.of(2026, 9, 5), a, null, SaleType.RETAIL, null, null, null, null, null,
                List.of(new SaleLine(1, pack, 1, new BigDecimal("900")))));
        sell(LocalDate.of(2026, 10, 5), a, 1, 1);
        sales.add(new Sale(null, LocalDate.of(2026, 11, 5), a, null, SaleType.RETAIL, null, null, null, null, null,
                List.of(new SaleLine(1, pack, 1, new BigDecimal("1300")))));
        // el salto de sep a oct queda fuera del rango; el de oct a nov cae en su primer período
        assertThat(service.events(NOV1, NOV16, null, null).events()).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo("charged_price");
            assertThat(x.date()).isEqualTo(NOV1);
            assertThat(x.before()).isEqualByComparingTo("1000");
            assertThat(x.after()).isEqualByComparingTo("1300");
        });
    }

    @Test
    void eventKindsComeFromTheirTable() {
        assertThat(service.eventKinds()).extracting(EventKindLabel::name).containsExactly("Cambio de receta");
    }

    @Test
    void eventsNameTheirSubjects() {
        version("2026-09-05", dishA, dishA);
        version("2026-11-05", dishB, dishA);
        var e = service.events(NOV1, NOV16, null, null);
        assertThat(e.events()).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo("composition");
            assertThat(x.pack()).isEqualTo("Clásico");
        });
    }

    private final long pack = packs.save(new Pack(null, 1, "Clásico", true, null, null)).id();
    private final long dishA = dish("Milanesa");
    private final long dishB = dish("Tarta");

    private long dish(String name) {
        return dishes.save(new Dish(null, name, List.of(new RecipeLine(1L, BigDecimal.ONE, Unit.G, BigDecimal.ONE)),
                null)).id();
    }

    private void version(String from, long first, long fifth) {
        packs.addVersion(new PackVersion(null, pack, LocalDate.parse(from), List.of(new MenuSlot(1, first),
                new MenuSlot(2, dishA), new MenuSlot(3, dishA), new MenuSlot(4, dishA), new MenuSlot(5, fifth))));
    }

    @Test
    void defaultsAreTwoMonthsBackUntilToday() {
        var r = service.packs(null, null, null, null);
        assertThat(r.from()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(r.to()).isEqualTo(LocalDate.of(2026, 11, 16));
        assertThat(r.groupBy()).isEqualTo("month");
    }

    @Test
    void changesSkipTheFirstVersionOfEachPack() {
        version("2026-09-05", dishA, dishA);
        version("2026-10-05", dishB, dishA);
        version("2026-08-01", dishA, dishA);
        sales.add(new Sale(null, LocalDate.of(2026, 10, 7), 3, null, SaleType.RETAIL, null, null, null, null, null,
                List.of(new SaleLine(1L, pack, 2, new BigDecimal("10")))));
        var r = service.packs(null, null, "month", null);
        assertThat(r.changes()).extracting(c -> c.validFrom())
                .containsExactly(LocalDate.of(2026, 9, 5), LocalDate.of(2026, 10, 5));
        assertThat(r.rows()).singleElement().satisfies(row -> {
            assertThat(row.pack()).isEqualTo("Clásico");
            assertThat(row.amount()).isEqualByComparingTo("20");
        });
    }

    @Test
    void versionAtReturnsTheOneInForceAndItsDiff() {
        version("2026-09-01", dishA, dishA);
        version("2026-10-01", dishB, dishA);
        var first = service.versionAt(pack, LocalDate.of(2026, 9, 15));
        assertThat(first.until()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(first.previous()).isNull();
        assertThat(first.changes()).isEmpty();
        var second = service.versionAt(pack, LocalDate.of(2026, 10, 1));
        assertThat(second.until()).isNull();
        assertThat(second.previous().validFrom()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(second.changes()).containsExactly(new VersionAt.Change(1, "Milanesa", "Tarta", 1));
        assertThat(second.menus().get(0)).isEqualTo(new VersionAt.Menu(1, "Tarta"));
        assertThat(service.versionAt(pack, null).version().validFrom()).isEqualTo(LocalDate.of(2026, 10, 1));
    }

    @Test
    void versionAtErrors() {
        version("2026-09-01", dishA, dishA);
        assertThatThrownBy(() -> service.versionAt(999, null)).isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Pack no encontrado");
        assertThatThrownBy(() -> service.versionAt(pack, LocalDate.of(2026, 8, 31)))
                .isInstanceOf(ValidationException.class).hasMessage("El pack no tenía versión en esa fecha");
    }

    @Test
    void unknownPackAndBranchShowADash() {
        sales.add(new Sale(null, LocalDate.of(2026, 10, 7), 77, null, SaleType.RETAIL, null, null, null, null, null,
                List.of(new SaleLine(1L, 888, 1, BigDecimal.TEN))));
        assertThat(service.packs(null, null, null, null).rows()).singleElement().satisfies(r -> {
            assertThat(r.pack()).isEqualTo("—");
            assertThat(r.branch()).isEqualTo("—");
        });
    }

    @Test
    void chargedPriceEventsFollowTheBranchFilter() {
        long a = branch("JVG");
        long b = branch("Metán");
        lot(1, 1, "2026-09-03", "400");
        sell(LocalDate.of(2026, 10, 5), a, 1, 1);
        sales.add(new Sale(null, LocalDate.of(2026, 11, 5), b, null, SaleType.RETAIL, null, null, null, null, null,
                List.of(new SaleLine(1, pack, 1, new BigDecimal("1500")))));
        sell(LocalDate.of(2026, 11, 6), a, 1, 1);
        LocalDate oct1 = LocalDate.of(2026, 10, 1);
        assertThat(service.events(oct1, NOV16, null, null).events()).extracting(AnalysisEvents.Event::kind)
                .contains("charged_price");
        assertThat(service.events(oct1, NOV16, null, a).events()).extracting(AnalysisEvents.Event::kind)
                .doesNotContain("charged_price");
        assertThatThrownBy(() -> service.events(oct1, NOV16, null, 999L)).isInstanceOf(ResourceNotFoundException.class);
    }
}

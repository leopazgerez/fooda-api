package com.fooda.api.core.domain.finance;

import com.fooda.api.core.domain.catalog.Dish;
import com.fooda.api.core.domain.catalog.MenuSlot;
import com.fooda.api.core.domain.catalog.RecipeLine;
import com.fooda.api.core.domain.catalog.Settings;
import com.fooda.api.core.domain.catalog.Supply;
import com.fooda.api.core.domain.catalog.Unit;
import com.fooda.api.core.domain.production.Production;
import com.fooda.api.core.domain.production.ProductionRules;
import com.fooda.api.core.domain.production.ProductionSnapshot;
import com.fooda.api.core.domain.production.ProductionStatus;
import com.fooda.api.core.domain.production.SnapshotPack;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CostDriversTest {

    private static final long PACK = 7L;
    private static final Settings ST = new Settings(new BigDecimal("45000"), null, null, 0, 0, BigDecimal.ZERO, 3, 30,
            BigDecimal.TEN, List.of(), List.of(Settings.FIXED_EXPENSE_TYPE), null);
    private static final Supply X = supply(1L, "X");
    private static final Supply Y = supply(2L, "Y");
    private static final Supply Z = supply(3L, "Z");

    private static Supply supply(long id, String name) {
        return new Supply(id, name, Unit.G, 1, null, BigDecimal.ONE, null, null, null, true, null);
    }

    private static RecipeLine l(long supply, String qty) {
        return new RecipeLine(supply, new BigDecimal(qty), Unit.G, BigDecimal.ONE);
    }

    private static Production lot(long id, List<RecipeLine> recipe, Map<Long, BigDecimal> costs,
                                  Map<Long, BigDecimal> paid) {
        Dish dish = new Dish(1L, "Plato", recipe, null);
        LocalDate d = LocalDate.of(2026, 11, (int) id);
        var snap = new ProductionSnapshot(costs, Map.of(1L, dish),
                List.of(new SnapshotPack(PACK, 1L, List.of(new MenuSlot(1, 1L)))), ST, List.of(X, Y, Z));
        return new Production(id, id + " NOV 26", (int) id, ProductionStatus.CLOSED, d, d, List.of(), snap, paid, null,
                null);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @Test
    void driversSplitPriceAndQuantity() {
        Production a = lot(1, List.of(l(1, "100")), Map.of(1L, bd("2")), Map.of());
        Production b = lot(2, List.of(l(1, "120")), Map.of(1L, bd("3")), Map.of());
        var d = Analysis.costDrivers(a, b, PACK, List.of(X, Y, Z), BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(d).hasSize(1);
        assertThat(d.get(0).supplyId()).isEqualTo(1L);
        assertThat(d.get(0).priceEffect()).isEqualByComparingTo("100");
        assertThat(d.get(0).quantityEffect()).isEqualByComparingTo("60");
        assertThat(d.get(0).total()).isEqualByComparingTo("160");
    }

    @Test
    void driversSumToCostPerPackDifference() {
        Production a = lot(1, List.of(l(1, "100"), l(2, "50")), Map.of(1L, bd("2"), 2L, bd("4")), Map.of());
        Production b = lot(2, List.of(l(1, "100"), l(3, "30")), Map.of(1L, bd("2.5"), 3L, bd("6")), Map.of());
        var d = Analysis.costDrivers(a, b, PACK, List.of(X, Y, Z), bd("500"), bd("700"));
        BigDecimal before = ProductionRules.packCost(a, PACK, List.of(X, Y, Z)).actual().add(bd("500"));
        BigDecimal after = ProductionRules.packCost(b, PACK, List.of(X, Y, Z)).actual().add(bd("700"));
        BigDecimal sum = d.stream().map(Analysis.Driver::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualByComparingTo(after.subtract(before));
        assertThat(d).anySatisfy(x -> {
            assertThat(x.supplyId()).isZero();
            assertThat(x.total()).isEqualByComparingTo("200");
        });
        assertThat(d.get(0).total().abs()).isGreaterThanOrEqualTo(d.get(d.size() - 1).total().abs());
    }

    @Test
    void paidCostsOverrideSnapshot() {
        Production a = lot(1, List.of(l(1, "100")), Map.of(1L, bd("2")), Map.of());
        Production b = lot(2, List.of(l(1, "100")), Map.of(1L, bd("2")), Map.of(1L, bd("3")));
        var d = Analysis.costDrivers(a, b, PACK, List.of(X, Y, Z), BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(d).singleElement().satisfies(x -> assertThat(x.priceEffect()).isEqualByComparingTo("100"));
    }
}

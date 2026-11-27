package com.fooda.api.catalog.infrastructure.out.persistence;

import com.fooda.api.TestcontainersConfiguration;
import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.core.domain.catalog.LookupType;
import com.fooda.api.core.domain.catalog.Unit;
import com.fooda.api.core.domain.expense.PaymentMethod;
import com.fooda.api.core.domain.sales.SaleType;
import com.fooda.api.core.domain.stock.MovementType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({LookupPersistenceAdapter.class, TestcontainersConfiguration.class})
class LookupPersistenceAdapterTest {

    @Autowired LookupPersistenceAdapter lookups;
    @Autowired JdbcTemplate jdbc;

    private List<String> codes(LookupType t) {
        return lookups.findAll(t).stream().map(LookupItem::code).toList();
    }

    @Test
    void eachTableHasExactlyTheCodesTheLogicKnowsInOrder() {
        assertThat(codes(LookupType.STOCK_MOVEMENT_TYPES))
                .containsExactlyElementsOf(Arrays.stream(MovementType.values()).map(MovementType::code).toList());
        assertThat(codes(LookupType.SALE_TYPES))
                .containsExactlyElementsOf(Arrays.stream(SaleType.values()).map(SaleType::code).toList());
        assertThat(codes(LookupType.PAYMENT_METHODS))
                .containsExactlyElementsOf(Arrays.stream(PaymentMethod.values()).map(PaymentMethod::code).toList());
        assertThat(codes(LookupType.UNITS))
                .containsExactlyElementsOf(Arrays.stream(Unit.values()).map(Unit::code).toList());
        assertThat(lookups.find(LookupType.UNITS, "g")).get().extracting(LookupItem::name).isEqualTo("Gramos");
        assertThat(lookups.find(LookupType.UNITS, "kg")).isEmpty();
    }

    @Test
    void updateBumpsTheVersionAndRejectsAStaleOne() {
        LookupItem cash = lookups.find(LookupType.PAYMENT_METHODS, "cash").orElseThrow();
        LookupItem saved = lookups.update(LookupType.PAYMENT_METHODS,
                new LookupItem(cash.id(), "cash", "Contado", 7, false, cash.version()), 42L);
        assertThat(saved).isEqualTo(new LookupItem(cash.id(), "cash", "Contado", 7, false, cash.version() + 1));
        assertThat(jdbc.queryForObject("SELECT updated_by FROM payment_method WHERE code = 'cash'", Long.class))
                .isEqualTo(42L);
        assertThatThrownBy(() -> lookups.update(LookupType.PAYMENT_METHODS,
                new LookupItem(cash.id(), "cash", "Otra vez", 7, false, cash.version()), 42L))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void rowsHaveIdAndAuditColumnsAndSoftDeletedOnesAreHidden() {
        assertThat(lookups.findAll(LookupType.UNITS)).allSatisfy(u -> assertThat(u.id()).isPositive());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM unit WHERE created_at IS NOT NULL"
                + " AND updated_at IS NOT NULL AND created_by IS NULL AND deleted_at IS NULL", Long.class)).isEqualTo(3L);
        jdbc.update("UPDATE unit SET deleted_at = now(), deleted_by = 1 WHERE code = 'ml'");
        assertThat(codes(LookupType.UNITS)).containsExactly("g", "u");
        assertThat(lookups.find(LookupType.UNITS, "ml")).isEmpty();
    }

    @Test
    void columnsReferenceTheirTableInsteadOfACheck() {
        List<String> fks = jdbc.queryForList("SELECT conrelid::regclass || '.' || conname || ' -> '"
                + " || confrelid::regclass FROM pg_constraint WHERE contype = 'f'", String.class);
        assertThat(fks).contains("stock_movement.stock_movement_type_fk -> stock_movement_type",
                "sale.sale_type_fk -> sale_type", "sale.sale_payment_method_fk -> payment_method",
                "payment.payment_method_fk -> payment_method", "expense.expense_method_fk -> payment_method",
                "supply.supply_unit_fk -> unit", "recipe_line.recipe_line_unit_fk -> unit");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_constraint WHERE contype = 'c' AND conname IN"
                + " ('stock_movement_type_check', 'sale_type_check', 'sale_payment_method_check', 'payment_method_check',"
                + " 'expense_method_check', 'supply_unit_check', 'recipe_line_unit_check')", Long.class)).isZero();
        assertThatThrownBy(() -> jdbc.update("INSERT INTO unit (code, name) VALUES ('g', 'otra')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

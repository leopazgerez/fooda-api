package com.fooda.api.catalog.application.service;

import com.fooda.api.catalog.application.port.in.LookupChanges;
import com.fooda.api.catalog.fakes.InMemoryLookupRepository;
import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.core.domain.catalog.LookupType;
import com.fooda.api.shared.DirectTransactions;
import com.fooda.api.shared.application.Field;
import com.fooda.api.shared.application.exception.ResourceNotFoundException;
import com.fooda.api.shared.domain.ValidationException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LookupServiceTest {

    private final InMemoryLookupRepository repo = new InMemoryLookupRepository();
    private final LookupService service = new LookupService(repo, new DirectTransactions());

    {
        repo.put(LookupType.PAYMENT_METHODS, new LookupItem(2L, "cash", "Efectivo", 2, true, 0L));
        repo.put(LookupType.PAYMENT_METHODS, new LookupItem(1L, "transfer", "Transferencia", 1, true, 0L));
    }

    private static LookupChanges changes(String name, Integer sortOrder, Boolean active) {
        return new LookupChanges(name == null ? Field.absent() : Field.of(name),
                sortOrder == null ? Field.absent() : Field.of(sortOrder),
                active == null ? Field.absent() : Field.of(active), Field.absent());
    }

    @Test
    void listsByOrderAndFindsByCode() {
        assertThat(service.list("payment-methods")).extracting(LookupItem::code).containsExactly("transfer", "cash");
        assertThat(service.get("payment-methods", "cash").name()).isEqualTo("Efectivo");
    }

    @Test
    void unknownListOrCodeIs404() {
        assertThatThrownBy(() -> service.list("colors")).isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Lista no encontrada");
        assertThatThrownBy(() -> service.get("payment-methods", "debito"))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Valor no encontrado");
    }

    @Test
    void updateChangesOnlyLabelsAndKeepsTheRest() {
        LookupItem u = service.update("payment-methods", "cash", changes("  Contado ", null, false), 1L);
        assertThat(u).isEqualTo(new LookupItem(2L, "cash", "Contado", 2, false, 1L));
        assertThat(service.update("payment-methods", "cash", changes(null, 9, null), 1L).sortOrder()).isEqualTo(9);
    }

    @Test
    void nameIsRequiredAndShort() {
        assertThatThrownBy(() -> service.update("payment-methods", "cash", changes(" ", null, null), 1L))
                .isInstanceOf(ValidationException.class).hasMessage("Completá nombre");
        assertThatThrownBy(() -> service.update("payment-methods", "cash", changes("x".repeat(61), null, null), 1L))
                .isInstanceOf(ValidationException.class).extracting("field", "message")
                .containsExactly("name", "El nombre tiene hasta 60 caracteres");
    }
}

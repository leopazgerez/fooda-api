package com.fooda.api.finance.infrastructure.out.persistence;

import com.fooda.api.TestcontainersConfiguration;
import com.fooda.api.core.domain.finance.EventKind;
import com.fooda.api.core.domain.finance.EventKindLabel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({EventKindPersistenceAdapter.class, TestcontainersConfiguration.class})
class EventKindPersistenceAdapterTest {

    @Autowired EventKindPersistenceAdapter kinds;

    @Test
    void tableHasExactlyTheKindsTheCodeEmitsInOrderWithNames() {
        assertThat(kinds.findAll()).extracting(EventKindLabel::code)
                .containsExactlyElementsOf(Arrays.stream(EventKind.values()).map(EventKind::code).toList());
        assertThat(kinds.findAll()).allSatisfy(k -> {
            assertThat(k.name()).isNotBlank();
            assertThat(k.description()).isNotBlank();
        });
    }
}

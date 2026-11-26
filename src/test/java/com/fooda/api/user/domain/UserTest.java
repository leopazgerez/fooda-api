package com.fooda.api.user.domain;

import com.fooda.api.shared.domain.ValidationException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserTest {

    @Test
    void normalizesEmail() {
        assertThat(new User(null, "  Ana@Mail.com ", "Ana", "h", Role.USER, false, true).email())
                .isEqualTo("ana@mail.com");
    }

    @Test
    void rejectsEmailWithoutAt() {
        assertThatThrownBy(() -> new User(null, "ana", "Ana", "h", Role.USER, false, true))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.field()).isEqualTo("email"));
    }

    @Test
    void rejectsNullRole() {
        assertThatThrownBy(() -> new User(null, "a@b.c", "Ana", "h", null, false, true))
                .isInstanceOfSatisfying(ValidationException.class, e -> {
                    assertThat(e.field()).isEqualTo("role");
                    assertThat(e.getMessage()).isEqualTo("El rol es obligatorio");
                });
    }

    @Test
    void toStringHidesHash() {
        assertThat(new User(null, "a@b.c", "Ana", "h4sh", Role.USER, false, true).toString()).doesNotContain("h4sh");
    }

    @Test
    void emailAndNameMessages() {
        assertThatThrownBy(() -> new User(null, "  ", "Ana", "h", Role.USER, false, true))
                .hasMessage("El email es obligatorio");
        assertThatThrownBy(() -> new User(null, "a".repeat(120) + "@x.com", "Ana", "h", Role.USER, false, true))
                .hasMessage("El email puede tener como máximo 120 caracteres");
        assertThatThrownBy(() -> new User(null, "ana", "Ana", "h", Role.USER, false, true))
                .hasMessage("El email no es válido");
        assertThatThrownBy(() -> new User(null, "a@b.c", " ", "h", Role.USER, false, true))
                .hasMessage("El nombre es obligatorio");
        assertThatThrownBy(() -> new User(null, "a@b.c", "n".repeat(121), "h", Role.USER, false, true))
                .hasMessage("El nombre puede tener como máximo 120 caracteres");
    }
}

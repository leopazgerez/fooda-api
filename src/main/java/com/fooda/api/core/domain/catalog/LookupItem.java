package com.fooda.api.core.domain.catalog;

import com.fooda.api.shared.domain.ValidationException;

/** Un valor de una {@link LookupType}: el código lo usa la lógica y no cambia; el resto es para mostrar. */
public record LookupItem(Long id, String code, String name, int sortOrder, boolean active, Long version) {

    public LookupItem {
        if (name == null || name.isBlank()) {
            throw new ValidationException("name", "Completá nombre");
        }
        name = name.strip();
        if (name.length() > 60) {
            throw new ValidationException("name", "El nombre tiene hasta 60 caracteres");
        }
    }
}

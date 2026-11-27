package com.fooda.api.core.application.port.out;

import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.core.domain.catalog.LookupType;

import java.util.List;
import java.util.Optional;

public interface LookupRepository {

    /** Por orden y código. */
    List<LookupItem> findAll(LookupType type);

    Optional<LookupItem> find(LookupType type, String code);

    /** Nombre, orden y activo, a nombre de {@code actorId}; 409 si {@code item.version()} ya no es la guardada. */
    LookupItem update(LookupType type, LookupItem item, long actorId);
}

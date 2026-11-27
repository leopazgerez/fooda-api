package com.fooda.api.catalog.application.service;

import com.fooda.api.catalog.application.port.in.LookupChanges;
import com.fooda.api.catalog.application.port.in.LookupUseCase;
import com.fooda.api.core.application.port.out.LookupRepository;
import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.core.domain.catalog.LookupType;
import com.fooda.api.shared.application.exception.ResourceNotFoundException;
import com.fooda.api.shared.application.port.out.Transactions;

import java.util.List;

public class LookupService implements LookupUseCase {

    private final LookupRepository lookups;
    private final Transactions tx;

    public LookupService(LookupRepository lookups, Transactions tx) {
        this.lookups = lookups;
        this.tx = tx;
    }

    private static LookupType type(String path) {
        return LookupType.of(path).orElseThrow(() -> new ResourceNotFoundException("Lista no encontrada"));
    }

    @Override
    public List<LookupItem> list(String type) {
        return lookups.findAll(type(type));
    }

    @Override
    public LookupItem get(String type, String code) {
        return lookups.find(type(type), code).orElseThrow(() -> new ResourceNotFoundException("Valor no encontrado"));
    }

    @Override
    public LookupItem update(String type, String code, LookupChanges c, long actorId) {
        return tx.get(() -> {
            LookupItem l = get(type, code);
            LookupItem changed = new LookupItem(l.id(), l.code(), c.name().or(l.name()),
                    c.sortOrder().or(l.sortOrder()), c.active().or(l.active()), c.version().or(l.version()));
            return lookups.update(type(type), changed, actorId);
        });
    }
}

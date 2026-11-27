package com.fooda.api.catalog.fakes;

import com.fooda.api.core.application.port.out.LookupRepository;
import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.core.domain.catalog.LookupType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class InMemoryLookupRepository implements LookupRepository {

    private final Map<LookupType, Map<String, LookupItem>> rows = new EnumMap<>(LookupType.class);

    public void put(LookupType type, LookupItem item) {
        rows.computeIfAbsent(type, t -> new LinkedHashMap<>()).put(item.code(), item);
    }

    @Override
    public List<LookupItem> findAll(LookupType type) {
        List<LookupItem> out = new ArrayList<>(rows.getOrDefault(type, Map.of()).values());
        out.sort(Comparator.comparingInt(LookupItem::sortOrder).thenComparing(LookupItem::code));
        return out;
    }

    @Override
    public Optional<LookupItem> find(LookupType type, String code) {
        return Optional.ofNullable(rows.getOrDefault(type, Map.of()).get(code));
    }

    @Override
    public LookupItem update(LookupType type, LookupItem item, long actorId) {
        LookupItem saved = new LookupItem(item.id(), item.code(), item.name(), item.sortOrder(), item.active(),
                item.version() + 1);
        put(type, saved);
        return saved;
    }
}

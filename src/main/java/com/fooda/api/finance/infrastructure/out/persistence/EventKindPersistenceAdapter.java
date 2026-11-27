package com.fooda.api.finance.infrastructure.out.persistence;

import com.fooda.api.core.application.port.out.EventKindRepository;
import com.fooda.api.core.domain.finance.EventKindLabel;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public class EventKindPersistenceAdapter implements EventKindRepository {

    private final EventKindJpaRepository repo;

    public EventKindPersistenceAdapter(EventKindJpaRepository repo) {
        this.repo = repo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventKindLabel> findAll() {
        return repo.findAllByOrderBySortOrder().stream()
                .map(e -> new EventKindLabel(e.id, e.code, e.name, e.description)).toList();
    }
}

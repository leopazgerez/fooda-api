package com.fooda.api.finance.infrastructure.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Tabla de referencia (la siembra V8): sin auditoría ni borrado lógico. */
@Entity
@Table(name = "analysis_event_kind")
class EventKindJpaEntity {

    @Id
    @Column(name = "code", length = 20)
    String code;

    @Column(name = "name", nullable = false, length = 60)
    String name;

    @Column(name = "description", nullable = false, length = 200)
    String description;

    @Column(name = "sort_order", nullable = false)
    short sortOrder;
}

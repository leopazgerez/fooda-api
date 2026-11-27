package com.fooda.api.finance.infrastructure.out.persistence;

import com.fooda.api.shared.infrastructure.out.persistence.AuditedJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;

/** Tabla de referencia (la siembran V8 y V10): solo lectura. */
@Entity
@Table(name = "analysis_event_kind")
@SQLRestriction("deleted_at IS NULL")
class EventKindJpaEntity extends AuditedJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "analysis_event_kind_id")
    Long id;

    @Column(name = "code", nullable = false, length = 20)
    String code;

    @Column(name = "name", nullable = false, length = 60)
    String name;

    @Column(name = "description", nullable = false, length = 200)
    String description;

    @Column(name = "sort_order", nullable = false)
    short sortOrder;
}

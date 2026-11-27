package com.fooda.api.finance.infrastructure.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface EventKindJpaRepository extends JpaRepository<EventKindJpaEntity, String> {

    List<EventKindJpaEntity> findAllByOrderBySortOrder();
}

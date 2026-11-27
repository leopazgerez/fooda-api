package com.fooda.api.core.application.port.out;

import com.fooda.api.core.domain.finance.EventKindLabel;

import java.util.List;

public interface EventKindRepository {

    /** Por {@code sort_order}. */
    List<EventKindLabel> findAll();
}

package com.fooda.api.catalog.application.port.in;

import com.fooda.api.core.domain.catalog.LookupItem;

import java.util.List;

/** {@code type}: stock-movement-types, sale-types, payment-methods o units; otro → 404. Los códigos no cambian. */
public interface LookupUseCase {

    List<LookupItem> list(String type);

    LookupItem get(String type, String code);

    LookupItem update(String type, String code, LookupChanges changes, long actorId);
}

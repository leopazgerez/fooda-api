package com.fooda.api.catalog.application.port.in;

import com.fooda.api.shared.application.Field;

public record LookupChanges(Field<String> name, Field<Integer> sortOrder, Field<Boolean> active, Field<Long> version) {
}

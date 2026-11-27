package com.fooda.api.core.domain.finance;

/** Una fila de {@code analysis_event_kind}: el código que emite {@link EventKind} y cómo mostrarlo. */
public record EventKindLabel(Long id, String code, String name, String description) {
}

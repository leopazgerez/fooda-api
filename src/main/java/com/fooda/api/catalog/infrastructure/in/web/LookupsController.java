package com.fooda.api.catalog.infrastructure.in.web;

import com.fooda.api.catalog.application.port.in.LookupChanges;
import com.fooda.api.catalog.application.port.in.LookupUseCase;
import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.shared.infrastructure.in.web.PatchBody;
import com.fooda.api.shared.infrastructure.in.web.Principals;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** {type}: stock-movement-types, sale-types, payment-methods, units. Sin alta ni baja: los códigos son de la lógica. */
@RestController
@RequestMapping("/api/lookups/{type}")
public class LookupsController {

    private final LookupUseCase lookups;

    public LookupsController(LookupUseCase lookups) {
        this.lookups = lookups;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CATALOG_READ')")
    public List<LookupItem> list(@PathVariable String type) {
        return lookups.list(type);
    }

    @GetMapping("/{code}")
    @PreAuthorize("hasAuthority('CATALOG_READ')")
    public LookupItem get(@PathVariable String type, @PathVariable String code) {
        return lookups.get(type, code);
    }

    @PatchMapping("/{code}")
    @PreAuthorize("hasAuthority('SETTINGS_WRITE')")
    public LookupItem update(@AuthenticationPrincipal Jwt jwt, @PathVariable String type, @PathVariable String code,
                             @RequestBody Map<String, Object> body) {
        var b = new PatchBody(body);
        return lookups.update(type, code, new LookupChanges(b.string("name"),
                b.required(b.integer("sortOrder"), "sortOrder"), b.required(b.bool("active"), "active"),
                b.required(b.id("version"), "version")), Principals.userId(jwt));
    }
}

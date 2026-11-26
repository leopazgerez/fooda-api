package com.fooda.api.e2e;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Endpoints and required authority, read from the running app instead of a hand-kept list. */
final class EndpointInventory {

    record Endpoint(String method, String pattern, String authority, boolean authenticatedOnly) {
        @Override public String toString() {
            return method + " " + pattern;
        }
    }

    private static final Pattern AUTHORITY = Pattern.compile("hasAuthority\\('([A-Z_]+)'\\)");

    private EndpointInventory() {}

    static List<Endpoint> from(RequestMappingHandlerMapping mapping) {
        List<Endpoint> out = new ArrayList<>();
        mapping.getHandlerMethods().forEach((info, handler) -> {
            String expr = expression(handler);
            Matcher m = expr == null ? null : AUTHORITY.matcher(expr);
            String authority = m != null && m.find() ? m.group(1) : null;
            boolean authOnly = expr != null && authority == null;
            patterns(info).stream().filter(p -> p.startsWith("/api/")).forEach(p ->
                    info.getMethodsCondition().getMethods().forEach(rm ->
                            out.add(new Endpoint(rm.name(), p, authority, authOnly))));
        });
        out.sort(java.util.Comparator.comparing(Endpoint::pattern).thenComparing(Endpoint::method));
        return out;
    }

    private static java.util.Set<String> patterns(RequestMappingInfo info) {
        return info.getPathPatternsCondition().getPatternValues();
    }

    private static String expression(HandlerMethod h) {
        Method method = h.getMethod();
        PreAuthorize pa = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
        if (pa == null) pa = AnnotatedElementUtils.findMergedAnnotation(h.getBeanType(), PreAuthorize.class);
        return pa == null ? null : pa.value();
    }

    static String concrete(Endpoint e) {
        return e.pattern().replace("{month}", "2026-01").replaceAll("\\{[^/}]+}", "999999");
    }

    static Object junkBody(Endpoint e) {
        return switch (e.method()) {
            case "POST", "PUT", "PATCH" -> java.util.Map.of();
            default -> null;
        };
    }
}

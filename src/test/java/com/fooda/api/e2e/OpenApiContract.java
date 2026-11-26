package com.fooda.api.e2e;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/** Validates 2xx responses against the springdoc spec served by the running app. */
final class OpenApiContract {

    /** Level adjustments; one entry per item with a comment saying why. Only requests are ignored: bodies are untyped Maps springdoc does not describe. operation.notAllowed stays an ERROR; path.missing cannot (it also ignores the undocumented /v3/api-docs the tests call), so an undocumented path is caught by the inventory-vs-OpenAPI test instead. */
    private static final Map<String, ValidationReport.Level> ADJUSTMENTS = Map.of(
            "validation.request", ValidationReport.Level.IGNORE,
            "validation.request.operation.notAllowed", ValidationReport.Level.ERROR);

    private static final Map<Integer, OpenApiContract> BY_PORT = new ConcurrentHashMap<>();
    private static final Set<String> COVERED = ConcurrentHashMap.newKeySet();
    private static final Set<String> METHODS = Set.of("get", "put", "post", "delete", "patch", "head", "options");

    private final OpenApiInteractionValidator validator;
    private final Set<String> operations = new TreeSet<>();

    private OpenApiContract(int port) {
        try {
            HttpResponse<String> res = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new IllegalStateException("/v3/api-docs -> " + res.statusCode());
            JsonNode doc = new ObjectMapper().readTree(res.body());
            JsonNode paths = doc.path("paths");
            paths.fieldNames().forEachRemaining(p -> paths.get(p).fieldNames().forEachRemaining(m -> {
                if (METHODS.contains(m)) operations.add(m.toUpperCase() + " " + p);
            }));
            LevelResolver.Builder levels = LevelResolver.create();
            ADJUSTMENTS.forEach(levels::withLevel);
            validator = OpenApiInteractionValidator.createForInlineApiSpecification(res.body())
                    .withLevelResolver(levels.build()).build();
        } catch (java.io.IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    static OpenApiContract forPort(int port) {
        return BY_PORT.computeIfAbsent(port, OpenApiContract::new);
    }

    Set<String> operations() {
        return operations;
    }

    /** Operations with at least one validated 2xx response, for the whole test JVM. */
    static Set<String> covered() {
        return COVERED;
    }

    /** When set, every validated 2xx is also added here: lets one class prove what it alone covered. */
    static volatile Set<String> recorder;

    /** synchronized: the validator has no documented thread-safety guarantee and tests call this from many threads. */
    synchronized void check(String method, String pathWithQuery, Api.Response r) {
        if (r.status() < 200 || r.status() >= 300) return;
        String path = pathWithQuery.contains("?") ? pathWithQuery.substring(0, pathWithQuery.indexOf('?')) : pathWithQuery;
        SimpleResponse.Builder b = SimpleResponse.Builder.status(r.status());
        if (!r.raw().isBlank()) b.withContentType(r.contentType()).withBody(r.raw());
        ValidationReport report = validator.validateResponse(path, Request.Method.valueOf(method), b.build());
        if (report.hasErrors()) {
            throw new AssertionError("Contract violation for " + method + " " + pathWithQuery + ":\n"
                    + report.getMessages().stream().map(m -> m.getMessage()).reduce("", (a, c) -> a + "\n" + c));
        }
        resolve(operations, method, path).ifPresent(op -> {
            COVERED.add(op);
            Set<String> rec = recorder;
            if (rec != null) rec.add(op);
        });
    }

    /** The single operation a request resolves to: exact literal match, else the template with most literal segments. */
    static java.util.Optional<String> resolve(Set<String> operations, String method, String path) {
        String prefix = method.toUpperCase() + " ";
        String[] segs = path.split("/");
        String best = null;
        int bestLiterals = -1;
        for (String op : operations) {
            if (!op.startsWith(prefix)) continue;
            String[] tpl = op.substring(prefix.length()).split("/");
            if (tpl.length != segs.length) continue;
            int literals = 0;
            boolean ok = true;
            for (int i = 0; i < tpl.length && ok; i++) {
                if (tpl[i].startsWith("{") && tpl[i].endsWith("}")) ok = !segs[i].isEmpty();
                else if (tpl[i].equals(segs[i])) literals++;
                else ok = false;
            }
            if (ok && literals > bestLiterals) {
                best = op;
                bestLiterals = literals;
            }
        }
        return java.util.Optional.ofNullable(best);
    }
}

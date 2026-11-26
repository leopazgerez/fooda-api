package com.fooda.api.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContractSmokeE2eTest extends E2eTest {

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
    org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping mapping;

    @Test
    void apiDocsAreServedAndListEveryControllerEndpoint() {
        assertThat(OpenApiContract.forPort(port).operations())
                .isNotEmpty()
                .contains("GET /api/finance/monthly", "POST /api/sales");
    }

    @Test
    void adminGetPacksIsValidAgainstTheContract() {
        assertThat(admin.get("/api/packs").status()).isEqualTo(200);
        assertThat(OpenApiContract.covered()).contains("GET /api/packs");
    }

    @Test
    void contractViolationFailsTheTest() throws Exception {
        Api.Response bad = new Api.Response(200, new ObjectMapper().readTree("{\"nope\":1}"), "{\"nope\":1}");
        assertThatThrownBy(() -> OpenApiContract.forPort(port).check("GET", "/api/packs", bad))
                .isInstanceOf(AssertionError.class);
    }

    @Test
    void loginGivesWorkingTokens() {
        assertThat(user.get("/api/me").status()).isEqualTo(200);
        assertThat(anonymous.get("/api/me").status()).isEqualTo(401);
    }

    @Test
    void literalPathResolvesOnlyToItsOwnOperation() {
        var ops = OpenApiContract.forPort(port).operations();
        assertThat(OpenApiContract.resolve(ops, "GET", "/api/customers/follow-ups"))
                .contains("GET /api/customers/follow-ups");
        assertThat(OpenApiContract.resolve(ops, "GET", "/api/customers/7")).contains("GET /api/customers/{id}");
        assertThat(OpenApiContract.resolve(ops, "GET", "/api/nope/1")).isEmpty();
    }

    @Test
    void violationIsAboutTheSchemaNotAnAccident() throws Exception {
        Api.Response bad = new Api.Response(200, new ObjectMapper().readTree("{\"nope\":1}"), "{\"nope\":1}");
        assertThatThrownBy(() -> OpenApiContract.forPort(port).check("GET", "/api/packs", bad))
                .hasMessageContaining("Contract violation for GET /api/packs")
                .hasMessageContaining("does not match any allowed primitive type");
    }

    @Test
    void documentedStatusIsTheOneTheApiReturns() {
        var doc = anonymous.get("/v3/api-docs").json().path("paths");
        assertThat(doc.path("/api/packs").path("post").path("responses").has("201")).isTrue();
        assertThat(doc.path("/api/packs/{id}").path("delete").path("responses").has("204")).isTrue();
        assertThat(doc.path("/api/packs").path("get").path("responses").has("200")).isTrue();
    }

    @Test
    void anUndocumentedSuccessStatusFailsTheContract() throws Exception {
        // GET /api/packs documents 200 only: a 201 (e.g. a ResponseEntity mis-documented) must not pass silently
        Api.Response created = new Api.Response(201, new ObjectMapper().readTree("{}"), "{}");
        assertThatThrownBy(() -> OpenApiContract.forPort(port).check("GET", "/api/packs", created))
                .isInstanceOf(AssertionError.class).hasMessageContaining("not defined");
    }

    /** springdoc names schemas by simple class name and silently merges two types sharing one. */
    @Test
    void noTwoResponseTypesShareASchemaName() {
        java.util.Map<String, Class<?>> seen = new java.util.HashMap<>();
        java.util.Set<java.lang.reflect.Type> visited = new java.util.HashSet<>();
        java.util.List<String> clashes = new java.util.ArrayList<>();
        mapping.getHandlerMethods().values().forEach(h ->
                collect(h.getMethod().getGenericReturnType(), seen, visited, clashes));
        assertThat(seen).isNotEmpty();
        assertThat(clashes).as("distinct classes published under one schema name").isEmpty();
    }

    private static void collect(java.lang.reflect.Type t, java.util.Map<String, Class<?>> seen,
                                java.util.Set<java.lang.reflect.Type> visited, java.util.List<String> clashes) {
        if (!visited.add(t)) return;
        if (t instanceof java.lang.reflect.ParameterizedType p) {
            collect(p.getRawType(), seen, visited, clashes);
            for (var a : p.getActualTypeArguments()) collect(a, seen, visited, clashes);
            return;
        }
        if (!(t instanceof Class<?> c) || !c.getName().startsWith("com.fooda.api.")) return;
        var schema = c.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
        String name = schema != null && !schema.name().isEmpty() ? schema.name() : c.getSimpleName();
        Class<?> prev = seen.putIfAbsent(name, c);
        if (prev != null && prev != c) clashes.add(name + ": " + prev.getName() + " vs " + c.getName());
        if (c.isRecord()) {
            for (var rc : c.getRecordComponents()) collect(rc.getGenericType(), seen, visited, clashes);
        }
    }
}

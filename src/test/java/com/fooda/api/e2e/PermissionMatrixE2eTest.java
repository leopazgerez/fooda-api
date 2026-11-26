package com.fooda.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.fooda.api.e2e.EndpointInventory.Endpoint;

/**
 * One dynamic test per endpoint (named "METHOD pattern") so Surefire lists all of them while the
 * sessions are seeded once per factory instead of once per endpoint.
 */
class PermissionMatrixE2eTest extends E2eTest {

    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping;

    private List<Endpoint> inventory() {
        return EndpointInventory.from(mapping);
    }

    private Api.Response call(Api who, Endpoint e) {
        return who.call(e.method(), EndpointInventory.concrete(e), EndpointInventory.junkBody(e));
    }

    private Stream<DynamicTest> cases(Stream<Endpoint> endpoints, BiConsumer<Endpoint, Api.Response> check, Api who) {
        return endpoints.map(e -> DynamicTest.dynamicTest(e.toString(), () -> check.accept(e, call(who, e))));
    }

    private static void assertError(Api.Response r, int status) {
        assertThat(r.status()).isEqualTo(status);
        assertThat(r.json()).as(r.raw()).isNotNull();
        assertThat(r.json().path("status").asInt()).isEqualTo(status);
        assertThat(r.json().path("message").asText()).isNotBlank();
    }

    @Test
    void inventoryMatchesTheOpenApiDocument() {
        Set<String> fromApp = new TreeSet<>();
        inventory().forEach(e -> fromApp.add(e.toString()));
        Set<String> documented = new TreeSet<>(OpenApiContract.forPort(port).operations());
        Set<String> onlyApp = new TreeSet<>(fromApp);
        onlyApp.removeAll(documented);
        Set<String> onlyDoc = new TreeSet<>(documented);
        onlyDoc.removeAll(fromApp);
        assertThat(onlyApp).as("in app but not in OpenAPI").isEmpty();
        assertThat(onlyDoc).as("in OpenAPI but not in app").isEmpty();
        assertThat(fromApp).hasSizeGreaterThan(90);
    }

    @TestFactory
    Stream<DynamicTest> anonymousGets401() {
        return cases(inventory().stream().filter(e -> !e.pattern().startsWith("/api/auth/")),
                (e, r) -> assertError(r, 401), anonymous);
    }

    @TestFactory
    Stream<DynamicTest> userWithoutPermissionGets403() {
        return cases(inventory().stream().filter(e -> e.authority() != null),
                (e, r) -> assertError(r, 403), user);
    }

    @TestFactory
    Stream<DynamicTest> adminIsNeverRejectedNorCrashes() {
        return cases(inventory().stream().filter(e -> e.authority() != null),
                (e, r) -> assertThat(r.status()).as(r.raw())
                        .isNotIn(401, 403).isLessThan(500), admin);
    }

    @Test
    void publicEndpointsDoNotAsk401() {
        assertThat(anonymous.post("/api/auth/register", java.util.Map.of()).status()).isEqualTo(400);
        assertThat(anonymous.get("/v3/api-docs").status()).isEqualTo(200);
    }
}

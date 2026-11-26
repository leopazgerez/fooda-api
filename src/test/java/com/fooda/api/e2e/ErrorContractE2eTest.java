package com.fooda.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.fooda.api.e2e.EndpointInventory.Endpoint;

/**
 * Error exhaustiveness as ADMIN: unknown ids, malformed bodies and the business rules that answer 4xx.
 * Dynamic tests share one seeded database per factory (like PermissionMatrixE2eTest).
 */
class ErrorContractE2eTest extends E2eTest {

    /** Endpoints with a numeric id variable that do not answer 404 for an unknown id, with the reason (none today). */
    static final Map<String, String> NOT_404 = Map.of();

    /** Writes that read no JSON body, so a malformed one is not a 400. */
    static final Map<String, String> NO_BODY = Map.of(
            "POST /api/productions/{id}/reopen", "takes no request body: nothing to parse");

    /** Bodies that get past the handler's own validation so the lookup of the unknown id is what answers. */
    private static final Map<String, Object> VALID_BODY = Map.of(
            "POST /api/packs/{id}/versions", Map.of("menus", List.of(1, 2, 3, 4, 5).stream()
                    .map(i -> Map.of("number", i, "dishId", 1)).toList()),
            "PATCH /api/productions/{id}/leftovers", Map.of("leftovers", Map.of()),
            "POST /api/purchases/{id}/buy", Map.of("lines", List.of(Map.of("supplyId", 1, "quantity", 1,
                    "packagePrice", 1))));

    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping;

    private List<Endpoint> inventory() {
        return EndpointInventory.from(mapping);
    }

    private static boolean hasNumericId(Endpoint e) {
        return e.pattern().matches(".*\\{[a-zA-Z]*[iI]d}.*");
    }

    private static void assertError(Api.Response r, int status, Object what) {
        assertThat(r.status()).as("%s %s", what, r.raw()).isEqualTo(status);
        assertThat(r.json()).as("%s %s", what, r.raw()).isNotNull();
        assertThat(r.json().path("status").asInt()).isEqualTo(status);
        assertThat(r.json().path("message").asText()).isNotBlank();
    }

    @TestFactory
    Stream<DynamicTest> unknownIdIs404WithSpanishMessage() {
        return inventory().stream().filter(ErrorContractE2eTest::hasNumericId)
                .filter(e -> !NOT_404.containsKey(e.toString()))
                .map(e -> DynamicTest.dynamicTest(e.toString(), () -> {
                    Object body = VALID_BODY.getOrDefault(e.toString(), EndpointInventory.junkBody(e));
                    Api.Response r = admin.call(e.method(), EndpointInventory.concrete(e), body);
                    assertError(r, 404, e);
                    assertThat(r.json().path("message").asText()).doesNotContain("Not Found", "No static resource");
                }));
    }

    private Stream<DynamicTest> writes(String body, boolean exactly400) {
        return inventory().stream().filter(e -> Set.of("POST", "PUT", "PATCH").contains(e.method()))
                .filter(e -> !exactly400 || !NO_BODY.containsKey(e.toString()))
                .map(e -> DynamicTest.dynamicTest(e.toString(), () -> {
                    Api.Response r = admin.call(e.method(), EndpointInventory.concrete(e), body);
                    if (exactly400) {
                        assertError(r, 400, e);
                    } else {
                        assertThat(r.status()).as("%s %s", e, r.raw()).isBetween(400, 499);
                        assertError(r, r.status(), e);
                    }
                }));
    }

    @TestFactory
    Stream<DynamicTest> malformedJsonIs400() {
        return writes("{", true);
    }

    @TestFactory
    Stream<DynamicTest> wrongJsonTypeIs4xx() {
        return writes("[]", false);
    }

    // ---- business rules -------------------------------------------------------------------------------------

    record Req(String method, String path, Object body) {}

    record Case(String name, Function<Api, Req> prepare, int status, String field, String message) {
        @Override public String toString() {
            return name;
        }
    }

    private static Req req(String method, String path, Object body) {
        return new Req(method, path, body);
    }

    static long create(Api api, String path, Object body) {
        Api.Response r = api.post(path, body);
        assertThat(r.status()).as(path + " " + r.raw()).isEqualTo(201);
        return r.json().get("id").asLong();
    }

    static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** Catalog the cases need, all created through the API. */
    record Catalog(long supplier, long flour, long dish, long pack) {}

    /** Only one supply may be the tray packaging, and the factories share one database. */
    private static long trayId(Api a) {
        for (var s : a.get("/api/supplies?size=200").json().get("items")) {
            if ("tray".equals(s.path("packagingType").asText())) return s.get("id").asLong();
        }
        return 0;
    }

    static Catalog catalog(Api a) {
        String n = unique();
        long supplier = create(a, "/api/suppliers", Map.of("name", "Prov " + n));
        long flour = create(a, "/api/supplies", Map.of("name", "Harina " + n, "unit", "g", "supplierId", supplier,
                "content", 1000, "packagePrice", 9500));
        long tray = trayId(a) != 0 ? trayId(a) : create(a, "/api/supplies", Map.of("name", "Bandeja " + n, "unit", "u",
                "supplierId", supplier, "content", 50, "packagePrice", 5000, "packagingType", "tray"));
        long dish = create(a, "/api/dishes", Map.of("name", "Plato " + n, "recipe", List.of(
                Map.of("supplyId", flour, "quantity", 200, "unit", "g"),
                Map.of("supplyId", tray, "quantity", 1, "unit", "u"))));
        long pack = create(a, "/api/packs", Map.of("name", "Pack " + n));
        return new Catalog(supplier, flour, dish, pack);
    }

    static List<Map<String, Object>> menus(long dish, int count) {
        return java.util.stream.IntStream.rangeClosed(1, count)
                .mapToObj(i -> Map.<String, Object>of("number", i, "dishId", dish)).toList();
    }

    /** A pack with a version, a branch and a closed production holding 3 packs in the branch. */
    record Stocked(Catalog catalog, long branch, long production) {}

    private static Stocked stocked(Api a) {
        return stocked(a, 8, 3);
    }

    static Stocked stocked(Api a, int actual, int toBranch) {
        Catalog c = catalog(a);
        assertThat(a.post("/api/packs/" + c.pack() + "/versions", Map.of("menus", menus(c.dish(), 5))).status())
                .isEqualTo(201);
        long branch = create(a, "/api/branches", Map.of("name", "JVG " + unique(), "capacity", 100));
        long production = create(a, "/api/productions", Map.of("lines", List.of(Map.of("packId", c.pack(), "planned", Math.max(10, actual)))));
        Api.Response close = a.post("/api/productions/" + production + "/close", Map.of(
                "lines", List.of(Map.of("packId", c.pack(), "actual", actual)),
                "distribution", List.of(Map.of("branchId", branch, "packId", c.pack(), "quantity", toBranch))));
        assertThat(close.status()).as(close.raw()).isEqualTo(200);
        return new Stocked(c, branch, production);
    }

    private static Map<String, Object> saleBody(Stocked s, Long customer, String method, String date) {
        Map<String, Object> m = new java.util.HashMap<>(Map.of("branchId", s.branch(), "type", "retail",
                "method", method, "lines", List.of(Map.of("productionId", s.production(),
                        "packId", s.catalog().pack(), "quantity", 1))));
        if (customer != null) m.put("customerId", customer);
        if (date != null) m.put("date", date);
        return m;
    }

    private static void close(Api a, String month) {
        assertThat(a.post("/api/finance/month-closes", Map.of("month", month)).status()).isEqualTo(201);
    }

    private static final Map<String, Object> EXPENSE = Map.of("type", "personal", "detail", "Regalo", "amount", 1000);

    private static Map<String, Object> expenseOn(String date) {
        Map<String, Object> m = new java.util.HashMap<>(EXPENSE);
        m.put("date", date);
        return m;
    }

    // The DB is shared by every dynamic test of a factory, so the month closes use months far in the past
    // (1999-xx) that no other test touches, one distinct month per case.
    private static List<Case> businessCases() {
        return List.of(
                new Case("catalog: reserve fund without name", a -> req("POST", "/api/reserve-funds", Map.of("percentage", 10)),
                        400, "name", "Completá nombre"),
                new Case("catalog: pack version with 4 menus", a -> {
                    Catalog c = catalog(a);
                    return req("POST", "/api/packs/" + c.pack() + "/versions", Map.of("menus", menus(c.dish(), 4)));
                }, 400, "menus", "Un pack lleva exactamente 5 menús"),
                new Case("catalog: branch shipping without value", a ->
                        req("POST", "/api/branches", Map.of("name", "X", "capacity", 1, "shipping", Map.of())),
                        400, "shipping", "Completá el tipo y el valor del envío"),
                new Case("catalog: supply without supplier", a -> req("POST", "/api/supplies", Map.of("name", "X")),
                        400, "supplierId", "Elegí un proveedor"),
                new Case("catalog: second supply marked as the same packaging", a -> {
                    Catalog c = catalog(a);
                    return req("POST", "/api/supplies", Map.of("name", "Otra bandeja " + unique(), "unit", "u",
                            "supplierId", c.supplier(), "content", 50, "packagePrice", 5000, "packagingType", "tray"));
                }, 409, "packagingType", "Ya hay un insumo marcado como ese envase"),
                new Case("catalog: supplier with supplies cannot be deleted", a ->
                        req("DELETE", "/api/suppliers/" + catalog(a).supplier(), null),
                        409, null, "El proveedor tiene insumos cargados"),
                new Case("catalog: kitchen branch cannot be deleted", a -> {
                    for (var b : a.get("/api/branches?size=200").json().get("items")) {
                        if (b.path("kitchen").asBoolean()) return req("DELETE", "/api/branches/" + b.get("id").asLong(), null);
                    }
                    throw new IllegalStateException("no kitchen branch seeded");
                }, 409, null, "No se puede borrar la sede cocina"),
                new Case("catalog: unknown reserve fund", a -> req("GET", "/api/reserve-funds/999999", null),
                        404, null, "Reserva no encontrada"),
                new Case("stock: transfer with origin equal to destination", a -> {
                    long b = create(a, "/api/branches", Map.of("name", "B " + unique(), "capacity", 10));
                    return req("POST", "/api/transfers", Map.of("originBranchId", b, "destinationBranchId", b));
                }, 400, "destinationBranchId", "Origen y destino deben ser distintos"),
                new Case("stock: transfer without lines", a -> {
                    long b1 = create(a, "/api/branches", Map.of("name", "B1 " + unique(), "capacity", 10));
                    long b2 = create(a, "/api/branches", Map.of("name", "B2 " + unique(), "capacity", 10));
                    return req("POST", "/api/transfers", Map.of("originBranchId", b1, "destinationBranchId", b2));
                }, 400, "lines", "Agregá al menos un pack"),
                new Case("sales: future date", a -> req("POST", "/api/sales",
                        saleBody(stocked(a), null, "cash", "2099-01-01")), 400, "date", "La fecha no puede ser futura"),
                new Case("sales: invalid payment method", a -> req("POST", "/api/sales",
                        saleBody(stocked(a), null, "bitcoin", null)), 400, "method", "Medio de pago inválido"),
                new Case("sales: customer with sales cannot be deleted", a -> {
                    Stocked s = stocked(a);
                    long customer = create(a, "/api/customers", Map.of("firstName", "Ana", "lastName", "Gómez"));
                    create(a, "/api/sales", saleBody(s, customer, "cash", null));
                    return req("DELETE", "/api/customers/" + customer, null);
                }, 409, null, "El cliente tiene ventas; no se puede borrar"),
                new Case("sales: expense with an invalid date", a ->
                        req("POST", "/api/expenses", expenseOn("no-es-fecha")), 400, "date", "Fecha inválida"),
                new Case("finance: close with an invalid month", a ->
                        req("POST", "/api/finance/month-closes", Map.of("month", "2026-13")),
                        400, "month", "Indicá el mes (AAAA-MM)"),
                new Case("finance: close the same month twice", a -> {
                    close(a, "1999-06");
                    return req("POST", "/api/finance/month-closes", Map.of("month", "1999-06"));
                }, 409, "month", "Ese mes ya está cerrado"),
                new Case("finance: reopen a month that is not closed", a ->
                        req("DELETE", "/api/finance/month-closes/1999-01", null), 404, null, "Ese mes no está cerrado"),
                new Case("finance: expense in a closed month", a -> {
                    close(a, "1999-03");
                    return req("POST", "/api/expenses", expenseOn("1999-03-10"));
                }, 409, "date", "Ese mes está cerrado"),
                new Case("finance: analysis grouped by year", a -> req("GET", "/api/analysis/packs?groupBy=year", null),
                        400, "groupBy", "Agrupá por month o week"));
    }

    @TestFactory
    Stream<DynamicTest> businessRuleErrors() {
        return businessCases().stream().map(c -> DynamicTest.dynamicTest(c.name(), () -> {
            Req q = c.prepare().apply(admin);
            Api.Response r = admin.call(q.method(), q.path(), q.body());
            assertError(r, c.status(), c);
            assertThat(r.json().path("message").asText()).isEqualTo(c.message());
            if (c.field() == null) {
                assertThat(r.json().has("field")).as(r.raw()).isFalse();
            } else {
                assertThat(r.json().path("field").asText()).isEqualTo(c.field());
            }
        }));
    }
}

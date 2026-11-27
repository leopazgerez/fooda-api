package com.fooda.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fooda.api.e2e.ErrorContractE2eTest.Catalog;

/**
 * One business journey over real HTTP. Every 2xx is validated against the OpenAPI document, and the class
 * fails unless the journey ALONE hit every documented operation (not what other classes covered).
 */
class FoodaJourneyE2eTest extends E2eTest {

    /** Operations the journey cannot reach with a 2xx, each with the reason (none today). */
    static final Map<String, String> NOT_COVERABLE = Map.of();

    private static final Set<String> JOURNEY = ConcurrentHashMap.newKeySet();
    private static Set<String> documented;
    private static volatile boolean journeyCompleted;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeAll
    static void record() {
        assertThat(OpenApiContract.recorder).as("another class leaked the coverage recorder").isNull();
        journeyCompleted = false;
        OpenApiContract.recorder = JOURNEY;
    }

    @AfterAll
    static void everyOperationWasCovered() {
        OpenApiContract.recorder = null;
        // an early failure already explains itself; a coverage report on top of it would only add noise
        org.junit.jupiter.api.Assumptions.assumeTrue(journeyCompleted, "journey did not complete: coverage not checked");
        assertThat(documented).as("the journey ran").isNotNull();
        Set<String> missing = new TreeSet<>(documented);
        missing.removeAll(JOURNEY);
        missing.removeAll(NOT_COVERABLE.keySet());
        assertThat(missing).as("documented operations the journey did not hit with a validated 2xx").isEmpty();
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static JsonNode ok(Api.Response r, int status) {
        assertThat(r.status()).as(r.raw()).isEqualTo(status);
        return r.json();
    }

    private static long id(Api.Response r) {
        return ok(r, 201).get("id").asLong();
    }

    private static String unique() {
        return ErrorContractE2eTest.unique();
    }

    private static String today() {
        return LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")).toString();
    }

    private int qty(Long branch, long pack) {
        int sum = 0;
        for (JsonNode r : ok(admin.get("/api/stock?packId=" + pack + (branch == null ? "" : "&branchId=" + branch)), 200).get("rows")) {
            sum += r.get("quantity").asInt();
        }
        return sum;
    }

    private static BigDecimal dec(JsonNode n, String field) {
        return new BigDecimal(n.get(field).asText());
    }

    private JsonNode monthRow(String month) {
        for (JsonNode m : ok(admin.get("/api/finance/monthly"), 200)) {
            if (month.equals(m.get("month").asText())) return m;
        }
        throw new AssertionError("no monthly row for " + month);
    }

    @Test
    void fullBusinessJourney() {
        documented = OpenApiContract.forPort(port).operations();
        identity();
        Ids ids = catalog();
        production(ids);
        stock(ids);
        sales(ids);
        finance(ids);
        cleanup();
        journeyCompleted = true;
    }

    /** State shared between blocks. */
    private static final class Ids {
        Catalog c;
        long kitchen;
        long branch;
        long production;
        BigDecimal retailTotal;
    }

    // ---- 1. identity ----------------------------------------------------------------------------------------

    private void identity() {
        assertThat(ok(admin.get("/api/me"), 200).get("role").asText()).isEqualTo("ADMIN");
        assertThat(ok(admin.patch("/api/me", Map.of("fullName", "Admin Journey")), 200).get("fullName").asText())
                .isEqualTo("Admin Journey");

        JsonNode session = ok(admin.put("/api/me/password",
                Map.of("currentPassword", PASSWORD, "newPassword", "otra-clave-456")), 200);
        admin.bearer(session.get("accessToken").asText());

        // register -> verify -> login -> refresh -> logout
        Api guest = new Api(port);
        String email = "journey-" + unique() + "@test.com";
        ok(guest.post("/api/auth/register", Map.of("email", email, "password", "clave-inicial-1", "fullName", "Invitado")), 201);
        ok(guest.post("/api/auth/resend-verification", Map.of("email", email)), 204);
        ok(guest.post("/api/auth/verify-email", Map.of("token", mail.tokenFor(email))), 204);
        JsonNode s1 = ok(guest.post("/api/auth/login", Map.of("email", email, "password", "clave-inicial-1")), 200);
        JsonNode s2 = ok(guest.post("/api/auth/refresh", Map.of("refreshToken", s1.get("refreshToken").asText())), 200);
        guest.bearer(s2.get("accessToken").asText()); // logout is the one auth call that needs the access token
        ok(guest.post("/api/auth/logout", Map.of("refreshToken", s2.get("refreshToken").asText())), 204);

        // forgot -> reset -> login with the new password
        ok(guest.post("/api/auth/forgot-password", Map.of("email", email)), 204);
        ok(guest.post("/api/auth/reset-password", Map.of("token", mail.tokenFor(email), "newPassword", "clave-nueva-2")), 204);
        ok(guest.post("/api/auth/login", Map.of("email", email, "password", "clave-nueva-2")), 200);

        // users CRUD
        long created = id(admin.post("/api/users", Map.of("email", "alta-" + unique() + "@test.com",
                "fullName", "Alta", "role", "USER", "password", "clave-alta-123")));
        assertThat(ok(admin.get("/api/users?page=0&size=20"), 200).get("items").size()).isPositive();
        ok(admin.get("/api/users/" + created), 200);
        assertThat(ok(admin.patch("/api/users/" + created, Map.of("fullName", "Alta 2", "active", false)), 200)
                .get("active").asBoolean()).isFalse();
    }

    // ---- 2. catalog -----------------------------------------------------------------------------------------

    private Ids catalog() {
        Ids ids = new Ids();
        ids.c = ErrorContractE2eTest.catalog(admin);
        long supply = ids.c.flour();

        ok(admin.get("/api/suppliers"), 200);
        JsonNode sup = ok(admin.get("/api/suppliers/" + ids.c.supplier()), 200);
        ok(admin.patch("/api/suppliers/" + ids.c.supplier(), Map.of("name", "Prov Renombrado", "version", sup.get("version").asLong())), 200);
        ok(admin.get("/api/supplies"), 200);
        JsonNode sp = ok(admin.get("/api/supplies/" + supply), 200);
        ok(admin.patch("/api/supplies/" + supply, Map.of("name", "Harina 000", "version", sp.get("version").asLong())), 200);
        long price = id(admin.post("/api/supplies/" + supply + "/prices", Map.of("packagePrice", 10000, "date", "2020-01-01")));
        assertThat(ok(admin.get("/api/supplies/" + supply + "/prices"), 200).size()).isGreaterThanOrEqualTo(2);
        ok(admin.delete("/api/supplies/" + supply + "/prices/" + price), 204);

        ok(admin.get("/api/dishes"), 200);
        JsonNode dish = ok(admin.get("/api/dishes/" + ids.c.dish()), 200);
        ok(admin.patch("/api/dishes/" + ids.c.dish(), Map.of("name", "Plato Renombrado", "version", dish.get("version").asLong())), 200);

        id(admin.post("/api/packs/" + ids.c.pack() + "/versions", Map.of("menus", ErrorContractE2eTest.menus(ids.c.dish(), 5))));
        id(admin.post("/api/packs/" + ids.c.pack() + "/versions", Map.of("menus", ErrorContractE2eTest.menus(ids.c.dish(), 5))));
        assertThat(ok(admin.get("/api/packs/" + ids.c.pack() + "/versions"), 200).size()).isEqualTo(2);
        ok(admin.get("/api/packs"), 200);
        JsonNode pack = ok(admin.get("/api/packs/" + ids.c.pack()), 200);
        ok(admin.patch("/api/packs/" + ids.c.pack(), Map.of("name", "Pack Renombrado", "version", pack.get("version").asLong())), 200);

        for (JsonNode b : ok(admin.get("/api/branches?size=200"), 200).get("items")) {
            if (b.path("kitchen").asBoolean()) ids.kitchen = b.get("id").asLong();
        }
        ids.branch = id(admin.post("/api/branches", Map.of("name", "Sede " + unique(), "capacity", 100,
                "shipping", Map.of("type", "amount", "value", 500))));
        JsonNode br = ok(admin.get("/api/branches/" + ids.branch), 200);
        ok(admin.patch("/api/branches/" + ids.branch, Map.of("capacity", 120, "version", br.get("version").asLong())), 200);
        long fund = id(admin.post("/api/reserve-funds", Map.of("name", "Fondo " + unique(), "percentage", 10)));
        ok(admin.get("/api/reserve-funds"), 200);
        JsonNode f = ok(admin.get("/api/reserve-funds/" + fund), 200);
        ok(admin.patch("/api/reserve-funds/" + fund, Map.of("percentage", 12, "version", f.get("version").asLong())), 200);
        ok(admin.delete("/api/reserve-funds/" + fund), 204);

        JsonNode s = ok(admin.get("/api/settings"), 200);
        Map<String, Object> put = new HashMap<>();
        for (String k : List.of("packPrice", "oilMlPerPack", "oilSupplyId", "traysPerPack", "stickersPerPack",
                "referenceOverhead", "regularMonths", "recontactDays", "priceRiseAlert", "saleReasons", "expenseTypes", "version")) {
            put.put(k, MAPPER.convertValue(s.get(k), Object.class));
        }
        ok(admin.put("/api/settings", put), 200);
        return ids;
    }

    // ---- 3. production --------------------------------------------------------------------------------------

    private void production(Ids ids) {
        long supply = ids.c.flour();
        ids.production = id(admin.post("/api/productions",
                Map.of("lines", List.of(Map.of("packId", ids.c.pack(), "planned", 10)))));
        ok(admin.get("/api/productions"), 200);
        ok(admin.get("/api/productions/" + ids.production), 200);
        ok(admin.get("/api/productions/" + ids.production + "/shopping-list"), 200);
        ok(admin.get("/api/productions/" + ids.production + "/recipe-book"), 200);

        // buy the pending purchase generated by the plan
        JsonNode pending = ok(admin.get("/api/purchases?productionId=" + ids.production), 200).get("items");
        assertThat(pending.size()).isPositive();
        JsonNode p = pending.get(0);
        List<Map<String, Object>> lines = new ArrayList<>();
        for (JsonNode l : p.get("lines")) {
            lines.add(Map.of("supplyId", l.get("supplyId").asLong(), "quantity", 5, "packagePrice", 9000));
        }
        ok(admin.get("/api/purchases/" + p.get("id").asLong()), 200);
        ok(admin.post("/api/purchases/" + p.get("id").asLong() + "/buy", Map.of("lines", lines)), 200);

        // loose purchase, then annul it
        long loose = ok(admin.post("/api/purchases", Map.of("supplierId", ids.c.supplier(), "lines",
                List.of(Map.of("supplyId", supply, "quantity", 2, "packagePrice", 9500)))), 201).get("purchase").get("id").asLong();
        ok(admin.delete("/api/purchases/" + loose), 204);

        // leftovers, packaging
        JsonNode prod = ok(admin.get("/api/productions/" + ids.production), 200);
        ok(admin.patch("/api/productions/" + ids.production + "/leftovers",
                Map.of("leftovers", Map.of(String.valueOf(supply), 100), "version", prod.get("version").asLong())), 200);
        ok(admin.get("/api/packaging"), 200);

        // close with distribution, reopen, close again
        Map<String, Object> close = Map.of(
                "lines", List.of(Map.of("packId", ids.c.pack(), "actual", 8)),
                "distribution", List.of(Map.of("branchId", ids.branch, "packId", ids.c.pack(), "quantity", 4)));
        long pack = ids.c.pack();
        ok(admin.post("/api/productions/" + ids.production + "/close", close), 200);
        // 8 made, 4 distributed: the branch has 4 and the kitchen keeps the other 4
        assertThat(qty(ids.branch, pack)).isEqualTo(4);
        assertThat(qty(ids.kitchen, pack)).isEqualTo(4);
        ok(admin.post("/api/productions/" + ids.production + "/reopen", null), 200);
        assertThat(qty(null, pack)).as("reopen reverts the lot's stock").isZero();
        ok(admin.post("/api/productions/" + ids.production + "/close", close), 200);
        assertThat(qty(ids.branch, pack)).isEqualTo(4);
        assertThat(qty(ids.kitchen, pack)).isEqualTo(4);

        // annul a planned production
        long planned = id(admin.post("/api/productions", Map.of("lines", List.of(Map.of("packId", ids.c.pack(), "planned", 2)))));
        ok(admin.delete("/api/productions/" + planned), 204);
    }

    // ---- 4. stock -------------------------------------------------------------------------------------------

    private void stock(Ids ids) {
        assertThat(ok(admin.get("/api/stock"), 200).get("rows").size()).isPositive();
        long transfer = id(admin.post("/api/transfers", Map.of("originBranchId", ids.branch, "destinationBranchId", ids.kitchen,
                "lines", List.of(Map.of("productionId", ids.production, "packId", ids.c.pack(), "quantity", 1)))));
        ok(admin.get("/api/transfers"), 200);
        assertThat(qty(ids.branch, ids.c.pack())).isEqualTo(3);
        assertThat(qty(ids.kitchen, ids.c.pack())).isEqualTo(5);
        ok(admin.delete("/api/transfers/" + transfer), 204);
        assertThat(qty(ids.branch, ids.c.pack())).isEqualTo(4);
        assertThat(qty(ids.kitchen, ids.c.pack())).isEqualTo(4);
        long adj = id(admin.post("/api/stock-adjustments", Map.of("branchId", ids.branch, "packId", ids.c.pack(),
                "productionId", ids.production, "quantity", 1, "reason", "Conteo")));
        assertThat(qty(ids.branch, ids.c.pack())).isEqualTo(5);
        ok(admin.delete("/api/stock-adjustments/" + adj), 204);
        assertThat(qty(ids.branch, ids.c.pack())).isEqualTo(4);
    }

    // ---- 5. sales -------------------------------------------------------------------------------------------

    private void sales(Ids ids) {
        long customer = id(admin.post("/api/customers", Map.of("firstName", "Ana", "lastName", "Gomez", "phone", "1155")));
        ok(admin.get("/api/customers"), 200);
        JsonNode c = ok(admin.get("/api/customers/" + customer), 200);
        ok(admin.patch("/api/customers/" + customer, Map.of("phone", "1166", "version", c.get("version").asLong())), 200);
        ok(admin.get("/api/customers/follow-ups"), 200);

        Map<String, Object> line = Map.of("productionId", ids.production, "packId", ids.c.pack(), "quantity", 1);
        long retail = id(admin.post("/api/sales", Map.of("branchId", ids.branch, "customerId", customer, "type", "retail",
                "method", "cash", "lines", List.of(line))));
        long pack = ids.c.pack();
        BigDecimal salePrice = dec(ok(admin.get("/api/packs/" + pack), 200), "salePrice");
        JsonNode sale = ok(admin.get("/api/sales/" + retail), 200);
        BigDecimal expectedTotal = salePrice.subtract(dec(sale, "discount")).add(dec(sale, "shipping"));
        assertThat(dec(sale, "total")).isEqualByComparingTo(expectedTotal);
        assertThat(sale.get("packs").asInt()).isEqualTo(1);
        assertThat(sale.get("payments").size()).isEqualTo(1);
        assertThat(dec(sale.get("payments").get(0), "amount")).isEqualByComparingTo(expectedTotal);
        ids.retailTotal = dec(sale, "total");
        assertThat(qty(ids.branch, pack)).isEqualTo(3);
        assertThat(ok(admin.get("/api/productions/" + ids.production), 200).get("sold").asInt()).isEqualTo(1);

        String month = today().substring(0, 7);
        BigDecimal cashBefore = dec(monthRow(month), "cashResult");
        long paid = id(admin.post("/api/sales", Map.of("branchId", ids.branch, "type", "paid_with_packs",
                "method", "cash", "notes", "Canje", "lines", List.of(line))));
        ok(admin.get("/api/sales"), 200);
        assertThat(ok(admin.get("/api/sales/" + retail), 200).get("lines").size()).isEqualTo(1);
        ok(admin.get("/api/sales/" + paid), 200);
        assertThat(qty(ids.branch, pack)).isEqualTo(2);
        // a pack-paid sale takes stock but is not an income sale, so the lot's sold does not move
        assertThat(ok(admin.get("/api/productions/" + ids.production), 200).get("sold").asInt()).isEqualTo(1);
        // paying with a pack records an expense of packs x pack price, and moves no cash
        JsonNode packExpense = null;
        for (JsonNode x : ok(admin.get("/api/expenses?size=200"), 200).get("items")) {
            if (x.path("saleId").asLong() == paid) packExpense = x;
        }
        assertThat(packExpense).as("expense generated by the pack-paid sale").isNotNull();
        assertThat(dec(packExpense, "amountPacks")).isEqualByComparingTo("1");
        assertThat(dec(packExpense, "amount")).isEqualByComparingTo(dec(packExpense, "amountPacks").multiply(dec(packExpense, "packPrice")));
        assertThat(dec(monthRow(month), "cashResult")).as("cash unchanged by the pack-paid sale").isEqualByComparingTo(cashBefore);

        long pesos = id(admin.post("/api/expenses", Map.of("type", "personal", "detail", "Regalo", "amount", 1000)));
        long packs = id(admin.post("/api/expenses", Map.of("type", "personal", "detail", "Canje", "amountPacks", 1)));
        ok(admin.get("/api/expenses"), 200);
        JsonNode e = ok(admin.get("/api/expenses/" + pesos), 200);
        ok(admin.patch("/api/expenses/" + pesos, Map.of("detail", "Regalo 2", "version", e.get("version").asLong())), 200);
        JsonNode e2 = ok(admin.get("/api/expenses/" + packs), 200);
        ok(admin.patch("/api/expenses/" + packs, Map.of("detail", "Canje 2", "version", e2.get("version").asLong())), 200);
        ok(admin.delete("/api/expenses/" + packs), 204);

        ok(admin.delete("/api/sales/" + paid), 204);
        assertThat(qty(ids.branch, pack)).as("annulled sale gives the stock back").isEqualTo(3);
        assertThat(ok(admin.get("/api/productions/" + ids.production), 200).get("sold").asInt()).isEqualTo(1);
    }

    // ---- 6. finance -----------------------------------------------------------------------------------------

    private void finance(Ids ids) {
        String month = today().substring(0, 7);
        JsonNode live = monthRow(month);
        assertThat(live.get("closed").asBoolean()).isFalse();
        assertThat(live.get("produced").asInt()).isEqualTo(8);
        assertThat(live.get("sold").asInt()).isEqualTo(1);
        assertThat(dec(live, "sales")).isEqualByComparingTo(ids.retailTotal);
        assertThat(dec(live, "payments")).isEqualByComparingTo(ids.retailTotal);
        JsonNode closed = ok(admin.post("/api/finance/month-closes", Map.of("month", month)), 201);
        assertThat(closed.get("closed").asBoolean()).isTrue();
        JsonNode frozen = monthRow(month);
        assertThat(frozen.get("closed").asBoolean()).isTrue();
        for (String k : List.of("produced", "sold", "sales", "payments", "paidExpenses", "cashResult", "profit")) {
            assertThat(dec(frozen, k)).as(k).isEqualByComparingTo(dec(closed, k));
        }
        Api.Response blocked = admin.post("/api/expenses", Map.of("type", "personal", "detail", "X", "amount", 1));
        assertThat(blocked.status()).as(blocked.raw()).isEqualTo(409);
        ok(admin.delete("/api/finance/month-closes/" + month), 204);
        assertThat(monthRow(month).get("closed").asBoolean()).isFalse();

        for (String q : List.of("groupBy=month", "groupBy=week&from=2020-01-01&to=" + today())) {
            int analysed = 0;
            for (JsonNode r : ok(admin.get("/api/analysis/packs?" + q), 200).get("rows")) {
                if (r.get("packId").asLong() == ids.c.pack()) analysed += r.get("quantity").asInt();
            }
            assertThat(analysed).as(q).isEqualTo(1);
        }
        ok(admin.get("/api/analysis/packs/" + ids.c.pack() + "/version-at?date=" + today()), 200);
        String range = "from=2020-01-01&to=" + today();
        assertThat(ok(admin.get("/api/analysis/summary?" + range + "&branchId=" + ids.branch), 200)
                .get("current").get("packs").asInt()).isGreaterThanOrEqualTo(0);
        assertThat(ok(admin.get("/api/analysis/packs/margin?" + range), 200).get("productions").isArray()).isTrue();
        assertThat(ok(admin.get("/api/analysis/events?" + range), 200).get("events").isArray()).isTrue();
        assertThat(ok(admin.get("/api/analysis/event-kinds"), 200)).hasSize(5);
        // listas de valores: solo se editan nombre, orden y activo
        assertThat(ok(admin.get("/api/lookups/payment-methods"), 200)).hasSize(5);
        JsonNode cash = ok(admin.get("/api/lookups/payment-methods/cash"), 200);
        assertThat(ok(admin.patch("/api/lookups/payment-methods/cash", Map.of("name", "Contado",
                "version", cash.get("version").asLong())), 200).get("name").asText()).isEqualTo("Contado");
        ok(admin.patch("/api/lookups/payment-methods/cash", Map.of("name", cash.get("name").asText())), 200);
        assertThat(ok(admin.get("/api/analysis/productions/" + ids.production + "/cost-drivers?packId=" + ids.c.pack()),
                200).get("code").asText()).isNotBlank();
        assertThat(ok(admin.get("/api/analysis/supplies/price-changes?" + range), 200).get("supplies").isArray())
                .isTrue();
        int dashboardQty = 0;
        for (JsonNode r : ok(admin.get("/api/dashboard"), 200).get("salesByPack")) {
            if (r.get("packId").asLong() == ids.c.pack()) dashboardQty += r.get("quantity").asInt();
        }
        assertThat(dashboardQty).isEqualTo(1);
    }

    // ---- 7. catalog cleanup ---------------------------------------------------------------------------------

    /** Rows nothing refers to, so the references rule lets them go. */
    private void cleanup() {
        Catalog c = ErrorContractE2eTest.catalog(admin);
        ok(admin.delete("/api/packs/" + c.pack()), 204);
        ok(admin.delete("/api/dishes/" + c.dish()), 204);
        ok(admin.delete("/api/supplies/" + c.flour()), 204);
        ok(admin.delete("/api/suppliers/" + c.supplier()), 204);
        long branch = ErrorContractE2eTest.create(admin, "/api/branches", Map.of("name", "Sobra " + unique(), "capacity", 1));
        ok(admin.delete("/api/branches/" + branch), 204);
        long customer = ErrorContractE2eTest.create(admin, "/api/customers", Map.of("firstName", "Sin", "lastName", "Ventas"));
        ok(admin.delete("/api/customers/" + customer), 204);
    }
}

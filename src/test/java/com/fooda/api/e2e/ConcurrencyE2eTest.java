package com.fooda.api.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrencyE2eTest extends E2eTest {

    private int qty(Long branch, long pack) {
        int sum = 0;
        Api.Response r = admin.get("/api/stock?packId=" + pack + (branch == null ? "" : "&branchId=" + branch));
        assertThat(r.status()).as(r.raw()).isEqualTo(200);
        for (JsonNode row : r.json().get("rows")) sum += row.get("quantity").asInt();
        return sum;
    }

    @Test
    void thirtyParallelSalesNeverOversellTenPacks() {
        var s = ErrorContractE2eTest.stocked(admin, 10, 10);
        var body = Map.of("branchId", s.branch(), "type", "retail", "method", "cash",
                "lines", List.of(Map.of("productionId", s.production(), "packId", s.catalog().pack(), "quantity", 1)));
        List<Api.Response> rs = Concurrently.run(30, i -> admin.post("/api/sales", body));
        Concurrently.noServerErrors(rs);
        assertThat(rs.stream().filter(r -> r.status() == 201)).hasSize(10);
        assertThat(rs.stream().filter(r -> r.status() != 201)).allMatch(r -> r.status() >= 400 && r.status() < 500);
        assertThat(qty(s.branch(), s.catalog().pack())).isZero();
        assertThat(admin.get("/api/productions/" + s.production()).json().get("sold").asInt()).isEqualTo(10);
    }

    @Test
    void twentyParallelTransfersNeverMoveMoreThanTheOriginHas() {
        var s = ErrorContractE2eTest.stocked(admin, 10, 10);
        long kitchen = -1;
        for (JsonNode b : admin.get("/api/branches?size=200").json().get("items")) {
            if (b.path("kitchen").asBoolean()) kitchen = b.get("id").asLong();
        }
        assertThat(kitchen).as("kitchen branch").isNotEqualTo(-1);
        var body = Map.of("originBranchId", s.branch(), "destinationBranchId", kitchen,
                "lines", List.of(Map.of("productionId", s.production(), "packId", s.catalog().pack(), "quantity", 1)));
        List<Api.Response> rs = Concurrently.run(20, i -> admin.post("/api/transfers", body));
        Concurrently.noServerErrors(rs);
        assertThat(rs.stream().filter(r -> r.status() == 201)).hasSize(10);
        assertThat(qty(s.branch(), s.catalog().pack())).isZero();
        assertThat(qty(kitchen, s.catalog().pack())).isEqualTo(10);
        assertThat(qty(null, s.catalog().pack())).isEqualTo(10);
    }

    @Test
    void closingTheSameMonthTwiceAtOnceGivesOneCloseAndOneConflict() {
        List<Api.Response> rs = Concurrently.run(2, i -> admin.post("/api/finance/month-closes", Map.of("month", "1998-01")));
        Concurrently.noServerErrors(rs);
        assertThat(rs.stream().map(Api.Response::status).sorted().toList()).containsExactly(201, 409);
        assertThat(rs.stream().filter(r -> r.status() == 201).findFirst().orElseThrow().json().get("closed").asBoolean()).isTrue();
    }

    @Test
    void expensesRacingTheMonthCloseAreEitherInTheSnapshotOrRejected() {
        int acceptedTotal = 0, rejectedTotal = 0;
        BigDecimal accepted = BigDecimal.ZERO; // expenses of earlier rounds stay in the month after the close is deleted
        for (int i = 0; i < 10; i++) {
            final int round = i;
            List<Api.Response> rs = Concurrently.run(5, t -> t == 0
                    ? admin.post("/api/finance/month-closes", Map.of("month", "1998-02"))
                    : admin.post("/api/expenses", Map.<String, Object>of("type", "personal", "detail", "Carrera",
                    "amount", 1000 * t + round, "date", "1998-02-10", "method", "cash", "paid", true)));
            Concurrently.noServerErrors(rs);
            Api.Response close = rs.get(0);
            assertThat(close.status()).as("close " + i + ": " + close.raw()).isEqualTo(201);
            for (int t = 1; t < 5; t++) {
                Api.Response exp = rs.get(t);
                if (exp.status() == 201) {
                    accepted = accepted.add(BigDecimal.valueOf(1000L * t + i));
                    acceptedTotal++;
                } else {
                    assertThat(exp.raw()).as("expense " + i + "/" + t).contains("Ese mes está cerrado");
                    rejectedTotal++;
                }
            }
            assertThat(close.json().get("paidExpenses").decimalValue()).as("snapshot " + i)
                    .isEqualByComparingTo(accepted);
            assertThat(admin.delete("/api/finance/month-closes/1998-02").status()).isEqualTo(204);
        }
        System.out.println("CLOSE-VS-EXPENSE split accepted/rejected = " + acceptedTotal + "/" + rejectedTotal);
        assertThat(acceptedTotal + rejectedTotal).as("accepted=" + acceptedTotal + " rejected=" + rejectedTotal).isEqualTo(40);
    }

    @Test
    void twoPatchesWithTheSameVersionGiveOneOkAndOneConflict() {
        long id = ErrorContractE2eTest.create(admin, "/api/suppliers", Map.of("name", "Prov " + ErrorContractE2eTest.unique()));
        long version = admin.get("/api/suppliers/" + id).json().get("version").asLong();
        String[] names = {"Uno " + ErrorContractE2eTest.unique(), "Dos " + ErrorContractE2eTest.unique()};
        List<Api.Response> rs = Concurrently.run(2, i ->
                admin.patch("/api/suppliers/" + id, Map.of("name", names[i], "version", version)));
        Concurrently.noServerErrors(rs);
        assertThat(rs.stream().map(Api.Response::status).sorted().toList()).containsExactly(200, 409);
        String winner = names[rs.get(0).status() == 200 ? 0 : 1];
        assertThat(admin.get("/api/suppliers/" + id).json().get("name").asText()).isEqualTo(winner);
    }

    @Test
    void duplicateCreatesRacingGiveOneCreatedAndOneConflict() {
        long supplier = ErrorContractE2eTest.create(admin, "/api/suppliers", Map.of("name", "Prov " + ErrorContractE2eTest.unique()));
        String name = "Dup " + ErrorContractE2eTest.unique();
        var body = Map.of("name", name, "unit", "g", "supplierId", supplier, "content", 1000, "packagePrice", 9500);
        List<Api.Response> rs = Concurrently.run(2, i -> admin.post("/api/supplies", body));
        Concurrently.noServerErrors(rs);
        assertThat(rs.stream().map(Api.Response::status).sorted().toList()).containsExactly(201, 409);
        int same = 0;
        for (JsonNode s : admin.get("/api/supplies?size=200").json().get("items")) {
            if (name.equals(s.get("name").asText())) same++;
        }
        assertThat(same).isEqualTo(1);
    }

    @Test
    void annullingTheSameSaleTwiceRestoresStockOnce() {
        var s = ErrorContractE2eTest.stocked(admin, 5, 5);
        long pack = s.catalog().pack();
        var body = Map.of("branchId", s.branch(), "type", "retail", "method", "cash",
                "lines", List.of(Map.of("productionId", s.production(), "packId", pack, "quantity", 1)));
        Api.Response sale = admin.post("/api/sales", body);
        assertThat(sale.status()).as(sale.raw()).isEqualTo(201);
        long id = sale.json().get("id").asLong();
        assertThat(qty(s.branch(), pack)).isEqualTo(4);
        List<Api.Response> rs = Concurrently.run(2, i -> admin.delete("/api/sales/" + id));
        Concurrently.noServerErrors(rs);
        assertThat(rs.stream().filter(r -> r.status() == 204)).hasSize(1);
        assertThat(rs.stream().filter(r -> r.status() != 204)).allMatch(r -> r.status() >= 400 && r.status() < 500);
        assertThat(qty(s.branch(), pack)).isEqualTo(5);
        assertThat(admin.get("/api/productions/" + s.production()).json().get("sold").asInt()).isZero();
    }

    @Test
    void fiftyMixedWritesAndReadsLeaveConsistentStock() {
        var s = ErrorContractE2eTest.stocked(admin, 10, 10);
        long pack = s.catalog().pack();
        long kitchen = -1;
        for (JsonNode b : admin.get("/api/branches?size=200").json().get("items")) {
            if (b.path("kitchen").asBoolean()) kitchen = b.get("id").asLong();
        }
        assertThat(kitchen).as("kitchen branch").isNotEqualTo(-1);
        final long k = kitchen;
        var line = List.of(Map.of("productionId", s.production(), "packId", pack, "quantity", 1));
        var sale = Map.of("branchId", s.branch(), "type", "retail", "method", "cash", "lines", line);
        var transfer = Map.of("originBranchId", s.branch(), "destinationBranchId", k, "lines", line);
        var adjust = Map.of("branchId", s.branch(), "packId", pack, "productionId", s.production(),
                "quantity", 1, "reason", "Conteo");
        List<Api.Response> rs = Concurrently.run(50, i -> switch (i % 5) {
            case 0 -> admin.post("/api/sales", sale);
            case 1 -> admin.post("/api/transfers", transfer);
            case 2 -> admin.post("/api/stock-adjustments", adjust);
            case 3 -> admin.get("/api/stock");
            default -> admin.get("/api/dashboard");
        });
        Concurrently.noServerErrors(rs);
        int sales = 0, transfers = 0, adjustments = 0;
        for (int i = 0; i < 50; i++) {
            Api.Response r = rs.get(i);
            if (i % 5 >= 3) assertThat(r.status()).as("read " + i + ": " + r.raw()).isEqualTo(200);
            else if (r.status() == 201) {
                if (i % 5 == 0) sales++;
                else if (i % 5 == 1) transfers++;
                else adjustments++;
            }
        }
        assertThat(qty(null, pack)).isEqualTo(10 - sales + adjustments);
        assertThat(qty(s.branch(), pack)).isEqualTo(10 - sales - transfers + adjustments);
        assertThat(qty(s.branch(), pack)).isNotNegative();
    }
}

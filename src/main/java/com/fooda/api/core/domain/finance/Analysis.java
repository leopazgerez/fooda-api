package com.fooda.api.core.domain.finance;

import com.fooda.api.core.domain.catalog.Costs;
import com.fooda.api.core.domain.catalog.Dish;
import com.fooda.api.core.domain.catalog.MenuSlot;
import com.fooda.api.core.domain.catalog.PackVersion;
import com.fooda.api.core.domain.catalog.PackVersions;
import com.fooda.api.core.domain.catalog.Supply;
import com.fooda.api.core.domain.catalog.SupplyPrice;
import com.fooda.api.core.domain.production.Production;
import com.fooda.api.core.domain.production.ProductionRules;
import com.fooda.api.core.domain.production.SnapshotPack;
import com.fooda.api.core.domain.sales.Sale;
import com.fooda.api.core.domain.sales.SaleLine;
import com.fooda.api.core.domain.sales.SaleRules;
import com.fooda.api.shared.domain.Decimals;
import com.fooda.api.shared.domain.ValidationException;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Port de /analisis/packs (fooda-admin rutas-reportes.ts). */
public final class Analysis {

    public enum GroupBy {
        MONTH("month"), WEEK("week");

        private final String code;

        GroupBy(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }

        public static GroupBy of(String code) {
            if (code == null) {
                return MONTH;
            }
            for (GroupBy g : values()) {
                if (g.code.equals(code)) {
                    return g;
                }
            }
            throw new ValidationException("groupBy", "Agrupá por month o week");
        }
    }

    public record Row(String period, long packId, long branchId, int quantity, BigDecimal amount) {
    }

    public record MenuChange(int number, long beforeDishId, long afterDishId, int newNumber) {
    }

    private Analysis() {
    }

    public static String period(LocalDate d, GroupBy g) {
        return g == GroupBy.MONTH ? YearMonth.from(d).toString()
                : d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
    }

    public static List<Row> rows(List<Sale> sales, LocalDate from, LocalDate to, GroupBy g) {
        record Key(String period, long packId, long branchId) {
        }
        record Acc(int quantity, BigDecimal amount) {
        }
        Map<Key, Acc> acc = new TreeMap<>(Comparator.comparing(Key::period).thenComparingLong(Key::packId)
                .thenComparingLong(Key::branchId));
        for (Sale s : sales) {
            if (!SaleRules.isIncome(s.type()) || s.date().isBefore(from) || s.date().isAfter(to)) {
                continue;
            }
            for (SaleLine l : s.lines()) {
                acc.merge(new Key(period(s.date(), g), l.packId(), s.branchId()),
                        new Acc(l.quantity(), l.unitPrice().multiply(BigDecimal.valueOf(l.quantity()))),
                        (x, y) -> new Acc(x.quantity() + y.quantity(), x.amount().add(y.amount())));
            }
        }
        List<Row> out = new ArrayList<>();
        acc.forEach((k, v) -> out.add(new Row(k.period(), k.packId(), k.branchId(), v.quantity(), v.amount())));
        return out;
    }

    /** Compares menus by position; {@code number} is the previous version's. */
    public static List<MenuChange> menuChanges(PackVersion previous, PackVersion version) {
        List<MenuChange> out = new ArrayList<>();
        for (int k = 0; k < Math.min(previous.menus().size(), version.menus().size()); k++) {
            MenuSlot a = previous.menus().get(k);
            MenuSlot b = version.menus().get(k);
            if (a.dishId() != b.dishId() || a.number() != b.number()) {
                out.add(new MenuChange(a.number(), a.dishId(), b.dishId(), b.number()));
            }
        }
        return out;
    }

    /** Aporte de un insumo al cambio de costo por pack; {@code supplyId = 0} son los gastos fijos del mes. */
    public record Driver(long supplyId, BigDecimal priceEffect, BigDecimal quantityEffect, BigDecimal total) {
    }

    /**
     * Explica {@code costPerPack(after) − costPerPack(before)} del pack: por insumo, efecto precio {@code q0 × (p1 − p0)}
     * y efecto cantidad {@code p1 × (q1 − q0)} con los costos reales (foto pisada por lo pagado; faltante = 0), más
     * la diferencia de gastos fijos. Sin ceros, ordenado por |total| desc.
     */
    public static List<Driver> costDrivers(Production before, Production after, long packId, List<Supply> live,
                                           BigDecimal overheadBefore, BigDecimal overheadAfter) {
        Map<Long, BigDecimal> q0 = quantities(before, packId, live);
        Map<Long, BigDecimal> q1 = quantities(after, packId, live);
        Map<Long, BigDecimal> p0 = actualCosts(before);
        Map<Long, BigDecimal> p1 = actualCosts(after);
        Set<Long> ids = new TreeSet<>(q0.keySet());
        ids.addAll(q1.keySet());
        List<Driver> out = new ArrayList<>();
        for (long id : ids) {
            BigDecimal a = q0.getOrDefault(id, BigDecimal.ZERO);
            BigDecimal b = q1.getOrDefault(id, BigDecimal.ZERO);
            BigDecimal pa = p0.getOrDefault(id, BigDecimal.ZERO);
            BigDecimal pb = p1.getOrDefault(id, BigDecimal.ZERO);
            BigDecimal price = a.multiply(pb.subtract(pa));
            BigDecimal quantity = pb.multiply(b.subtract(a));
            BigDecimal total = price.add(quantity);
            if (total.signum() != 0) {
                out.add(new Driver(id, price, quantity, total));
            }
        }
        BigDecimal overhead = overheadAfter.subtract(overheadBefore);
        if (overhead.signum() != 0) {
            out.add(new Driver(0, BigDecimal.ZERO, BigDecimal.ZERO, overhead));
        }
        out.sort(Comparator.comparing((Driver d) -> d.total().abs()).reversed());
        return out;
    }

    /** Cantidad base por pack de cada insumo según la foto de la producción (vacío si el pack no está). */
    public static Map<Long, BigDecimal> quantities(Production p, long packId, List<Supply> live) {
        List<Supply> supplies = ProductionRules.suppliesOf(p, live);
        return quantities(p, packId, supplies, ProductionRules.byId(supplies));
    }

    private static Map<Long, BigDecimal> quantities(Production p, long packId, List<Supply> supplies,
                                                    Map<Long, Supply> byId) {
        SnapshotPack sp = p.snapshotPack(packId).orElse(null);
        if (sp == null) {
            return Map.of();
        }
        return Costs.quantitiesPerPack(sp.menus(), p.snapshot().dishes(), byId, p.snapshot().settings(), supplies);
    }

    private static Map<Long, BigDecimal> actualCosts(Production p) {
        Map<Long, BigDecimal> c = new HashMap<>(p.snapshot() == null ? Map.of() : p.snapshot().costs());
        c.putAll(p.paidCosts());
        return c;
    }

    private static final BigDecimal CHARGED_PRICE_STEP = new BigDecimal("0.01");
    private static final BigDecimal DEFAULT_ALERT = new BigDecimal("0.15");

    /** Período anterior de igual duración, que termina el día antes de {@code from}: {previousFrom, previousTo}. */
    public static LocalDate[] previousRange(LocalDate from, LocalDate to) {
        LocalDate previousTo = from.minusDays(1);
        return new LocalDate[]{previousTo.minusDays(ChronoUnit.DAYS.between(from, to)), previousTo};
    }

    public record Totals(int packs, BigDecimal amount, BigDecimal profit, BigDecimal margin) {
    }

    private static List<Sale> income(List<Sale> sales, LocalDate from, LocalDate to, Long branchId) {
        return sales.stream().filter(s -> SaleRules.isIncome(s.type()) && !s.date().isBefore(from)
                && !s.date().isAfter(to) && (branchId == null || s.branchId() == branchId)).toList();
    }

    private static BigDecimal ratio(BigDecimal a, BigDecimal b) {
        return b.signum() == 0 ? BigDecimal.ZERO : a.divide(b, Decimals.MC);
    }

    private static BigDecimal amount(SaleLine l) {
        return l.unitPrice().multiply(BigDecimal.valueOf(l.quantity()));
    }

    /** Ventas de ingreso del rango (y sede): packs, facturado a precio de lista, ganancia real y margen. */
    public static Totals totals(List<Sale> sales, LocalDate from, LocalDate to, Long branchId, SaleProfits profits) {
        int packs = 0;
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal profit = BigDecimal.ZERO;
        for (Sale s : income(sales, from, to, branchId)) {
            packs += SaleRules.packs(s.lines());
            for (SaleLine l : s.lines()) {
                amount = amount.add(amount(l));
            }
            profit = profit.add(profits.of(s));
        }
        return new Totals(packs, amount, profit, ratio(profit, amount));
    }

    public record PackMargin(long packId, int sold, BigDecimal avgPrice, BigDecimal avgCost, BigDecimal profitPerPack,
                             BigDecimal margin) {
    }

    /** Por pack: precio y costo medios ponderados por packs vendidos, ganancia real por pack y margen. */
    public static List<PackMargin> packMargins(List<Sale> sales, LocalDate from, LocalDate to, Long branchId,
                                               SaleProfits profits) {
        record Acc(int sold, BigDecimal amount, BigDecimal cost, BigDecimal profit) {
        }
        Map<Long, Acc> acc = new TreeMap<>();
        for (Sale s : income(sales, from, to, branchId)) {
            for (SaleLine l : s.lines()) {
                BigDecimal q = BigDecimal.valueOf(l.quantity());
                acc.merge(l.packId(), new Acc(l.quantity(), amount(l),
                                profits.lotCost(l.productionId(), l.packId()).multiply(q), profits.ofLine(s, l)),
                        (x, y) -> new Acc(x.sold() + y.sold(), x.amount().add(y.amount()), x.cost().add(y.cost()),
                                x.profit().add(y.profit())));
            }
        }
        List<PackMargin> out = new ArrayList<>();
        acc.forEach((id, a) -> {
            BigDecimal sold = BigDecimal.valueOf(a.sold());
            out.add(new PackMargin(id, a.sold(), ratio(a.amount(), sold), ratio(a.cost(), sold),
                    ratio(a.profit(), sold), ratio(a.profit(), a.amount())));
        });
        return out;
    }

    public record Event(LocalDate date, EventKind kind, Long packId, Long dishId, Long supplyId, Long productionId,
                        Long versionId, BigDecimal before, BigDecimal after) {
    }

    /** Lo que pudo mover a los packs en el rango, por fecha desc. Ver spec §5.5 y plan Task 2. */
    public static List<Event> events(List<PackVersion> versions, List<Production> closed, List<Sale> sales,
                                     GroupBy g, List<SupplyPrice> prices, BigDecimal alert, LocalDate from,
                                     LocalDate to) {
        List<Event> out = new ArrayList<>();
        Predicate<LocalDate> in = d -> !d.isBefore(from) && !d.isAfter(to);
        versions.stream().collect(Collectors.groupingBy(PackVersion::packId)).forEach((pack, vs) ->
                vs.stream().sorted(PackVersions.BY_VALIDITY).skip(1)
                        .filter(v -> in.test(v.validFrom()))
                        .forEach(v -> out.add(new Event(v.validFrom(), EventKind.COMPOSITION, pack, null, null, null, v.id(),
                                null, null))));
        List<Production> lots = closed.stream().filter(p -> !p.isInitial() && p.snapshot() != null)
                .sorted(Comparator.comparing(Production::closedOn).thenComparing(Production::id)).toList();
        for (int i = 1; i < lots.size(); i++) {
            Production a = lots.get(i - 1);
            Production b = lots.get(i);
            LocalDate day = b.closedOn();
            if (!in.test(day)) {
                continue;
            }
            for (var e : b.snapshot().dishes().entrySet()) {
                var before = a.snapshot().dishes().get(e.getKey());
                if (before != null && !recipeKey(before).equals(recipeKey(e.getValue()))) {
                    // un evento por pack de esa producción que lleva el plato
                    b.snapshot().packs().stream()
                            .filter(sp -> sp.menus().stream().anyMatch(m -> m.dishId() == e.getKey()))
                            .forEach(sp -> out.add(new Event(day, EventKind.RECIPE, sp.packId(), e.getKey(), null, b.id(),
                                    null, null, null)));
                }
            }
            BigDecimal p0 = a.snapshot().settings() == null ? null : a.snapshot().settings().packPrice();
            BigDecimal p1 = b.snapshot().settings() == null ? null : b.snapshot().settings().packPrice();
            if (p0 != null && p1 != null && p0.compareTo(p1) != 0) {
                out.add(new Event(day, EventKind.PACK_PRICE, null, null, null, b.id(), null, p0, p1));
            }
        }
        record Charged(String period, BigDecimal price) {
        }
        // one period early, so the first period in range has one to compare with
        String firstPeriod = period(from, g);
        Map<Long, Map<String, BigDecimal[]>> byPack = new TreeMap<>();
        for (Row r : rows(sales, lookback(from, g), to, g)) {
            byPack.computeIfAbsent(r.packId(), k -> new TreeMap<>()).merge(r.period(),
                    new BigDecimal[]{BigDecimal.valueOf(r.quantity()), r.amount()},
                    (x, y) -> new BigDecimal[]{x[0].add(y[0]), x[1].add(y[1])});
        }
        byPack.forEach((pack, periods) -> {
            Charged prev = null;
            for (var e : periods.entrySet()) {
                if (e.getValue()[0].signum() == 0) {
                    continue;
                }
                Charged cur = new Charged(e.getKey(), ratio(e.getValue()[1], e.getValue()[0]));
                if (cur.period().compareTo(firstPeriod) >= 0 && prev != null && prev.price().signum() > 0
                        && ratio(cur.price(), prev.price()).subtract(BigDecimal.ONE).abs()
                        .compareTo(CHARGED_PRICE_STEP) >= 0) {
                    out.add(new Event(periodStart(cur.period()), EventKind.CHARGED_PRICE, pack, null, null, null, null,
                            prev.price(), cur.price()));
                }
                prev = cur;
            }
        });
        BigDecimal threshold = alert != null ? alert : DEFAULT_ALERT;
        prices.stream().collect(Collectors.groupingBy(SupplyPrice::supplyId)).forEach((supply, ps) -> {
            List<SupplyPrice> sorted = ps.stream().sorted(BY_DATE).toList();
            for (int i = 1; i < sorted.size(); i++) {
                SupplyPrice a = sorted.get(i - 1);
                SupplyPrice b = sorted.get(i);
                if (in.test(b.date()) && a.packagePrice().signum() > 0 && ratio(b.packagePrice(), a.packagePrice())
                        .subtract(BigDecimal.ONE).abs().compareTo(threshold) >= 0) {
                    out.add(new Event(b.date(), EventKind.SUPPLY_PRICE, null, null, supply, null, null, a.packagePrice(),
                            b.packagePrice()));
                }
            }
        });
        out.sort(Comparator.comparing(Event::date).reversed());
        return out;
    }

    private static final Comparator<SupplyPrice> BY_DATE = Comparator.comparing(SupplyPrice::date)
            .thenComparing(SupplyPrice::id, Comparator.nullsFirst(Comparator.naturalOrder()));

    private static Set<List<Object>> recipeKey(Dish d) {
        Set<List<Object>> k = new HashSet<>();
        d.recipe().forEach(l -> k.add(List.of(l.supplyId(), l.quantity().stripTrailingZeros(), l.unit(),
                l.portions().stripTrailingZeros())));
        return k;
    }

    /** Inicio del período anterior al que contiene {@code from}. */
    private static LocalDate lookback(LocalDate from, GroupBy g) {
        LocalDate first = periodStart(period(from, g));
        return g == GroupBy.MONTH ? first.minusMonths(1) : first.minusWeeks(1);
    }

    private static LocalDate periodStart(String period) {
        return period.length() == 7 ? YearMonth.parse(period).atDay(1) : LocalDate.parse(period);
    }

    public record PriceChange(long supplyId, BigDecimal firstPrice, BigDecimal lastPrice, BigDecimal changePct) {
    }

    /**
     * supplyId → packId → cuánto mueve cada cambio el costo por pack de {@code last}: Δ precio / contenido × cantidad,
     * ambos de los insumos congelados; un compuesto se reparte en sus partes como en la lista de compras.
     */
    public static Map<Long, Map<Long, BigDecimal>> impactPerPack(List<PriceChange> changes, Production last,
                                                                 List<Supply> live) {
        List<Supply> supplies = ProductionRules.suppliesOf(last, live);
        Map<Long, Supply> byId = ProductionRules.byId(supplies);
        Map<Long, Map<Long, BigDecimal>> partsByPack = new LinkedHashMap<>();
        for (SnapshotPack sp : last.snapshot().packs()) {
            Map<Long, BigDecimal> parts = new HashMap<>();
            quantities(last, sp.packId(), supplies, byId).forEach((id, q) -> {
                if (byId.containsKey(id)) {
                    ProductionRules.expand(byId.get(id), q, byId, last.snapshot().costs())
                            .forEach((part, pq) -> parts.merge(part, pq, BigDecimal::add));
                }
            });
            partsByPack.put(sp.packId(), parts);
        }
        Map<Long, Map<Long, BigDecimal>> out = new HashMap<>();
        for (PriceChange c : changes) {
            Supply s = byId.get(c.supplyId());
            if (s == null || s.content() == null || s.content().signum() <= 0) {
                continue;
            }
            BigDecimal perUnit = c.lastPrice().subtract(c.firstPrice()).divide(s.content(), Decimals.MC);
            Map<Long, BigDecimal> perPack = new LinkedHashMap<>();
            partsByPack.forEach((pack, parts) -> {
                BigDecimal q = parts.getOrDefault(c.supplyId(), BigDecimal.ZERO);
                if (q.signum() > 0) {
                    perPack.put(pack, q.multiply(perUnit));
                }
            });
            out.put(c.supplyId(), perPack);
        }
        return out;
    }

    /** Insumos con precio en el rango: último del rango contra el último anterior (o el primero del rango). */
    public static List<PriceChange> priceChanges(List<SupplyPrice> prices, LocalDate from, LocalDate to) {
        List<PriceChange> out = new ArrayList<>();
        prices.stream().collect(Collectors.groupingBy(SupplyPrice::supplyId)).forEach((supply, ps) -> {
            List<SupplyPrice> sorted = ps.stream().sorted(BY_DATE).toList();
            List<SupplyPrice> inRange = sorted.stream().filter(p -> !p.date().isBefore(from) && !p.date().isAfter(to))
                    .toList();
            if (inRange.isEmpty()) {
                return;
            }
            SupplyPrice last = inRange.get(inRange.size() - 1);
            SupplyPrice first = sorted.stream().filter(p -> p.date().isBefore(from)).reduce((a, b) -> b)
                    .orElse(inRange.get(0));
            if (first == last || first.packagePrice().signum() == 0
                    || first.packagePrice().compareTo(last.packagePrice()) == 0) {
                return;
            }
            out.add(new PriceChange(supply, first.packagePrice(), last.packagePrice(),
                    ratio(last.packagePrice(), first.packagePrice()).subtract(BigDecimal.ONE)));
        });
        out.sort(Comparator.comparing((PriceChange c) -> c.changePct().abs()).reversed()
                .thenComparingLong(PriceChange::supplyId));
        return out;
    }
}

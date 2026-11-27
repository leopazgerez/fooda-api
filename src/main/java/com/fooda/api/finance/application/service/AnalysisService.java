package com.fooda.api.finance.application.service;

import com.fooda.api.core.application.port.out.BranchRepository;
import com.fooda.api.core.application.port.out.ExpenseRepository;
import com.fooda.api.core.application.port.out.MonthCloseRepository;
import com.fooda.api.core.application.port.out.ProductionRepository;
import com.fooda.api.core.application.port.out.SettingsRepository;
import com.fooda.api.core.application.port.out.SupplyRepository;
import com.fooda.api.core.application.port.out.DishRepository;
import com.fooda.api.core.application.port.out.PackRepository;
import com.fooda.api.core.application.port.out.SaleRepository;
import com.fooda.api.core.domain.catalog.Branch;
import com.fooda.api.core.domain.catalog.Dish;
import com.fooda.api.core.domain.catalog.Pack;
import com.fooda.api.core.domain.catalog.PackVersion;
import com.fooda.api.core.domain.catalog.PackVersions;
import com.fooda.api.core.domain.catalog.Supply;
import com.fooda.api.core.domain.finance.Analysis;
import com.fooda.api.core.domain.finance.SaleProfits;
import com.fooda.api.core.domain.production.Production;
import com.fooda.api.core.domain.production.ProductionLine;
import com.fooda.api.core.domain.production.ProductionRules;
import com.fooda.api.core.domain.production.SnapshotPack;
import com.fooda.api.core.domain.sales.Sale;
import com.fooda.api.finance.application.port.in.AnalysisEvents;
import com.fooda.api.finance.application.port.in.AnalysisSummary;
import com.fooda.api.finance.application.port.in.CostDrivers;
import com.fooda.api.finance.application.port.in.PackMargins;
import com.fooda.api.finance.application.port.in.PriceChanges;
import com.fooda.api.finance.application.port.in.AnalysisUseCase;
import com.fooda.api.finance.application.port.in.PackAnalysis;
import com.fooda.api.finance.application.port.in.VersionAt;
import com.fooda.api.shared.application.BusinessCalendar;
import com.fooda.api.shared.application.exception.ResourceNotFoundException;
import com.fooda.api.shared.domain.Decimals;
import com.fooda.api.shared.domain.ValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class AnalysisService implements AnalysisUseCase {

    private static final String MISSING = "—";
    private static final String OVERHEAD = "Gastos fijos del mes";

    private final SaleRepository sales;
    private final PackRepository packs;
    private final DishRepository dishes;
    private final BranchRepository branches;
    private final ProductionRepository productions;
    private final SupplyRepository supplies;
    private final ExpenseRepository expenses;
    private final MonthCloseRepository monthCloses;
    private final SettingsRepository settings;
    private final BusinessCalendar calendar;

    public AnalysisService(SaleRepository sales, PackRepository packs, DishRepository dishes,
                           BranchRepository branches, ProductionRepository productions, SupplyRepository supplies,
                           ExpenseRepository expenses, MonthCloseRepository monthCloses, SettingsRepository settings,
                           BusinessCalendar calendar) {
        this.sales = sales;
        this.packs = packs;
        this.dishes = dishes;
        this.branches = branches;
        this.productions = productions;
        this.supplies = supplies;
        this.expenses = expenses;
        this.monthCloses = monthCloses;
        this.settings = settings;
        this.calendar = calendar;
    }

    /** {start, end}: por defecto dos meses atrás hasta hoy; 400 en {@code from} si empieza después de terminar. */
    private LocalDate[] range(LocalDate from, LocalDate to) {
        LocalDate end = calendar.orToday(to);
        LocalDate start = from != null ? from : calendar.today().minusMonths(2).withDayOfMonth(1);
        if (start.isAfter(end)) {
            throw new ValidationException("from", "La fecha desde no puede ser posterior a la fecha hasta");
        }
        return new LocalDate[]{start, end};
    }

    private void requireBranch(Long branchId) {
        if (branchId != null && branches.findById(branchId).isEmpty()) {
            throw new ResourceNotFoundException("Sede no encontrada");
        }
    }

    private List<Sale> salesOf(Long branchId) {
        return sales.findAll().stream().filter(s -> branchId == null || s.branchId() == branchId).toList();
    }

    private SaleProfits profits() {
        return new SaleProfits(productions.findAll(), supplies.findAll(), expenses.findAll(), monthCloses::find,
                settings.require(), branches.findAll());
    }

    private Map<Long, String> packNames() {
        return packs.findAll().stream().collect(Collectors.toMap(Pack::id, Pack::name));
    }

    /** Cerradas, sin el lote inicial, con foto; por fecha de cierre e id. */
    private List<Production> closedLots() {
        return productions.findAll().stream().filter(p -> p.closedOn() != null && !p.isInitial() && p.snapshot() != null)
                .sorted(Comparator.comparing(Production::closedOn).thenComparing(Production::id)).toList();
    }

    private static AnalysisSummary.Totals view(Analysis.Totals t) {
        return new AnalysisSummary.Totals(t.packs(), t.amount(), t.profit(), t.margin());
    }

    @Override
    public AnalysisSummary summary(LocalDate from, LocalDate to, Long branchId) {
        requireBranch(branchId);
        LocalDate[] range = range(from, to);
        LocalDate start = range[0];
        LocalDate end = range[1];
        LocalDate[] prev = Analysis.previousRange(start, end);
        List<Sale> all = sales.findAll();
        SaleProfits profits = profits();
        return new AnalysisSummary(start, end, prev[0], prev[1],
                view(Analysis.totals(all, start, end, branchId, profits)),
                view(Analysis.totals(all, prev[0], prev[1], branchId, profits)));
    }

    @Override
    public PackMargins margin(LocalDate from, LocalDate to, Long branchId) {
        requireBranch(branchId);
        LocalDate[] range = range(from, to);
        LocalDate start = range[0];
        LocalDate end = range[1];
        SaleProfits profits = profits();
        Map<Long, String> names = packNames();
        var rows = Analysis.packMargins(sales.findAll(), start, end, branchId, profits).stream()
                .map(m -> new PackMargins.PackMarginRow(m.packId(), names.getOrDefault(m.packId(), MISSING), m.sold(),
                        m.avgPrice(), m.avgCost(), m.profitPerPack(), m.margin()))
                .toList();
        List<PackMargins.ProductionCost> costs = new ArrayList<>();
        for (Production p : closedLots()) {
            if (p.closedOn().isBefore(start) || p.closedOn().isAfter(end)) {
                continue;
            }
            for (ProductionLine l : p.lines()) {
                costs.add(new PackMargins.ProductionCost(p.id(), p.code(), p.closedOn(), l.packId(),
                        names.getOrDefault(l.packId(), MISSING), profits.lotCost(p.id(), l.packId())));
            }
        }
        return new PackMargins(start, end, rows, costs);
    }

    @Override
    public AnalysisEvents events(LocalDate from, LocalDate to, String groupBy, Long branchId) {
        requireBranch(branchId);
        var g = Analysis.GroupBy.of(groupBy);
        LocalDate[] range = range(from, to);
        LocalDate start = range[0];
        LocalDate end = range[1];
        List<Production> lots = closedLots();
        Map<Long, Production> lotById = lots.stream().collect(Collectors.toMap(Production::id, Function.identity()));
        Map<Long, String> packNames = packNames();
        Map<Long, String> supplyNames = supplies.findAll().stream()
                .collect(Collectors.toMap(Supply::id, Supply::name));
        Map<Long, String> dishNames = dishes.findAll().stream().collect(Collectors.toMap(Dish::id, Dish::name));
        var events = Analysis.events(packs.findAllVersions(), lots, Analysis.rows(salesOf(branchId), Analysis.lookback(start, g), end, g),
                        supplies.findAllPrices(), settings.require().priceRiseAlert(), start, end).stream()
                .map(e -> {
                    Production lot = e.productionId() == null ? null : lotById.get(e.productionId());
                    String dish = e.dishId() == null ? null : dishNames.getOrDefault(e.dishId(),
                            lot != null && lot.snapshot().dishes().containsKey(e.dishId())
                                    ? lot.snapshot().dishes().get(e.dishId()).name() : MISSING);
                    return new AnalysisEvents.Event(e.date(), e.kind(), e.packId(),
                            e.packId() == null ? null : packNames.getOrDefault(e.packId(), MISSING), e.dishId(), dish,
                            e.supplyId(), e.supplyId() == null ? null : supplyNames.getOrDefault(e.supplyId(), MISSING),
                            e.productionId(), lot == null ? null : lot.code(), e.versionId(), e.before(), e.after());
                })
                .toList();
        return new AnalysisEvents(start, end, events);
    }

    @Override
    public CostDrivers costDrivers(long productionId, Long packId) {
        Production after = productions.findById(productionId)
                .orElseThrow(() -> new ResourceNotFoundException("Producción no encontrada"));
        if (packId == null || after.snapshot() == null || after.snapshotPack(packId).isEmpty()) {
            throw new ValidationException("packId", "Elegí un pack de esta producción");
        }
        LocalDate day = after.closedOn() != null ? after.closedOn() : after.start();
        Production before = closedLots().stream()
                .filter(p -> p.snapshotPack(packId).isPresent() && (p.closedOn().isBefore(day)
                        || (p.closedOn().isEqual(day) && p.id() < after.id())))
                .reduce((a, b) -> b).orElse(null);
        String pack = packNames().getOrDefault(packId, MISSING);
        SaleProfits profits = profits();
        BigDecimal totalAfter = profits.lotCost(after.id(), packId);
        if (before == null) {
            return new CostDrivers(after.id(), after.code(), null, null, packId, pack, null, totalAfter, List.of());
        }
        List<Supply> live = supplies.findAll();
        Map<Long, String> names = new HashMap<>();
        java.util.stream.Stream.of(before, after).forEach(p -> p.snapshot().supplies()
                .forEach(s -> names.put(s.id(), s.name())));
        live.forEach(s -> names.put(s.id(), s.name()));
        var drivers = Analysis.costDrivers(before, after, packId, live, profits.overhead(before), profits.overhead(after))
                .stream()
                .map(d -> new CostDrivers.Driver(d.supplyId(), d.supplyId() == 0 ? OVERHEAD
                        : names.getOrDefault(d.supplyId(), MISSING), d.priceEffect(), d.quantityEffect(), d.total()))
                .toList();
        return new CostDrivers(after.id(), after.code(), before.id(), before.code(), packId, pack,
                profits.lotCost(before.id(), packId), totalAfter, drivers);
    }

    @Override
    public PriceChanges priceChanges(LocalDate from, LocalDate to) {
        LocalDate[] range = range(from, to);
        LocalDate start = range[0];
        LocalDate end = range[1];
        List<Supply> live = supplies.findAll();
        Map<Long, Supply> byId = live.stream().collect(Collectors.toMap(Supply::id, Function.identity()));
        Production last = closedLots().stream().filter(p -> !p.closedOn().isAfter(end)).reduce((a, b) -> b)
                .orElse(null);
        Map<Long, String> packNames = packNames();
        // quantities and content from the same frozen supplies; composites split into their parts
        Map<Long, Supply> frozen = new HashMap<>();
        Map<Long, Map<Long, BigDecimal>> quantities = new HashMap<>();
        if (last != null) {
            ProductionRules.suppliesOf(last, live).forEach(f -> frozen.put(f.id(), f));
            last.snapshot().packs().forEach(sp ->
                    quantities.put(sp.packId(), Analysis.partQuantities(last, sp.packId(), live)));
        }
        var out = Analysis.priceChanges(supplies.findAllPrices(), start, end).stream().map(c -> {
            Supply s = byId.get(c.supplyId());
            Supply f = frozen.getOrDefault(c.supplyId(), s);
            List<PriceChanges.PackImpact> impact = new ArrayList<>();
            if (last != null && f != null && f.content() != null && f.content().signum() > 0) {
                BigDecimal perUnit = c.lastPrice().subtract(c.firstPrice()).divide(f.content(), Decimals.MC);
                for (SnapshotPack sp : last.snapshot().packs()) {
                    BigDecimal q = quantities.get(sp.packId()).getOrDefault(c.supplyId(), BigDecimal.ZERO);
                    if (q.signum() > 0) {
                        impact.add(new PriceChanges.PackImpact(sp.packId(),
                                packNames.getOrDefault(sp.packId(), MISSING), q.multiply(perUnit)));
                    }
                }
            }
            return new PriceChanges.SupplyChange(c.supplyId(), s == null ? MISSING : s.name(), c.firstPrice(),
                    c.lastPrice(), c.changePct(), impact);
        }).toList();
        return new PriceChanges(start, end, out);
    }

    @Override
    public PackAnalysis packs(LocalDate from, LocalDate to, String groupBy, Long branchId) {
        requireBranch(branchId);
        var g = Analysis.GroupBy.of(groupBy);
        LocalDate[] range = range(from, to);
        LocalDate start = range[0];
        LocalDate end = range[1];
        List<Pack> allPacks = packs.findAll();
        Map<Long, String> packNames = allPacks.stream().collect(Collectors.toMap(Pack::id, Pack::name));
        Map<Long, String> branchNames = branches.findAll().stream()
                .collect(Collectors.toMap(Branch::id, Branch::name));
        var rows = Analysis.rows(salesOf(branchId), start, end, g).stream()
                .map(r -> new PackAnalysis.Row(r.period(), r.packId(), packNames.getOrDefault(r.packId(), MISSING),
                        r.branchId(), branchNames.getOrDefault(r.branchId(), MISSING), r.quantity(), r.amount()))
                .toList();
        Map<Long, List<PackVersion>> versionsByPack = packs.findAllVersions().stream() // one query, not one per pack
                .sorted(PackVersions.BY_VALIDITY).collect(Collectors.groupingBy(PackVersion::packId));
        List<PackAnalysis.Change> changes = new ArrayList<>();
        for (Pack p : allPacks) {
            versionsByPack.getOrDefault(p.id(), List.of()).stream().skip(1)
                    .filter(v -> !v.validFrom().isBefore(start) && !v.validFrom().isAfter(end))
                    .forEach(v -> changes.add(new PackAnalysis.Change(p.id(), p.name(), v.validFrom(), v.id())));
        }
        return new PackAnalysis(start, end, g.code(), rows, changes);
    }

    @Override
    public VersionAt versionAt(long packId, LocalDate date) {
        packs.findById(packId).orElseThrow(() -> new ResourceNotFoundException("Pack no encontrado"));
        LocalDate day = calendar.orToday(date);
        List<PackVersion> versions = packs.findVersions(packId);
        int idx = -1;
        for (int i = 0; i < versions.size(); i++) {
            if (!versions.get(i).validFrom().isAfter(day)) {
                idx = i;
            }
        }
        if (idx < 0) {
            throw new ValidationException("date", "El pack no tenía versión en esa fecha");
        }
        PackVersion version = versions.get(idx);
        PackVersion previous = idx > 0 ? versions.get(idx - 1) : null;
        LocalDate until = idx + 1 < versions.size() ? versions.get(idx + 1).validFrom() : null;
        Map<Long, String> names = dishes.findAll().stream().collect(Collectors.toMap(Dish::id, Dish::name));
        Function<Long, String> name = id -> names.getOrDefault(id, MISSING);
        var menus = version.menus().stream().map(m -> new VersionAt.Menu(m.number(), name.apply(m.dishId())))
                .toList();
        var changes = previous == null ? List.<VersionAt.Change>of()
                : Analysis.menuChanges(previous, version).stream()
                .map(c -> new VersionAt.Change(c.number(), name.apply(c.beforeDishId()), name.apply(c.afterDishId()),
                        c.newNumber()))
                .toList();
        return new VersionAt(version, until, menus, previous, changes);
    }
}

package com.nisatsama.shelfsense.dashboard;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.demo.DemoForecastProvisioningService;
import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.forecast.DemandObservationRepository;
import com.nisatsama.shelfsense.inventory.Inventory;
import com.nisatsama.shelfsense.inventory.InventoryRepository;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.procurement.PurchaseOrderRepository;
import com.nisatsama.shelfsense.procurement.PurchaseOrderStatus;
import com.nisatsama.shelfsense.product.ProductRepository;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendation;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendationRepository;
import com.nisatsama.shelfsense.replenishment.ReplenishmentStatus;
import com.nisatsama.shelfsense.reservation.ReservationRepository;
import com.nisatsama.shelfsense.reservation.ReservationStatus;
import com.nisatsama.shelfsense.security.CurrentAccountProvider;
import com.nisatsama.shelfsense.transfer.InventoryTransferRepository;
import com.nisatsama.shelfsense.transfer.TransferStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final ProductRepository productRepository;
    private final LocationRepository locationRepository;
    private final InventoryRepository inventoryRepository;
    private final ReservationRepository reservationRepository;
    private final InventoryTransferRepository transferRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ReplenishmentRecommendationRepository replenishmentRepository;
    private final DemandForecastRepository forecastRepository;
    private final DemandObservationRepository observationRepository;
    private final CurrentAccountProvider currentAccountProvider;
    private final Clock clock;

    public DashboardController(
            ProductRepository productRepository,
            LocationRepository locationRepository,
            InventoryRepository inventoryRepository,
            ReservationRepository reservationRepository,
            InventoryTransferRepository transferRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            ReplenishmentRecommendationRepository replenishmentRepository,
            DemandForecastRepository forecastRepository,
            DemandObservationRepository observationRepository,
            CurrentAccountProvider currentAccountProvider,
            Clock clock
    ) {
        this.productRepository = productRepository;
        this.locationRepository = locationRepository;
        this.inventoryRepository = inventoryRepository;
        this.reservationRepository = reservationRepository;
        this.transferRepository = transferRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.replenishmentRepository = replenishmentRepository;
        this.forecastRepository = forecastRepository;
        this.observationRepository = observationRepository;
        this.currentAccountProvider = currentAccountProvider;
        this.clock = clock;
    }

    @GetMapping("/summary")
    @Transactional(readOnly = true)
    public DashboardSummaryResponse summary(
            @RequestParam(defaultValue = "20") int lowStockThreshold,
            @RequestParam(defaultValue = "5") int criticalStockThreshold
    ) {
        List<Inventory> allInventory = inventoryRepository.findAllByOrderByIdAsc();
        long totalUnits = allInventory.stream().mapToLong(Inventory::getOnHand).sum();
        long totalReserved = allInventory.stream().mapToLong(Inventory::getReserved).sum();
        long lowStockCount = allInventory.stream().filter(i -> i.getAvailable() <= lowStockThreshold).count();
        long criticalStockCount = allInventory.stream().filter(i -> i.getAvailable() <= criticalStockThreshold).count();
        long outOfStockCount = allInventory.stream().filter(i -> i.getAvailable() == 0).count();
        BigDecimal inventoryValue = allInventory.stream()
                .map(i -> i.getProduct().getUnitPrice().multiply(BigDecimal.valueOf(i.getOnHand())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        long storeSeriesCount = allInventory.stream()
                .filter(i -> i.getLocation().getType() == LocationType.STORE)
                .count();
        Set<String> forecastedPairs = new HashSet<>();
        for (DemandForecast f : forecastRepository.findAllByOrderByGeneratedAtDescIdDesc()) {
            forecastedPairs.add(f.getProduct().getId() + ":" + f.getLocation().getId());
        }
        long forecastedSeriesCount = forecastedPairs.size();
        long denominator = storeSeriesCount > 0 ? storeSeriesCount : allInventory.size();
        double forecastCoveragePct = denominator > 0
                ? Math.min(100.0, BigDecimal.valueOf((forecastedSeriesCount * 100.0) / denominator)
                        .setScale(1, RoundingMode.HALF_UP)
                        .doubleValue())
                : 0.0;

        long pendingTransfers = transferRepository.countByStatusIn(EnumSet.of(
                TransferStatus.CREATED, TransferStatus.APPROVED, TransferStatus.DISPATCHED,
                TransferStatus.IN_TRANSIT, TransferStatus.PARTIALLY_RECEIVED
        ));
        long pendingPurchaseOrders = purchaseOrderRepository.countByStatusIn(EnumSet.of(
                PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED,
                PurchaseOrderStatus.ORDERED, PurchaseOrderStatus.PARTIALLY_RECEIVED
        ));
        long activeReservations;
        if (currentAccountProvider.hasAuthenticatedUser()) {
            Account account = currentAccountProvider.requireCurrentAccount();
            activeReservations = currentAccountProvider.isAdmin(account)
                    ? reservationRepository.countByStatus(ReservationStatus.ACTIVE)
                    : reservationRepository.countByAccountIdAndStatus(account.getId(), ReservationStatus.ACTIVE);
        } else {
            activeReservations = reservationRepository.countByStatus(ReservationStatus.ACTIVE);
        }

        return new DashboardSummaryResponse(
                productRepository.count(),
                locationRepository.count(),
                totalUnits,
                totalReserved,
                totalUnits - totalReserved,
                inventoryValue,
                lowStockCount,
                criticalStockCount,
                outOfStockCount,
                activeReservations,
                pendingTransfers,
                pendingPurchaseOrders,
                replenishmentRepository.countByStatus(ReplenishmentStatus.PENDING),
                forecastRepository.count(),
                forecastedSeriesCount,
                forecastCoveragePct
        );
    }

    @GetMapping("/analytics")
    @Transactional(readOnly = true)
    public DashboardAnalyticsResponse analytics(
            @RequestParam(defaultValue = "20") int lowStockThreshold,
            @RequestParam(defaultValue = "5") int criticalStockThreshold,
            @RequestParam(defaultValue = "30") int demandDays
    ) {
        List<Inventory> allInventory = inventoryRepository.findAllByOrderByIdAsc();

        Map<String, CategoryAccumulator> categoryMap = new LinkedHashMap<>();
        Map<Long, LocationAccumulator> locationMap = new LinkedHashMap<>();
        long healthy = 0;
        long low = 0;
        long critical = 0;
        long outOfStock = 0;

        for (Inventory inv : allInventory) {
            int avail = inv.getAvailable();
            if (avail == 0) {
                outOfStock++;
            } else if (avail <= criticalStockThreshold) {
                critical++;
            } else if (avail <= lowStockThreshold) {
                low++;
            } else {
                healthy++;
            }

            BigDecimal value = inv.getProduct().getUnitPrice().multiply(BigDecimal.valueOf(inv.getOnHand()));
            String cat = inv.getProduct().getCategory();
            CategoryAccumulator ca = categoryMap.computeIfAbsent(cat, k -> new CategoryAccumulator());
            ca.productIds.add(inv.getProduct().getId());
            ca.totalUnits += inv.getOnHand();
            ca.availableUnits += avail;
            ca.inventoryValue = ca.inventoryValue.add(value);

            Location loc = inv.getLocation();
            LocationAccumulator la = locationMap.computeIfAbsent(loc.getId(), k -> new LocationAccumulator(loc));
            la.totalUnits += inv.getOnHand();
            la.availableUnits += avail;
            la.reservedUnits += inv.getReserved();
            la.inventoryValue = la.inventoryValue.add(value);
        }

        List<CategoryInventoryBreakdown> inventoryByCategory = categoryMap.entrySet().stream()
                .map(e -> new CategoryInventoryBreakdown(
                        e.getKey(),
                        e.getValue().productIds.size(),
                        e.getValue().totalUnits,
                        e.getValue().availableUnits,
                        e.getValue().inventoryValue.setScale(2, RoundingMode.HALF_UP)
                ))
                .sorted(Comparator.comparing(CategoryInventoryBreakdown::inventoryValue).reversed())
                .toList();

        List<StockHealthBucket> stockHealthDistribution = List.of(
                new StockHealthBucket("HEALTHY", "Healthy", healthy),
                new StockHealthBucket("LOW_STOCK", "Low Stock", low),
                new StockHealthBucket("CRITICAL", "Critical", critical),
                new StockHealthBucket("OUT_OF_STOCK", "Out of Stock", outOfStock)
        );

        List<LocationInventoryBreakdown> inventoryByLocation = locationMap.values().stream()
                .map(la -> new LocationInventoryBreakdown(
                        la.location.getId(),
                        la.location.getCode(),
                        la.location.getName(),
                        la.location.getType().name(),
                        la.totalUnits,
                        la.availableUnits,
                        la.reservedUnits,
                        la.inventoryValue.setScale(2, RoundingMode.HALF_UP)
                ))
                .toList();

        LocalDate today = LocalDate.now(clock);
        int windowDays = Math.max(7, Math.min(demandDays, 180));
        List<DemandTrendPoint> recentDemandTrends = observationRepository
                .findDailyAggregates(null, null, null, today.minusDays(windowDays), today)
                .stream()
                .map(d -> new DemandTrendPoint(
                        d.getObservationDate(),
                        d.getUnitsSold() != null ? d.getUnitsSold() : 0L,
                        d.getRevenue() != null ? d.getRevenue().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO
                ))
                .toList();

        List<DemandForecast> forecasts = forecastRepository.findAllByOrderByGeneratedAtDescIdDesc();
        Map<String, ForecastCategoryAccumulator> fcCatMap = new LinkedHashMap<>();
        long mlCount = 0;
        long baselineCount = 0;
        String latestMlModelVersion = null;
        for (DemandForecast df : forecasts) {
            boolean isMl = DemoForecastProvisioningService.ML_SOURCE.equals(df.getSource());
            if (isMl) {
                mlCount++;
                if (latestMlModelVersion == null) {
                    latestMlModelVersion = df.getModelVersion();
                }
            } else {
                baselineCount++;
            }
            String cat = df.getProduct().getCategory();
            ForecastCategoryAccumulator fca = fcCatMap.computeIfAbsent(cat, k -> new ForecastCategoryAccumulator());
            fca.totalCount++;
            if (isMl) fca.mlCount++;
            else fca.baselineCount++;
            fca.sumDailyDemand += df.getPredictedDailyDemand().doubleValue();
            fca.sumTotalDemand += df.getPredictedTotalDemand().doubleValue();
        }
        List<ForecastCategoryOverview> forecastByCategory = fcCatMap.entrySet().stream()
                .map(e -> {
                    ForecastCategoryAccumulator a = e.getValue();
                    double avgDaily = a.totalCount > 0 ? a.sumDailyDemand / a.totalCount : 0.0;
                    return new ForecastCategoryOverview(
                            e.getKey(),
                            a.totalCount,
                            a.mlCount,
                            a.baselineCount,
                            BigDecimal.valueOf(avgDaily).setScale(2, RoundingMode.HALF_UP),
                            BigDecimal.valueOf(a.sumTotalDemand).setScale(1, RoundingMode.HALF_UP)
                    );
                })
                .toList();

        List<ReplenishmentRecommendation> recs = replenishmentRepository.findAllByOrderByUpdatedAtDescIdDesc();
        Map<String, Long> repStatusCounts = new LinkedHashMap<>();
        Map<String, Long> repPriorityCounts = new LinkedHashMap<>();
        for (ReplenishmentStatus st : ReplenishmentStatus.values()) {
            repStatusCounts.put(st.name(), 0L);
        }
        for (var pr : com.nisatsama.shelfsense.replenishment.ReplenishmentPriority.values()) {
            repPriorityCounts.put(pr.name(), 0L);
        }
        for (ReplenishmentRecommendation r : recs) {
            repStatusCounts.merge(r.getStatus().name(), 1L, Long::sum);
            repPriorityCounts.merge(r.getPriority().name(), 1L, Long::sum);
        }
        List<NamedCount> replenishmentByStatus = repStatusCounts.entrySet().stream()
                .map(e -> new NamedCount(e.getKey(), e.getValue()))
                .toList();
        List<NamedCount> replenishmentByPriority = repPriorityCounts.entrySet().stream()
                .map(e -> new NamedCount(e.getKey(), e.getValue()))
                .toList();

        return new DashboardAnalyticsResponse(
                inventoryByCategory,
                stockHealthDistribution,
                inventoryByLocation,
                recentDemandTrends,
                forecastByCategory,
                mlCount,
                baselineCount,
                latestMlModelVersion,
                replenishmentByStatus,
                replenishmentByPriority
        );
    }

    private static class CategoryAccumulator {
        final Set<Long> productIds = new HashSet<>();
        long totalUnits = 0;
        long availableUnits = 0;
        BigDecimal inventoryValue = BigDecimal.ZERO;
    }

    private static class LocationAccumulator {
        final Location location;
        long totalUnits = 0;
        long availableUnits = 0;
        long reservedUnits = 0;
        BigDecimal inventoryValue = BigDecimal.ZERO;

        LocationAccumulator(Location location) {
            this.location = location;
        }
    }

    private static class ForecastCategoryAccumulator {
        long totalCount = 0;
        long mlCount = 0;
        long baselineCount = 0;
        double sumDailyDemand = 0.0;
        double sumTotalDemand = 0.0;
    }

    public record DashboardSummaryResponse(
            long totalProducts,
            long totalLocations,
            long totalInventoryUnits,
            long totalReservedUnits,
            long totalAvailableUnits,
            BigDecimal totalInventoryValue,
            long lowStockItems,
            long criticalStockItems,
            long outOfStockItems,
            long activeReservations,
            long pendingTransfers,
            long pendingPurchaseOrders,
            long pendingReplenishments,
            long totalForecasts,
            long forecastedSeriesCount,
            double forecastCoveragePct
    ) {
    }

    public record CategoryInventoryBreakdown(
            String category,
            int productCount,
            long totalUnits,
            long availableUnits,
            BigDecimal inventoryValue
    ) {
    }

    public record StockHealthBucket(String status, String label, long count) {
    }

    public record LocationInventoryBreakdown(
            Long locationId,
            String locationCode,
            String locationName,
            String locationType,
            long totalUnits,
            long availableUnits,
            long reservedUnits,
            BigDecimal inventoryValue
    ) {
    }

    public record DemandTrendPoint(LocalDate date, long unitsSold, BigDecimal revenue) {
    }

    public record ForecastCategoryOverview(
            String category,
            long forecastCount,
            long mlForecastCount,
            long baselineForecastCount,
            BigDecimal avgDailyDemand,
            BigDecimal totalPredictedDemand
    ) {
    }

    public record NamedCount(String name, long count) {
    }

    public record DashboardAnalyticsResponse(
            List<CategoryInventoryBreakdown> inventoryByCategory,
            List<StockHealthBucket> stockHealthDistribution,
            List<LocationInventoryBreakdown> inventoryByLocation,
            List<DemandTrendPoint> recentDemandTrends,
            List<ForecastCategoryOverview> forecastByCategory,
            long mlForecastCount,
            long baselineForecastCount,
            String latestMlModelVersion,
            List<NamedCount> replenishmentByStatus,
            List<NamedCount> replenishmentByPriority
    ) {
    }
}

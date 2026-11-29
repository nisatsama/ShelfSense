package com.nisatsama.shelfsense.demo;

import com.nisatsama.shelfsense.forecast.DemandObservationRepository;
import com.nisatsama.shelfsense.inventory.Inventory;
import com.nisatsama.shelfsense.inventory.InventoryRepository;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.product.Product;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Array;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Generates deterministic, temporally consistent 210-day (7-month) daily historical demand observations
 * across store inventory pairs using PostgreSQL array UNNEST bulk inserts for sub-second idempotent seeding.
 */
@Service
public class DemoHistoricalDemandSeeder {

    public static final int HISTORY_DAYS = 210;
    public static final int TARGET_SERIES_COUNT = 140;
    private static final int SQL_BATCH_SIZE = 10000;

    private final DemandObservationRepository observationRepository;
    private final InventoryRepository inventoryRepository;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public DemoHistoricalDemandSeeder(
            DemandObservationRepository observationRepository,
            InventoryRepository inventoryRepository,
            JdbcTemplate jdbcTemplate,
            Clock clock
    ) {
        this.observationRepository = observationRepository;
        this.inventoryRepository = inventoryRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    public int seedHistoricalDemand(Map<String, Product> productsBySku, Map<String, Location> locationsByCode) {
        long existingCount = observationRepository.count();
        if (existingCount >= (long) HISTORY_DAYS * TARGET_SERIES_COUNT) {
            return 0;
        }

        List<DemoCatalogData.ProductSpec> productSpecs = DemoCatalogData.products();
        Map<String, Double> locationScales = DemoCatalogData.locations().stream()
                .collect(java.util.stream.Collectors.toMap(
                        DemoCatalogData.LocationSpec::code,
                        DemoCatalogData.LocationSpec::demandScale
                ));

        Set<String> inventoryPairs = inventoryRepository.findAllByOrderByIdAsc().stream()
                .map(inv -> inv.getProduct().getId() + ":" + inv.getLocation().getId())
                .collect(Collectors.toSet());

        List<String> categoryOrder = productSpecs.stream()
                .map(DemoCatalogData.ProductSpec::category)
                .distinct()
                .toList();
        List<String> storeOrder = DemoCatalogData.locations().stream()
                .filter(loc -> loc.type() == LocationType.STORE && locationsByCode.containsKey(loc.code()))
                .map(DemoCatalogData.LocationSpec::code)
                .toList();

        // Build ordered candidate series per (category, store) bucket so round-robin selection
        // balances all 4 stores (CA_1, CA_2, CA_3, TX_1) and all 6 retail categories.
        Map<String, List<SeriesInput>> buckets = new java.util.LinkedHashMap<>();
        for (String cat : categoryOrder) {
            for (String storeCode : storeOrder) {
                buckets.put(cat + ":" + storeCode, new ArrayList<>());
            }
        }

        for (DemoCatalogData.ProductSpec prodSpec : productSpecs) {
            Product product = productsBySku.get(prodSpec.sku());
            if (product == null) {
                continue;
            }
            for (String storeCode : storeOrder) {
                Location location = locationsByCode.get(storeCode);
                if (location != null && inventoryPairs.contains(product.getId() + ":" + location.getId())) {
                    buckets.get(prodSpec.category() + ":" + storeCode).add(new SeriesInput(
                            product,
                            location,
                            prodSpec.baseDailyDemand() * locationScales.getOrDefault(location.getCode(), 1.0)
                    ));
                }
            }
        }

        List<SeriesInput> chosenSeries = new ArrayList<>(TARGET_SERIES_COUNT);
        int round = 0;
        boolean addedInRound = true;
        while (chosenSeries.size() < TARGET_SERIES_COUNT && addedInRound) {
            addedInRound = false;
            for (String cat : categoryOrder) {
                for (String storeCode : storeOrder) {
                    if (chosenSeries.size() >= TARGET_SERIES_COUNT) {
                        break;
                    }
                    List<SeriesInput> bucket = buckets.get(cat + ":" + storeCode);
                    if (round < bucket.size()) {
                        chosenSeries.add(bucket.get(round));
                        addedInRound = true;
                    }
                }
            }
            round++;
        }

        if (chosenSeries.isEmpty()) {
            return 0;
        }

        LocalDate today = LocalDate.now(clock);
        LocalDate startDate = today.minusDays(HISTORY_DAYS);
        List<Object[]> batchArgs = new ArrayList<>(SQL_BATCH_SIZE);
        int insertedTotal = 0;

        for (SeriesInput series : chosenSeries) {
            long pairSeed = (series.product().getSku() + "@" + series.location().getCode()).hashCode() ^ 20261129L;
            Random rng = new Random(pairSeed);
            double phaseShift = (rng.nextDouble() * Math.PI * 2.0);
            double trendSlope = (rng.nextDouble() - 0.35) * 0.18; // subtle organic drift over 7 months
            BigDecimal unitPrice = series.product().getUnitPrice();

            for (int day = 0; day < HISTORY_DAYS; day++) {
                LocalDate date = startDate.plusDays(day);
                int units = computeDailyUnits(
                        series.baseRate(),
                        day,
                        date,
                        series.location().getCode(),
                        phaseShift,
                        trendSlope,
                        rng
                );
                BigDecimal revenue = unitPrice.multiply(BigDecimal.valueOf(units)).setScale(2, RoundingMode.HALF_UP);

                batchArgs.add(new Object[]{
                        series.product().getId(),
                        series.location().getId(),
                        Date.valueOf(date),
                        units,
                        unitPrice,
                        revenue
                });

                if (batchArgs.size() >= SQL_BATCH_SIZE) {
                    insertedTotal += flushBatch(batchArgs);
                }
            }
        }
        if (!batchArgs.isEmpty()) {
            insertedTotal += flushBatch(batchArgs);
        }
        return insertedTotal;
    }

    private int flushBatch(List<Object[]> batchArgs) {
        int n = batchArgs.size();
        Long[] productIds = new Long[n];
        Long[] locationIds = new Long[n];
        Date[] dates = new Date[n];
        Integer[] units = new Integer[n];
        BigDecimal[] unitPrices = new BigDecimal[n];
        BigDecimal[] revenues = new BigDecimal[n];
        for (int i = 0; i < n; i++) {
            Object[] row = batchArgs.get(i);
            productIds[i] = (Long) row[0];
            locationIds[i] = (Long) row[1];
            dates[i] = (Date) row[2];
            units[i] = (Integer) row[3];
            unitPrices[i] = (BigDecimal) row[4];
            revenues[i] = (BigDecimal) row[5];
        }
        Integer inserted = jdbcTemplate.execute((java.sql.Connection conn) -> {
            String sql = """
                    INSERT INTO demand_observations
                        (product_id, location_id, observation_date, units_sold, unit_price, revenue, source)
                    SELECT p_id, l_id, obs_dt, qty, price, rev, 'DEMO_HISTORY'
                    FROM unnest(?::bigint[], ?::bigint[], ?::date[], ?::integer[], ?::numeric[], ?::numeric[])
                        AS t(p_id, l_id, obs_dt, qty, price, rev)
                    ON CONFLICT (product_id, location_id, observation_date) DO NOTHING
                    """;
            Array pArr = conn.createArrayOf("bigint", productIds);
            Array lArr = conn.createArrayOf("bigint", locationIds);
            Array dArr = conn.createArrayOf("date", dates);
            Array uArr = conn.createArrayOf("integer", units);
            Array prArr = conn.createArrayOf("numeric", unitPrices);
            Array rArr = conn.createArrayOf("numeric", revenues);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setArray(1, pArr);
                ps.setArray(2, lArr);
                ps.setArray(3, dArr);
                ps.setArray(4, uArr);
                ps.setArray(5, prArr);
                ps.setArray(6, rArr);
                return ps.executeUpdate();
            } finally {
                pArr.free();
                lArr.free();
                dArr.free();
                uArr.free();
                prArr.free();
                rArr.free();
            }
        });
        batchArgs.clear();
        return inserted != null ? inserted : 0;
    }

    static int computeDailyUnits(
            double baseRate,
            int dayIndex,
            LocalDate date,
            String locationCode,
            double phaseShift,
            double trendSlope,
            Random rng
    ) {
        DayOfWeek dow = date.getDayOfWeek();
        double weekdayMult = switch (dow) {
            case FRIDAY -> 1.18;
            case SATURDAY -> 1.32;
            case SUNDAY -> 1.24;
            case MONDAY -> 0.90;
            default -> 0.96;
        };
        double snapBoost = M5SnapSchedule.isSnapActive(locationCode, date) ? 1.09 : 0.97;
        double seasonalWave = 1.0 + 0.15 * Math.sin((2.0 * Math.PI * dayIndex / 90.0) + phaseShift);
        double trendMult = 1.0 + trendSlope * ((double) dayIndex / HISTORY_DAYS);

        double expected = Math.max(0.2, baseRate * weekdayMult * snapBoost * seasonalWave * trendMult);
        double noisy = expected + rng.nextGaussian() * Math.max(0.55, Math.sqrt(expected) * 0.72);
        return Math.max(0, (int) Math.round(noisy));
    }

    private record SeriesInput(Product product, Location location, double baseRate) {
    }
}

package com.nisatsama.shelfsense.forecast;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/demand-history")
public class DemandHistoryController {

    private final DemandObservationRepository observationRepository;

    public DemandHistoryController(DemandObservationRepository observationRepository) {
        this.observationRepository = observationRepository;
    }

    @GetMapping("/series")
    public DemandSeriesResponse series(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "DAILY") String granularity
    ) {
        String normalizedCategory = (category == null || category.isBlank()) ? null : category.trim().toUpperCase();
        String normalizedGranularity = "WEEKLY".equalsIgnoreCase(granularity) ? "WEEKLY" : "DAILY";

        List<DemandObservationRepository.DailyAggregateProjection> dailyRows =
                observationRepository.findDailyAggregates(productId, locationId, normalizedCategory, from, to);

        List<RawBucket> buckets = "WEEKLY".equals(normalizedGranularity)
                ? aggregateWeekly(dailyRows)
                : dailyRows.stream()
                        .map(r -> new RawBucket(
                                r.getObservationDate(),
                                r.getUnitsSold() != null ? r.getUnitsSold() : 0L,
                                r.getRevenue() != null ? r.getRevenue() : BigDecimal.ZERO
                        ))
                        .toList();

        List<DemandPoint> points = new ArrayList<>(buckets.size());
        long totalUnits = 0L;
        BigDecimal totalRevenue = BigDecimal.ZERO;

        for (int i = 0; i < buckets.size(); i++) {
            RawBucket b = buckets.get(i);
            totalUnits += b.units();
            totalRevenue = totalRevenue.add(b.revenue());

            int windowStart = Math.max(0, i - 6);
            long sumWindow = 0L;
            for (int w = windowStart; w <= i; w++) {
                sumWindow += buckets.get(w).units();
            }
            double ma7 = (double) sumWindow / (i - windowStart + 1);
            points.add(new DemandPoint(
                    b.date(),
                    b.units(),
                    b.revenue().setScale(2, RoundingMode.HALF_UP),
                    BigDecimal.valueOf(ma7).setScale(2, RoundingMode.HALF_UP)
            ));
        }

        LocalDate actualFrom = dailyRows.isEmpty() ? from : dailyRows.getFirst().getObservationDate();
        LocalDate actualTo = dailyRows.isEmpty() ? to : dailyRows.getLast().getObservationDate();
        int observationDays = dailyRows.size();
        BigDecimal avgDaily = observationDays > 0
                ? BigDecimal.valueOf((double) totalUnits / observationDays).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        return new DemandSeriesResponse(
                normalizedGranularity,
                actualFrom,
                actualTo,
                totalUnits,
                totalRevenue.setScale(2, RoundingMode.HALF_UP),
                avgDaily,
                observationDays,
                points
        );
    }

    @GetMapping("/category-summary")
    public List<CategoryDemandSummary> categorySummary(
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        List<DemandObservationRepository.CategoryAggregateProjection> rows =
                observationRepository.findCategoryAggregates(locationId, from, to);

        long grandTotalUnits = rows.stream()
                .mapToLong(r -> r.getUnitsSold() != null ? r.getUnitsSold() : 0L)
                .sum();

        return rows.stream().map(r -> {
            long units = r.getUnitsSold() != null ? r.getUnitsSold() : 0L;
            BigDecimal revenue = r.getRevenue() != null ? r.getRevenue() : BigDecimal.ZERO;
            long seriesCount = r.getSeriesCount() != null ? r.getSeriesCount() : 0L;
            double sharePct = grandTotalUnits > 0
                    ? BigDecimal.valueOf((units * 100.0) / grandTotalUnits).setScale(1, RoundingMode.HALF_UP).doubleValue()
                    : 0.0;
            return new CategoryDemandSummary(
                    r.getCategory(),
                    units,
                    revenue.setScale(2, RoundingMode.HALF_UP),
                    seriesCount,
                    sharePct
            );
        }).toList();
    }

    @GetMapping("/coverage")
    public DemandCoverageResponse coverage() {
        DemandObservationRepository.SeriesCoverageProjection summary = observationRepository.findCoverageSummary();
        List<SeriesPairDto> pairs = observationRepository.findDistinctSeriesPairs().stream()
                .map(p -> new SeriesPairDto(p.getProductId(), p.getLocationId()))
                .toList();

        return new DemandCoverageResponse(
                summary != null ? summary.getEarliestDate() : null,
                summary != null ? summary.getLatestDate() : null,
                summary != null && summary.getTotalObservations() != null ? summary.getTotalObservations() : 0L,
                summary != null && summary.getDistinctProducts() != null ? summary.getDistinctProducts() : 0L,
                summary != null && summary.getDistinctLocations() != null ? summary.getDistinctLocations() : 0L,
                pairs.size(),
                pairs
        );
    }

    private List<RawBucket> aggregateWeekly(List<DemandObservationRepository.DailyAggregateProjection> dailyRows) {
        Map<LocalDate, long[]> unitSums = new LinkedHashMap<>();
        Map<LocalDate, BigDecimal> revSums = new LinkedHashMap<>();
        for (DemandObservationRepository.DailyAggregateProjection row : dailyRows) {
            LocalDate weekStart = row.getObservationDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            unitSums.computeIfAbsent(weekStart, k -> new long[]{0L})[0] += row.getUnitsSold() != null ? row.getUnitsSold() : 0L;
            BigDecimal rev = row.getRevenue() != null ? row.getRevenue() : BigDecimal.ZERO;
            revSums.merge(weekStart, rev, BigDecimal::add);
        }
        List<RawBucket> result = new ArrayList<>(unitSums.size());
        for (Map.Entry<LocalDate, long[]> entry : unitSums.entrySet()) {
            LocalDate wk = entry.getKey();
            result.add(new RawBucket(wk, entry.getValue()[0], revSums.getOrDefault(wk, BigDecimal.ZERO)));
        }
        return result;
    }

    private record RawBucket(LocalDate date, long units, BigDecimal revenue) {
    }

    public record DemandPoint(LocalDate date, long unitsSold, BigDecimal revenue, BigDecimal movingAverage7) {
    }

    public record DemandSeriesResponse(
            String granularity,
            LocalDate fromDate,
            LocalDate toDate,
            long totalUnits,
            BigDecimal totalRevenue,
            BigDecimal avgDailyUnits,
            int observationDays,
            List<DemandPoint> series
    ) {
    }

    public record CategoryDemandSummary(
            String category,
            long totalUnits,
            BigDecimal totalRevenue,
            long seriesCount,
            double sharePct
    ) {
    }

    public record SeriesPairDto(Long productId, Long locationId) {
    }

    public record DemandCoverageResponse(
            LocalDate earliestDate,
            LocalDate latestDate,
            long totalObservations,
            long distinctProducts,
            long distinctLocations,
            int totalSeries,
            List<SeriesPairDto> availableSeries
    ) {
    }
}

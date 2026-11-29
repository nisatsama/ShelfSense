package com.nisatsama.shelfsense.demo;

import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.forecast.DemandObservation;
import com.nisatsama.shelfsense.forecast.DemandObservationRepository;
import com.nisatsama.shelfsense.forecast.ForecastProvisioningRun;
import com.nisatsama.shelfsense.forecast.ForecastProvisioningRunRepository;
import com.nisatsama.shelfsense.forecast.MlServiceClient;
import com.nisatsama.shelfsense.forecast.MlServiceUnavailableException;
import com.nisatsama.shelfsense.forecast.dto.ForecastResponse;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.product.Product;
import com.nisatsama.shelfsense.product.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Generates and persists real FastAPI ML model predictions and explicit statistical baselines
 * from historical demand observations during trusted server-side provisioning or admin retry.
 * Never fabricates ML predictions when the ML service is unavailable.
 */
@Service
public class DemoForecastProvisioningService {

    public static final String ML_SOURCE = "ML_SERVICE";
    public static final String BASELINE_SOURCE = "STATISTICAL_BASELINE";
    public static final String BASELINE_MODEL_VERSION = "ma28-baseline";
    public static final int DEFAULT_DEMO_HORIZON_DAYS = 28;
    private static final int HISTORY_WINDOW_DAYS = 60;
    private static final int BATCH_SIZE = 20;
    private static final int TARGET_ML_SERIES = 60;
    private static final int TARGET_BASELINE_SERIES = 8;

    private static final Logger log = LoggerFactory.getLogger(DemoForecastProvisioningService.class);

    private final DemandObservationRepository observationRepository;
    private final DemandForecastRepository forecastRepository;
    private final ForecastProvisioningRunRepository runRepository;
    private final ProductRepository productRepository;
    private final LocationRepository locationRepository;
    private final MlServiceClient mlServiceClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DemoForecastProvisioningService(
            DemandObservationRepository observationRepository,
            DemandForecastRepository forecastRepository,
            ForecastProvisioningRunRepository runRepository,
            ProductRepository productRepository,
            LocationRepository locationRepository,
            MlServiceClient mlServiceClient,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.observationRepository = observationRepository;
        this.forecastRepository = forecastRepository;
        this.runRepository = runRepository;
        this.productRepository = productRepository;
        this.locationRepository = locationRepository;
        this.mlServiceClient = mlServiceClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public ForecastProvisioningRun provisionDemoForecasts(String triggeredBy) {
        List<DemandObservationRepository.SeriesPairProjection> allPairs = observationRepository.findDistinctSeriesPairs();
        if (allPairs.isEmpty()) {
            return recordRun(ForecastProvisioningRun.RunStatus.FAILED, null, 0, 0, 0,
                    "No historical demand observations available to build forecast inputs.", triggeredBy);
        }

        Map<Long, Product> productsById = productRepository.findAll().stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, Location> locationsById = locationRepository.findAll().stream()
                .collect(Collectors.toMap(Location::getId, Function.identity()));

        List<DemandForecast> existingForecasts = forecastRepository.findAll();
        Set<String> existingKeys = new HashSet<>();
        String latestMlVersion = null;
        for (DemandForecast df : existingForecasts) {
            existingKeys.add(df.getProduct().getId() + ":" + df.getLocation().getId() + ":" + df.getSource());
            if (ML_SOURCE.equals(df.getSource()) && latestMlVersion == null) {
                latestMlVersion = df.getModelVersion();
            }
        }

        List<SeriesTarget> storeTargets = selectStoreTargets(allPairs, productsById, locationsById);

        // Stratified selection policy:
        // 1. Select up to TARGET_ML_SERIES (60) series balanced across all retail categories and store locations.
        // 2. Select up to TARGET_BASELINE_SERIES (8) strictly disjoint series (never overlapping ML pairs)
        //    so STATISTICAL_BASELINE benchmarks remain separate and deduplicated from ML_SERVICE predictions.
        List<SeriesTarget> selectedMlTargets = selectBalancedTargets(
                storeTargets,
                TARGET_ML_SERIES,
                existingKeys,
                BASELINE_SOURCE,
                Set.of()
        );
        Set<String> selectedMlPairKeys = selectedMlTargets.stream()
                .map(DemoForecastProvisioningService::pairKey)
                .collect(Collectors.toSet());

        List<SeriesTarget> selectedBaselineTargets = selectBalancedTargets(
                storeTargets,
                TARGET_BASELINE_SERIES,
                existingKeys,
                ML_SOURCE,
                selectedMlPairKeys
        );

        List<SeriesTarget> missingBaselines = selectedBaselineTargets.stream()
                .filter(t -> !existingKeys.contains(pairKey(t) + ":" + BASELINE_SOURCE))
                .toList();
        List<SeriesTarget> missingMl = selectedMlTargets.stream()
                .filter(t -> !existingKeys.contains(pairKey(t) + ":" + ML_SOURCE))
                .toList();

        Map<String, List<Double>> recentBySeries = (!missingBaselines.isEmpty() || !missingMl.isEmpty())
                ? loadRecentSeriesMap()
                : Map.of();

        seedStatisticalBaselines(missingBaselines, recentBySeries);

        if (missingMl.isEmpty()) {
            Optional<ForecastProvisioningRun> latest = runRepository.findTopByOrderByStartedAtDescIdDesc();
            if (latest.isPresent() && latest.get().getStatus() == ForecastProvisioningRun.RunStatus.SUCCESS) {
                return latest.get();
            }
            return recordRun(ForecastProvisioningRun.RunStatus.SUCCESS, latestMlVersion,
                    0, 0, 0, null, triggeredBy);
        }

        int succeeded = 0;
        int failed = 0;
        String detectedVersion = latestMlVersion;
        String lastError = null;

        for (int start = 0; start < missingMl.size(); start += BATCH_SIZE) {
            List<SeriesTarget> chunk = missingMl.subList(start, Math.min(start + BATCH_SIZE, missingMl.size()));
            List<MlServiceClient.MlPredictionPayload> payloads = new ArrayList<>(chunk.size());

            for (SeriesTarget target : chunk) {
                List<Double> history = recentBySeries.getOrDefault(
                        target.product().getId() + ":" + target.location().getId(),
                        List.of()
                );
                payloads.add(new MlServiceClient.MlPredictionPayload(
                        target.product().getSku(),
                        target.location().getCode(),
                        target.product().getCategory(),
                        DEFAULT_DEMO_HORIZON_DAYS,
                        target.product().getUnitPrice().doubleValue(),
                        history
                ));
            }

            try {
                List<MlServiceClient.MlPredictionResult> results = mlServiceClient.predictBatch(payloads);
                if (results == null || results.size() != chunk.size()) {
                    throw new MlServiceUnavailableException(
                            "ML batch service returned incomplete predictions (expected "
                                    + chunk.size() + ", got " + (results == null ? 0 : results.size()) + ")."
                    );
                }
                LocalDateTime generatedAt = LocalDateTime.now(clock);
                List<DemandForecast> toSave = new ArrayList<>(chunk.size());
                for (int i = 0; i < chunk.size(); i++) {
                    SeriesTarget target = chunk.get(i);
                    MlServiceClient.MlPredictionResult res = results.get(i);
                    detectedVersion = res.model_version();
                    toSave.add(buildMlForecastEntity(target.product(), target.location(), res, generatedAt));
                }
                forecastRepository.saveAllAndFlush(toSave);
                succeeded += toSave.size();
            } catch (MlServiceUnavailableException ex) {
                failed += missingMl.size() - start;
                lastError = ex.getMessage();
                log.warn("ML batch forecast provisioning unavailable after {}/{} series: {}",
                        succeeded, missingMl.size(), lastError);
                break;
            }
        }

        ForecastProvisioningRun.RunStatus status = (failed == 0)
                ? ForecastProvisioningRun.RunStatus.SUCCESS
                : (succeeded > 0 ? ForecastProvisioningRun.RunStatus.PARTIAL : ForecastProvisioningRun.RunStatus.UNAVAILABLE);

        return recordRun(status, detectedVersion, missingMl.size(), succeeded, failed, lastError, triggeredBy);
    }

    private List<SeriesTarget> selectStoreTargets(
            List<DemandObservationRepository.SeriesPairProjection> pairs,
            Map<Long, Product> productsById,
            Map<Long, Location> locationsById
    ) {
        List<SeriesTarget> targets = new ArrayList<>();
        Set<String> seenPairs = new HashSet<>();
        for (DemandObservationRepository.SeriesPairProjection pair : pairs) {
            Product p = productsById.get(pair.getProductId());
            Location l = locationsById.get(pair.getLocationId());
            if (p != null && l != null && l.getType() == LocationType.STORE) {
                String key = p.getId() + ":" + l.getId();
                if (seenPairs.add(key)) {
                    targets.add(new SeriesTarget(p, l));
                }
            }
        }
        return targets;
    }

    /**
     * Deterministically selects up to {@code targetCount} store targets balanced across all product
     * categories and store locations, excluding pairs claimed by an alternate source or excluded set.
     */
    private List<SeriesTarget> selectBalancedTargets(
            List<SeriesTarget> candidates,
            int targetCount,
            Set<String> existingKeys,
            String conflictingSource,
            Set<String> excludedPairKeys
    ) {
        List<SeriesTarget> eligible = candidates.stream()
                .filter(t -> !excludedPairKeys.contains(pairKey(t)))
                .filter(t -> !existingKeys.contains(pairKey(t) + ":" + conflictingSource))
                .sorted(java.util.Comparator
                        .comparing((SeriesTarget t) -> t.product().getCategory())
                        .thenComparing(t -> t.location().getCode())
                        .thenComparing(t -> t.product().getId()))
                .toList();

        List<SeriesTarget> chosen = new ArrayList<>(Math.min(targetCount, eligible.size()));
        Set<String> pickedKeys = new HashSet<>();
        Map<String, Integer> categoryCounts = new HashMap<>();
        Map<String, Integer> storeCounts = new HashMap<>();

        while (chosen.size() < targetCount && pickedKeys.size() < eligible.size()) {
            SeriesTarget best = null;
            int bestCatCount = Integer.MAX_VALUE;
            int bestStoreCount = Integer.MAX_VALUE;

            for (SeriesTarget candidate : eligible) {
                String key = pairKey(candidate);
                if (pickedKeys.contains(key)) {
                    continue;
                }
                int catCount = categoryCounts.getOrDefault(candidate.product().getCategory(), 0);
                int storeCount = storeCounts.getOrDefault(candidate.location().getCode(), 0);
                if (catCount < bestCatCount || (catCount == bestCatCount && storeCount < bestStoreCount)) {
                    best = candidate;
                    bestCatCount = catCount;
                    bestStoreCount = storeCount;
                }
            }

            if (best == null) {
                break;
            }
            chosen.add(best);
            pickedKeys.add(pairKey(best));
            categoryCounts.merge(best.product().getCategory(), 1, Integer::sum);
            storeCounts.merge(best.location().getCode(), 1, Integer::sum);
        }
        return chosen;
    }

    private static String pairKey(SeriesTarget target) {
        return target.product().getId() + ":" + target.location().getId();
    }

    private void seedStatisticalBaselines(
            List<SeriesTarget> baselineTargets,
            Map<String, List<Double>> recentBySeries
    ) {
        if (baselineTargets.isEmpty()) {
            return;
        }
        LocalDate startDate = LocalDate.now(clock).plusDays(1);
        LocalDateTime generatedAt = LocalDateTime.now(clock);
        List<DemandForecast> toSave = new ArrayList<>(baselineTargets.size());

        for (SeriesTarget target : baselineTargets) {
            List<Double> recent = recentBySeries.getOrDefault(
                    target.product().getId() + ":" + target.location().getId(),
                    List.of()
            );
            if (recent.isEmpty()) {
                continue;
            }
            int window = Math.min(28, recent.size());
            double ma28 = recent.subList(recent.size() - window, recent.size()).stream()
                    .mapToDouble(Double::doubleValue)
                    .average()
                    .orElse(0.0);
            double roundedDaily = BigDecimal.valueOf(ma28).setScale(2, RoundingMode.HALF_UP).doubleValue();
            List<ForecastResponse.DailyPrediction> breakdown = new ArrayList<>(DEFAULT_DEMO_HORIZON_DAYS);
            for (int day = 0; day < DEFAULT_DEMO_HORIZON_DAYS; day++) {
                breakdown.add(new ForecastResponse.DailyPrediction(day + 1, startDate.plusDays(day).toString(), roundedDaily));
            }

            DemandForecast df = new DemandForecast();
            df.setProduct(target.product());
            df.setLocation(target.location());
            df.setHorizonDays(DEFAULT_DEMO_HORIZON_DAYS);
            df.setPredictedDailyDemand(BigDecimal.valueOf(ma28).setScale(4, RoundingMode.HALF_UP));
            df.setPredictedTotalDemand(BigDecimal.valueOf(ma28 * DEFAULT_DEMO_HORIZON_DAYS).setScale(4, RoundingMode.HALF_UP));
            df.setModelVersion(BASELINE_MODEL_VERSION);
            df.setSource(BASELINE_SOURCE);
            df.setGeneratedAt(generatedAt);
            df.setDailyBreakdownJson(serializeBreakdown(breakdown));
            toSave.add(df);
        }
        if (!toSave.isEmpty()) {
            forecastRepository.saveAllAndFlush(toSave);
        }
    }

    private Map<String, List<Double>> loadRecentSeriesMap() {
        LocalDate cutoff = LocalDate.now(clock).minusDays(HISTORY_WINDOW_DAYS + 2);
        List<DemandObservation> rows = observationRepository.findAllSince(cutoff);
        Map<String, List<Double>> grouped = new HashMap<>();
        for (DemandObservation obs : rows) {
            String key = obs.getProduct().getId() + ":" + obs.getLocation().getId();
            grouped.computeIfAbsent(key, k -> new ArrayList<>(HISTORY_WINDOW_DAYS)).add((double) obs.getUnitsSold());
        }
        for (Map.Entry<String, List<Double>> e : grouped.entrySet()) {
            List<Double> list = e.getValue();
            if (list.size() > HISTORY_WINDOW_DAYS) {
                e.setValue(list.subList(list.size() - HISTORY_WINDOW_DAYS, list.size()));
            }
        }
        return grouped;
    }

    private DemandForecast buildMlForecastEntity(
            Product product,
            Location location,
            MlServiceClient.MlPredictionResult result,
            LocalDateTime generatedAt
    ) {
        List<ForecastResponse.DailyPrediction> breakdown = result.daily_predictions() != null
                ? result.daily_predictions().stream()
                .map(p -> new ForecastResponse.DailyPrediction(p.day_offset(), p.date(), p.predicted_demand()))
                .toList()
                : List.of();

        DemandForecast df = new DemandForecast();
        df.setProduct(product);
        df.setLocation(location);
        df.setHorizonDays(result.horizon_days());
        df.setPredictedDailyDemand(BigDecimal.valueOf(result.predicted_daily_demand()).setScale(4, RoundingMode.HALF_UP));
        df.setPredictedTotalDemand(BigDecimal.valueOf(result.predicted_total_demand()).setScale(4, RoundingMode.HALF_UP));
        df.setModelVersion(result.model_version());
        df.setSource(ML_SOURCE);
        df.setGeneratedAt(generatedAt);
        df.setDailyBreakdownJson(serializeBreakdown(breakdown));
        return df;
    }

    private String serializeBreakdown(List<ForecastResponse.DailyPrediction> breakdown) {
        try {
            return objectMapper.writeValueAsString(breakdown);
        } catch (Exception ignored) {
            return "[]";
        }
    }

    private ForecastProvisioningRun recordRun(
            ForecastProvisioningRun.RunStatus status,
            String modelVersion,
            int requested,
            int succeeded,
            int failed,
            String errorMessage,
            String triggeredBy
    ) {
        ForecastProvisioningRun run = new ForecastProvisioningRun();
        run.setStatus(status);
        run.setModelVersion(modelVersion);
        run.setRequestedSeries(requested);
        run.setSucceededSeries(succeeded);
        run.setFailedSeries(failed);
        if (errorMessage != null && errorMessage.length() > 950) {
            errorMessage = errorMessage.substring(0, 950);
        }
        run.setErrorMessage(errorMessage);
        run.setTriggeredBy(triggeredBy);
        run.setStartedAt(LocalDateTime.now(clock));
        run.setCompletedAt(LocalDateTime.now(clock));
        return runRepository.saveAndFlush(run);
    }

    private String resolveLatestMlVersion() {
        return forecastRepository.findAllByOrderByGeneratedAtDescIdDesc().stream()
                .filter(f -> ML_SOURCE.equals(f.getSource()))
                .map(DemandForecast::getModelVersion)
                .findFirst()
                .orElse(null);
    }

    private record SeriesTarget(Product product, Location location) {
    }
}

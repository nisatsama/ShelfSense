package com.nisatsama.shelfsense.forecast;

import com.nisatsama.shelfsense.demo.DemoForecastProvisioningService;
import com.nisatsama.shelfsense.forecast.dto.ForecastGenerateRequest;
import com.nisatsama.shelfsense.forecast.dto.ForecastResponse;
import com.nisatsama.shelfsense.security.CurrentAccountProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/forecasts")
public class ForecastController {

    private final ForecastService forecastService;
    private final DemandForecastRepository forecastRepository;
    private final ForecastProvisioningRunRepository provisioningRunRepository;
    private final DemoForecastProvisioningService provisioningService;
    private final CurrentAccountProvider currentAccountProvider;

    public ForecastController(
            ForecastService forecastService,
            DemandForecastRepository forecastRepository,
            ForecastProvisioningRunRepository provisioningRunRepository,
            DemoForecastProvisioningService provisioningService,
            CurrentAccountProvider currentAccountProvider
    ) {
        this.forecastService = forecastService;
        this.forecastRepository = forecastRepository;
        this.provisioningRunRepository = provisioningRunRepository;
        this.provisioningService = provisioningService;
        this.currentAccountProvider = currentAccountProvider;
    }

    @GetMapping
    public List<ForecastResponse> findAll(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long locationId
    ) {
        return forecastService.findAll(productId, locationId);
    }

    @GetMapping("/model-info")
    public Map<String, Object> modelInfo() {
        return forecastService.getModelInfo();
    }

    @GetMapping("/provisioning-status")
    public ProvisioningStatusResponse provisioningStatus() {
        long mlCount = forecastRepository.countBySource(DemoForecastProvisioningService.ML_SOURCE);
        long baselineCount = forecastRepository.countBySource(DemoForecastProvisioningService.BASELINE_SOURCE);
        long totalCount = forecastRepository.count();

        ForecastProvisioningRun latest = provisioningRunRepository.findTopByOrderByStartedAtDescIdDesc().orElse(null);
        return new ProvisioningStatusResponse(
                latest != null ? latest.getStatus().name() : (mlCount > 0 ? "SUCCESS" : "NOT_RUN"),
                latest != null ? latest.getModelVersion() : null,
                latest != null ? latest.getRequestedSeries() : 0,
                latest != null ? latest.getSucceededSeries() : 0,
                latest != null ? latest.getFailedSeries() : 0,
                latest != null ? latest.getErrorMessage() : null,
                latest != null ? latest.getTriggeredBy() : null,
                latest != null ? latest.getCompletedAt() : null,
                mlCount,
                baselineCount,
                totalCount
        );
    }

    @PostMapping("/provision-demo")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> retryDemoProvisioning() {
        String actor = currentAccountProvider.hasAuthenticatedUser()
                ? currentAccountProvider.requireCurrentAccount().getLoginIdentifier()
                : "ADMIN";
        ForecastProvisioningRun run = provisioningService.provisionDemoForecasts("ADMIN_RETRY:" + actor);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", run.getStatus().name());
        result.put("modelVersion", run.getModelVersion());
        result.put("requestedSeries", run.getRequestedSeries());
        result.put("succeededSeries", run.getSucceededSeries());
        result.put("failedSeries", run.getFailedSeries());
        result.put("errorMessage", run.getErrorMessage());
        result.put("completedAt", run.getCompletedAt());
        return result;
    }

    @PostMapping("/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public ForecastResponse generate(@Valid @RequestBody ForecastGenerateRequest request) {
        return forecastService.generateForecast(request);
    }

    public record ProvisioningStatusResponse(
            String status,
            String modelVersion,
            int requestedSeries,
            int succeededSeries,
            int failedSeries,
            String errorMessage,
            String triggeredBy,
            LocalDateTime completedAt,
            long mlForecastCount,
            long baselineForecastCount,
            long totalForecastCount
    ) {
    }
}

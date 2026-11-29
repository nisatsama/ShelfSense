package com.nisatsama.shelfsense.replenishment;

import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.procurement.PurchaseOrder;
import com.nisatsama.shelfsense.procurement.PurchaseOrderRepository;
import com.nisatsama.shelfsense.replenishment.dto.ReplenishmentActionRequest;
import com.nisatsama.shelfsense.replenishment.dto.ReplenishmentGenerateRequest;
import com.nisatsama.shelfsense.replenishment.dto.ReplenishmentResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/replenishment")
public class ReplenishmentController {

    private final ReplenishmentService replenishmentService;
    private final DemandForecastRepository forecastRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;

    public ReplenishmentController(
            ReplenishmentService replenishmentService,
            DemandForecastRepository forecastRepository,
            PurchaseOrderRepository purchaseOrderRepository
    ) {
        this.replenishmentService = replenishmentService;
        this.forecastRepository = forecastRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
    }

    @GetMapping
    public List<ReplenishmentResponse> findAll(
            @RequestParam(required = false) ReplenishmentStatus status,
            @RequestParam(required = false) ReplenishmentPriority priority,
            @RequestParam(required = false) Long locationId
    ) {
        return toEnrichedResponses(replenishmentService.findAll(status, priority, locationId));
    }

    @GetMapping("/{id}")
    public ReplenishmentResponse findById(@PathVariable Long id) {
        ReplenishmentRecommendation rec = replenishmentService.findById(id);
        return toEnrichedResponses(List.of(rec)).getFirst();
    }

    @PostMapping("/generate")
    @PreAuthorize("hasRole('ADMIN')")
    public List<ReplenishmentResponse> generate(
            @Valid @RequestBody(required = false) ReplenishmentGenerateRequest request
    ) {
        Integer leadTime = request != null ? request.leadTimeDays() : null;
        Integer reviewDays = request != null ? request.reviewPeriodDays() : null;
        var fallback = request != null ? request.fallbackDailyDemand() : null;
        return toEnrichedResponses(replenishmentService.generateRecommendations(leadTime, reviewDays, fallback));
    }

    @PutMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ReplenishmentResponse approve(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ReplenishmentActionRequest request
    ) {
        Long supplierId = request != null ? request.supplierId() : null;
        String notes = request != null ? request.notes() : null;
        return toEnrichedResponses(List.of(replenishmentService.approve(id, supplierId, notes))).getFirst();
    }

    @PutMapping("/{id}/dismiss")
    @PreAuthorize("hasRole('ADMIN')")
    public ReplenishmentResponse dismiss(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ReplenishmentActionRequest request
    ) {
        String notes = request != null ? request.notes() : null;
        return toEnrichedResponses(List.of(replenishmentService.dismiss(id, notes))).getFirst();
    }

    private List<ReplenishmentResponse> toEnrichedResponses(List<ReplenishmentRecommendation> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> forecastIds = list.stream()
                .map(ReplenishmentRecommendation::getForecastId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> poIds = list.stream()
                .map(ReplenishmentRecommendation::getPurchaseOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, DemandForecast> forecastsById = forecastIds.isEmpty()
                ? Map.of()
                : forecastRepository.findAllById(forecastIds).stream()
                        .collect(Collectors.toMap(DemandForecast::getId, Function.identity()));
        Map<Long, PurchaseOrder> posById = poIds.isEmpty()
                ? Map.of()
                : purchaseOrderRepository.findAllById(poIds).stream()
                        .collect(Collectors.toMap(PurchaseOrder::getId, Function.identity()));

        return list.stream()
                .map(r -> ReplenishmentResponse.from(
                        r,
                        r.getForecastId() != null ? forecastsById.get(r.getForecastId()) : null,
                        r.getPurchaseOrderId() != null ? posById.get(r.getPurchaseOrderId()) : null
                ))
                .toList();
    }
}

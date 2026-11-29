package com.nisatsama.shelfsense.replenishment.dto;

import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.procurement.PurchaseOrder;
import com.nisatsama.shelfsense.procurement.Supplier;
import com.nisatsama.shelfsense.replenishment.ReplenishmentPriority;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendation;
import com.nisatsama.shelfsense.replenishment.ReplenishmentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ReplenishmentResponse(
        Long id,
        Long productId,
        String sku,
        String productName,
        Long locationId,
        String locationCode,
        String locationName,
        int currentOnHand,
        int reservedStock,
        int availableStock,
        int incomingStock,
        int incomingPoQuantity,
        int incomingTransferQuantity,
        BigDecimal avgDailyDemand,
        int leadTimeDays,
        int safetyStock,
        int reorderPoint,
        int targetStock,
        int recommendedQuantity,
        ReplenishmentPriority priority,
        ReplenishmentStatus status,
        Long forecastId,
        BigDecimal predictedTotalDemand,
        Integer forecastHorizonDays,
        String forecastModelVersion,
        String forecastSource,
        Long purchaseOrderId,
        String purchaseOrderNumber,
        Long preferredSupplierId,
        String preferredSupplierCode,
        String preferredSupplierName,
        Integer preferredSupplierLeadTimeDays,
        Long reviewedByAccountId,
        String notes,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ReplenishmentResponse from(ReplenishmentRecommendation r) {
        return from(r, null, null);
    }

    public static ReplenishmentResponse from(
            ReplenishmentRecommendation r,
            DemandForecast forecast,
            PurchaseOrder po
    ) {
        Supplier supplier = r.getPreferredSupplier() != null
                ? r.getPreferredSupplier()
                : r.getProduct().getPreferredSupplier();
        return new ReplenishmentResponse(
                r.getId(),
                r.getProduct().getId(),
                r.getProduct().getSku(),
                r.getProduct().getName(),
                r.getLocation().getId(),
                r.getLocation().getCode(),
                r.getLocation().getName(),
                r.getCurrentOnHand(),
                r.getReservedStock(),
                r.getAvailableStock(),
                r.getIncomingStock(),
                r.getIncomingPoQuantity(),
                r.getIncomingTransferQuantity(),
                r.getAvgDailyDemand(),
                r.getLeadTimeDays(),
                r.getSafetyStock(),
                r.getReorderPoint(),
                r.getTargetStock(),
                r.getRecommendedQuantity(),
                r.getPriority(),
                r.getStatus(),
                r.getForecastId(),
                forecast != null ? forecast.getPredictedTotalDemand() : null,
                forecast != null ? forecast.getHorizonDays() : null,
                forecast != null ? forecast.getModelVersion() : null,
                forecast != null ? forecast.getSource() : null,
                r.getPurchaseOrderId(),
                po != null ? po.getPoNumber() : null,
                supplier != null ? supplier.getId() : null,
                supplier != null ? supplier.getCode() : null,
                supplier != null ? supplier.getName() : null,
                supplier != null ? supplier.getLeadTimeDays() : null,
                r.getReviewedByAccountId(),
                r.getNotes(),
                r.getCreatedAt(),
                r.getUpdatedAt()
        );
    }
}

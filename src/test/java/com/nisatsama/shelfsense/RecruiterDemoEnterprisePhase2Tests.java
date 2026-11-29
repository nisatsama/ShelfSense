package com.nisatsama.shelfsense;

import com.jayway.jsonpath.JsonPath;
import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.demo.DemoCatalogData;
import com.nisatsama.shelfsense.demo.DemoDataSeeder;
import com.nisatsama.shelfsense.demo.DemoForecastProvisioningService;
import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.forecast.DemandObservationRepository;
import com.nisatsama.shelfsense.forecast.ForecastProvisioningRun;
import com.nisatsama.shelfsense.forecast.ForecastProvisioningRunRepository;
import com.nisatsama.shelfsense.forecast.MlServiceClient;
import com.nisatsama.shelfsense.forecast.MlServiceUnavailableException;
import com.nisatsama.shelfsense.inventory.Inventory;
import com.nisatsama.shelfsense.inventory.InventoryRepository;
import com.nisatsama.shelfsense.inventory.InventoryTransaction;
import com.nisatsama.shelfsense.inventory.InventoryTransactionRepository;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.procurement.GoodsReceiptRepository;
import com.nisatsama.shelfsense.procurement.PurchaseOrderRepository;
import com.nisatsama.shelfsense.procurement.SupplierRepository;
import com.nisatsama.shelfsense.product.ProductRepository;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendation;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendationRepository;
import com.nisatsama.shelfsense.reservation.ReservationRepository;
import com.nisatsama.shelfsense.transfer.InventoryTransferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.sun.net.httpserver.HttpServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "shelfsense.demo.enabled=true",
        "shelfsense.demo.seed-on-startup=false"
})
class RecruiterDemoEnterprisePhase2Tests {

    @Autowired MockMvc mvc;
    @Autowired DemoDataSeeder demoDataSeeder;
    @Autowired DemoForecastProvisioningService provisioningService;
    @Autowired AccountRepository accountRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ProductRepository productRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired InventoryRepository inventoryRepository;
    @Autowired InventoryTransactionRepository transactionRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired InventoryTransferRepository transferRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired GoodsReceiptRepository goodsReceiptRepository;
    @Autowired DemandObservationRepository observationRepository;
    @Autowired DemandForecastRepository forecastRepository;
    @Autowired ForecastProvisioningRunRepository runRepository;
    @Autowired ReplenishmentRecommendationRepository replenishmentRepository;

    @MockitoBean
    MlServiceClient mlServiceClient;

    @BeforeEach
    void setupDefaultHealthyBatchMock() {
        reset(mlServiceClient);
        when(mlServiceClient.getModelInfo()).thenReturn(Map.of(
                "status", "READY",
                "model_version", "shelfsense-m5-hgbr-1.0.0"
        ));
        when(mlServiceClient.predictBatch(anyList())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<MlServiceClient.MlPredictionPayload> payloads = invocation.getArgument(0);
            LocalDate start = LocalDate.now().plusDays(1);
            return payloads.stream().map(req -> {
                double recentAvg = req.recent_daily_sales() != null && !req.recent_daily_sales().isEmpty()
                        ? req.recent_daily_sales().stream().mapToDouble(Double::doubleValue).average().orElse(3.0)
                        : 3.0;
                double daily = Math.max(0.5, Math.round(recentAvg * 1.05 * 100.0) / 100.0);
                List<MlServiceClient.MlDailyPoint> points = java.util.stream.IntStream.range(0, req.horizon_days())
                        .mapToObj(d -> new MlServiceClient.MlDailyPoint(d + 1, start.plusDays(d).toString(), daily))
                        .toList();
                return new MlServiceClient.MlPredictionResult(
                        req.product_id(),
                        req.store_id(),
                        req.horizon_days(),
                        daily,
                        Math.round(daily * req.horizon_days() * 100.0) / 100.0,
                        "shelfsense-m5-hgbr-1.0.0",
                        "2026-11-29T00:00:00Z",
                        points
                );
            }).toList();
        });
    }

    @Test
    void expandedDatasetMeetsEnterpriseScaleTargetsLedgerIntegrityAndAnalyticsEndpoints() throws Exception {
        Account demoAccount = demoDataSeeder.seedDemoData();

        assertThat(DemoCatalogData.products())
                .allSatisfy(spec -> assertThat(productRepository.findBySku(spec.sku())).isPresent());
        assertThat(DemoCatalogData.locations())
                .allSatisfy(spec -> assertThat(locationRepository.findByCode(spec.code())).isPresent());
        assertThat(DemoCatalogData.suppliers())
                .allSatisfy(spec -> assertThat(supplierRepository.findByCode(spec.code())).isPresent());
        assertThat(inventoryRepository.count()).isBetween(300L, 700L);
        assertThat(reservationRepository.findByAccountIdOrderByCreatedAtDescIdDesc(demoAccount.getId()).size()).isBetween(40, 60);
        long demoTransferCount = transferRepository.findAll().stream()
                .filter(t -> t.getTransferNumber() != null && t.getTransferNumber().startsWith("DEMO-TRF-"))
                .count();
        long demoPoCount = purchaseOrderRepository.findAll().stream()
                .filter(po -> po.getPoNumber() != null && po.getPoNumber().startsWith("DEMO-PO-"))
                .count();
        long demoGrnCount = goodsReceiptRepository.findAll().stream()
                .filter(gr -> gr.getReceiptNumber() != null && gr.getReceiptNumber().startsWith("DEMO-GRN-"))
                .count();
        assertThat(demoTransferCount).isBetween(20L, 40L);
        assertThat(demoPoCount).isBetween(25L, 50L);
        assertThat(demoGrnCount).isBetween(15L, 35L);
        assertThat(replenishmentRepository.count()).isBetween(30L, 60L);

        // Historical demand: 140 series * 210 days = 29,400 observations balanced across all 4 stores and 6 categories
        assertThat(observationRepository.count()).isEqualTo(29_400L);
        var distinctSeries = observationRepository.findDistinctSeriesPairs();
        assertThat(distinctSeries).hasSize(140);
        Map<Long, com.nisatsama.shelfsense.product.Product> productsById = productRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(com.nisatsama.shelfsense.product.Product::getId, java.util.function.Function.identity()));
        Map<Long, com.nisatsama.shelfsense.location.Location> locationsById = locationRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(com.nisatsama.shelfsense.location.Location::getId, java.util.function.Function.identity()));
        Map<String, Long> obsByStore = distinctSeries.stream()
                .collect(java.util.stream.Collectors.groupingBy(p -> locationsById.get(p.getLocationId()).getCode(), java.util.stream.Collectors.counting()));
        Map<String, Long> obsByCat = distinctSeries.stream()
                .collect(java.util.stream.Collectors.groupingBy(p -> productsById.get(p.getProductId()).getCategory(), java.util.stream.Collectors.counting()));
        assertThat(obsByStore).containsOnlyKeys("CA_1", "CA_2", "CA_3", "TX_1");
        assertThat(obsByStore.values()).allSatisfy(cnt -> assertThat(cnt).isEqualTo(35L));
        assertThat(obsByCat).containsOnlyKeys("GROCERY", "BEVERAGES", "PERSONAL_CARE", "HOUSEHOLD", "ELECTRONICS", "STATIONERY");
        assertThat(obsByCat.values()).allSatisfy(cnt -> assertThat(cnt).isGreaterThanOrEqualTo(20L));
        distinctSeries.forEach(p -> assertThat(inventoryRepository.findByProductIdAndLocationId(p.getProductId(), p.getLocationId())).isPresent());

        // Real ML forecasts: 60 ML_SERVICE across all 6 categories & 4 stores + 8 disjoint STATISTICAL_BASELINE
        List<DemandForecast> allForecasts = forecastRepository.findAll();
        List<DemandForecast> mlForecasts = allForecasts.stream()
                .filter(f -> DemoForecastProvisioningService.ML_SOURCE.equals(f.getSource()))
                .toList();
        List<DemandForecast> baselineForecasts = allForecasts.stream()
                .filter(f -> DemoForecastProvisioningService.BASELINE_SOURCE.equals(f.getSource()))
                .toList();
        assertThat(mlForecasts).hasSize(60);
        assertThat(baselineForecasts).hasSize(8);

        Map<String, Long> mlByCat = mlForecasts.stream()
                .collect(java.util.stream.Collectors.groupingBy(f -> f.getProduct().getCategory(), java.util.stream.Collectors.counting()));
        Map<String, Long> mlByStore = mlForecasts.stream()
                .collect(java.util.stream.Collectors.groupingBy(f -> f.getLocation().getCode(), java.util.stream.Collectors.counting()));
        assertThat(mlByCat).containsOnlyKeys("GROCERY", "BEVERAGES", "PERSONAL_CARE", "HOUSEHOLD", "ELECTRONICS", "STATIONERY");
        assertThat(mlByCat.values()).allSatisfy(cnt -> assertThat(cnt).isEqualTo(10L));
        assertThat(mlByStore).containsOnlyKeys("CA_1", "CA_2", "CA_3", "TX_1");
        assertThat(mlByStore.values()).allSatisfy(cnt -> assertThat(cnt).isEqualTo(15L));

        java.util.Set<String> mlPairKeys = mlForecasts.stream()
                .map(f -> f.getProduct().getId() + ":" + f.getLocation().getId())
                .collect(java.util.stream.Collectors.toSet());
        java.util.Set<String> baselinePairKeys = baselineForecasts.stream()
                .map(f -> f.getProduct().getId() + ":" + f.getLocation().getId())
                .collect(java.util.stream.Collectors.toSet());
        assertThat(mlPairKeys).hasSize(60);
        assertThat(baselinePairKeys).hasSize(8);
        assertThat(mlPairKeys).doesNotContainAnyElementsOf(baselinePairKeys);

        // Repeat seeding remains strictly idempotent
        demoDataSeeder.seedDemoData();
        assertThat(observationRepository.count()).isEqualTo(29_400L);
        assertThat(forecastRepository.count()).isEqualTo(68L);

        // Ledger integrity across every inventory record
        for (Inventory inv : inventoryRepository.findAll()) {
            List<InventoryTransaction> txs = transactionRepository.findByInventoryIdOrderByCreatedAtAscIdAsc(inv.getId());
            int ledgerOnHand = txs.stream().mapToInt(InventoryTransaction::getOnHandDelta).sum();
            int ledgerReserved = txs.stream().mapToInt(InventoryTransaction::getReservedDelta).sum();
            assertThat(inv.getOnHand()).isEqualTo(ledgerOnHand);
            assertThat(inv.getReserved()).isEqualTo(ledgerReserved);
            assertThat(inv.getReserved()).isBetween(0, inv.getOnHand());
        }

        // Enriched replenishments include preferred suppliers, forecast links, and strict business-rule invariants
        List<ReplenishmentRecommendation> recs = replenishmentRepository.findAllByOrderByUpdatedAtDescIdDesc();
        assertThat(recs).anyMatch(r -> r.getPreferredSupplier() != null && r.getForecastId() != null);
        assertThat(recs).allSatisfy(r -> {
            assertThat(r.getRecommendedQuantity()).isPositive();
            assertThat(r.getAvailableStock()).isEqualTo(r.getCurrentOnHand() - r.getReservedStock());
            assertThat(r.getIncomingStock()).isEqualTo(r.getIncomingPoQuantity() + r.getIncomingTransferQuantity());
            int effectiveStock = r.getAvailableStock() + r.getIncomingStock();
            assertThat(effectiveStock).isLessThan(r.getTargetStock());
            assertThat(r.getRecommendedQuantity()).isEqualTo(r.getTargetStock() - effectiveStock);
            if (r.getStatus() == com.nisatsama.shelfsense.replenishment.ReplenishmentStatus.PENDING
                    || r.getStatus() == com.nisatsama.shelfsense.replenishment.ReplenishmentStatus.APPROVED) {
                assertThat(effectiveStock).isLessThanOrEqualTo(r.getReorderPoint());
            } else {
                assertThat(r.getAvailableStock()).isLessThanOrEqualTo(r.getReorderPoint());
            }
        });

        // Authenticate as read-only recruiter demo user
        String demoJwt = JsonPath.read(
                mvc.perform(post("/api/v1/auth/demo")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken"
        );

        // Screen 1 APIs
        mvc.perform(get("/api/v1/dashboard/summary").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProducts").value(org.hamcrest.Matchers.greaterThanOrEqualTo(120)))
                .andExpect(jsonPath("$.totalLocations").value(org.hamcrest.Matchers.greaterThanOrEqualTo(7)))
                .andExpect(jsonPath("$.totalInventoryValue").isNumber())
                .andExpect(jsonPath("$.forecastedSeriesCount").isNumber());

        mvc.perform(get("/api/v1/dashboard/analytics").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventoryByCategory.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(6)))
                .andExpect(jsonPath("$.stockHealthDistribution.length()").value(4))
                .andExpect(jsonPath("$.inventoryByLocation.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(7)))
                .andExpect(jsonPath("$.recentDemandTrends.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(25)))
                .andExpect(jsonPath("$.mlForecastCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(60)));

        // Screen 2 APIs
        mvc.perform(get("/api/v1/demand-history/coverage").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalObservations").value(29400))
                .andExpect(jsonPath("$.totalSeries").value(140));

        mvc.perform(get("/api/v1/demand-history/series?granularity=WEEKLY").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granularity").value("WEEKLY"))
                .andExpect(jsonPath("$.series.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(28)));

        mvc.perform(get("/api/v1/demand-history/category-summary").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6));

        // Screen 3 & 4 read APIs
        mvc.perform(get("/api/v1/forecasts/provisioning-status").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.mlForecastCount").value(60))
                .andExpect(jsonPath("$.modelVersion").value("shelfsense-m5-hgbr-1.0.0"));

        mvc.perform(get("/api/v1/replenishment").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(30)))
                .andExpect(jsonPath("$[0].preferredSupplierName").isNotEmpty());

        // Demo user stays strictly read-only on provisioning retry & forecast generation
        mvc.perform(post("/api/v1/forecasts/provision-demo").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/forecasts/generate")
                        .header("Authorization", "Bearer " + demoJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":1,\"locationId\":1,\"horizonDays\":14}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unavailableMlServiceDoesNotFabricateForecastsRecordsFailureAndAllowsAdminRetry() throws Exception {
        // Seed catalog + history while ML service is unavailable
        when(mlServiceClient.predictBatch(anyList()))
                .thenThrow(new MlServiceUnavailableException("ML container offline"));

        demoDataSeeder.seedDemoData();

        // Zero ML_SERVICE predictions fabricated; explicit statistical baseline still computed honestly
        assertThat(forecastRepository.countBySource(DemoForecastProvisioningService.ML_SOURCE)).isZero();
        assertThat(forecastRepository.countBySource(DemoForecastProvisioningService.BASELINE_SOURCE)).isEqualTo(8L);

        ForecastProvisioningRun failedRun = runRepository.findTopByOrderByStartedAtDescIdDesc().orElseThrow();
        assertThat(failedRun.getStatus()).isEqualTo(ForecastProvisioningRun.RunStatus.UNAVAILABLE);
        assertThat(failedRun.getSucceededSeries()).isZero();
        assertThat(failedRun.getErrorMessage()).contains("ML container offline");

        // Pre-create an admin operator and verify recovery when ML recovers
        Account admin = new Account();
        admin.setLoginIdentifier("phase2-admin-" + UUID.randomUUID() + "@shelfsense.local");
        admin.setPasswordHash(passwordEncoder.encode("AdminPass123!"));
        admin.setRole(AccountRole.ADMIN);
        admin.setEnabled(true);
        accountRepository.saveAndFlush(admin);

        setupDefaultHealthyBatchMock();

        String adminJwt = JsonPath.read(
                mvc.perform(post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"loginIdentifier\":\"" + admin.getLoginIdentifier() + "\",\"password\":\"AdminPass123!\"}"))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(),
                "$.accessToken"
        );

        mvc.perform(post("/api/v1/forecasts/provision-demo").header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.succeededSeries").value(60));

        assertThat(forecastRepository.countBySource(DemoForecastProvisioningService.ML_SOURCE)).isEqualTo(60L);
        assertThat(forecastRepository.countBySource(DemoForecastProvisioningService.BASELINE_SOURCE)).isEqualTo(8L);
        List<DemandForecast> persisted = forecastRepository.findAllByOrderByGeneratedAtDescIdDesc();
        assertThat(persisted).anyMatch(f -> DemoForecastProvisioningService.ML_SOURCE.equals(f.getSource()));
    }

    @Test
    void partialBatchFailurePersistsCompletedChunksAndRetryCompletesWithoutDuplicates() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger(0);
        when(mlServiceClient.predictBatch(anyList())).thenAnswer(invocation -> {
            if (calls.incrementAndGet() == 2) {
                throw new MlServiceUnavailableException("Transient timeout on batch 2");
            }
            @SuppressWarnings("unchecked")
            List<MlServiceClient.MlPredictionPayload> payloads = invocation.getArgument(0);
            LocalDate start = LocalDate.now().plusDays(1);
            return payloads.stream().map(req -> new MlServiceClient.MlPredictionResult(
                    req.product_id(), req.store_id(), req.horizon_days(),
                    3.5, 3.5 * req.horizon_days(), "shelfsense-m5-hgbr-1.0.0", "2026-11-29T00:00:00Z",
                    java.util.stream.IntStream.range(0, req.horizon_days())
                            .mapToObj(d -> new MlServiceClient.MlDailyPoint(d + 1, start.plusDays(d).toString(), 3.5))
                            .toList()
            )).toList();
        });

        demoDataSeeder.seedDemoData();
        ForecastProvisioningRun partialRun = runRepository.findTopByOrderByStartedAtDescIdDesc().orElseThrow();
        assertThat(partialRun.getStatus()).isEqualTo(ForecastProvisioningRun.RunStatus.PARTIAL);
        assertThat(partialRun.getSucceededSeries()).isEqualTo(20);
        assertThat(partialRun.getFailedSeries()).isEqualTo(40);
        assertThat(forecastRepository.countBySource(DemoForecastProvisioningService.ML_SOURCE)).isEqualTo(20L);

        // Retry completes remaining 40 without duplicating first 20 or overlapping baseline 8
        setupDefaultHealthyBatchMock();
        ForecastProvisioningRun retryRun = provisioningService.provisionDemoForecasts("RETRY_TEST");
        assertThat(retryRun.getStatus()).isEqualTo(ForecastProvisioningRun.RunStatus.SUCCESS);
        assertThat(retryRun.getSucceededSeries()).isEqualTo(40);
        assertThat(forecastRepository.countBySource(DemoForecastProvisioningService.ML_SOURCE)).isEqualTo(60L);
        assertThat(forecastRepository.countBySource(DemoForecastProvisioningService.BASELINE_SOURCE)).isEqualTo(8L);
    }

    @Test
    void mlServiceClientValidatesRealHttpBatchResponsesAndRejectsInvalidOrNegativePayloads() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/api/v1/forecast/batch", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String jsonResponse;
                if (body.contains("NEG_SKU")) {
                    jsonResponse = """
                            {"count":1,"model_version":"shelfsense-m5-hgbr-1.0.0","predictions":[
                              {"product_id":"NEG_SKU","store_id":"CA_1","horizon_days":14,"predicted_daily_demand":-2.5,"predicted_total_demand":-35.0,"model_version":"shelfsense-m5-hgbr-1.0.0","prediction_timestamp":"2026-11-29T00:00:00Z","daily_predictions":[{"day_offset":1,"date":"2026-11-30","predicted_demand":-2.5}]}
                            ]}""";
                } else {
                    jsonResponse = """
                            {"count":1,"model_version":"shelfsense-m5-hgbr-1.0.0","predictions":[
                              {"product_id":"VALID_SKU","store_id":"CA_1","horizon_days":7,"predicted_daily_demand":4.2,"predicted_total_demand":29.4,"model_version":"shelfsense-m5-hgbr-1.0.0","prediction_timestamp":"2026-11-29T00:00:00Z","daily_predictions":[{"day_offset":1,"date":"2026-11-30","predicted_demand":4.2}]}
                            ]}""";
                }
                byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.start();
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            MlServiceClient realHttpClient = new MlServiceClient(baseUrl, 2000, 5000);

            List<MlServiceClient.MlPredictionResult> valid = realHttpClient.predictBatch(List.of(
                    new MlServiceClient.MlPredictionPayload("VALID_SKU", "CA_1", "GROCERY", 7, 4.5, List.of(4.0, 5.0, 4.0))
            ));
            assertThat(valid).hasSize(1);
            assertThat(valid.getFirst().predicted_daily_demand()).isEqualTo(4.2);

            assertThatThrownBy(() -> realHttpClient.predictBatch(List.of(
                    new MlServiceClient.MlPredictionPayload("NEG_SKU", "CA_1", "GROCERY", 14, 4.5, List.of(4.0))
            ))).isInstanceOf(MlServiceUnavailableException.class)
                    .hasMessageContaining("invalid forecast payload");
        } finally {
            server.stop(0);
        }
    }
}

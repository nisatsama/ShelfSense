package com.nisatsama.shelfsense;

import com.jayway.jsonpath.JsonPath;
import com.nisatsama.shelfsense.demo.DemoDataSeeder;
import com.nisatsama.shelfsense.demo.DemoForecastProvisioningService;
import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "shelfsense.demo.enabled=true",
        "shelfsense.demo.seed-on-startup=false"
})
class RecruiterDemoMlEndToEndContractTests {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<JsonNode> CAPTURED_BATCH_BODIES = Collections.synchronizedList(new ArrayList<>());
    private static HttpServer mockMlServer;

    @Autowired DemoDataSeeder demoDataSeeder;
    @Autowired DemandForecastRepository forecastRepository;
    @Autowired MockMvc mvc;

    @DynamicPropertySource
    static void registerMlServerUrl(DynamicPropertyRegistry registry) throws IOException {
        if (mockMlServer == null) {
            mockMlServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            mockMlServer.createContext("/api/v1/forecast/batch", exchange -> {
                String reqJson = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                JsonNode root = JSON.readTree(reqJson);
                CAPTURED_BATCH_BODIES.add(root);

                List<Map<String, Object>> preds = new ArrayList<>();
                LocalDate start = LocalDate.now().plusDays(1);
                for (JsonNode item : root.path("requests")) {
                    double avgSales = 0.0;
                    JsonNode hist = item.path("recent_daily_sales");
                    for (JsonNode v : hist) {
                        avgSales += v.asDouble();
                    }
                    double daily = hist.size() > 0 ? Math.round((avgSales / hist.size()) * 100.0) / 100.0 : 2.0;
                    int horizon = item.path("horizon_days").asInt(28);
                    List<Map<String, Object>> dailyPts = IntStream.range(0, horizon)
                            .mapToObj(d -> Map.<String, Object>of(
                                    "day_offset", d + 1,
                                    "date", start.plusDays(d).toString(),
                                    "predicted_demand", daily
                            ))
                            .toList();
                    preds.add(Map.of(
                            "product_id", item.path("product_id").asText(),
                            "store_id", item.path("store_id").asText(),
                            "horizon_days", horizon,
                            "predicted_daily_demand", daily,
                            "predicted_total_demand", Math.round(daily * horizon * 100.0) / 100.0,
                            "model_version", "shelfsense-m5-hgbr-1.0.0",
                            "prediction_timestamp", "2026-11-29T00:00:00Z",
                            "daily_predictions", dailyPts
                    ));
                }
                byte[] respBytes = JSON.writeValueAsString(Map.of(
                        "count", preds.size(),
                        "model_version", "shelfsense-m5-hgbr-1.0.0",
                        "predictions", preds
                )).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, respBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(respBytes);
                }
            });
            mockMlServer.start();
        }
        registry.add("shelfsense.ml.base-url", () -> "http://127.0.0.1:" + mockMlServer.getAddress().getPort());
    }

    @AfterAll
    static void stopServer() {
        if (mockMlServer != null) {
            mockMlServer.stop(0);
            mockMlServer = null;
        }
    }

    @Test
    void javaProvisioningSerializesValidContractForAll60SeriesAndPreservesSourceDistinction() throws Exception {
        CAPTURED_BATCH_BODIES.clear();
        demoDataSeeder.seedDemoData();

        // Real MlServiceClient sent 3 HTTP POST batches of 20 items each = 60 requests
        assertThat(CAPTURED_BATCH_BODIES).hasSize(3);

        List<JsonNode> allRequests = new ArrayList<>();
        for (JsonNode batch : CAPTURED_BATCH_BODIES) {
            assertThat(batch.has("requests")).isTrue();
            assertThat(batch.path("requests")).hasSize(20);
            batch.path("requests").forEach(allRequests::add);
        }
        assertThat(allRequests).hasSize(60);

        Map<String, Integer> cats = new HashMap<>();
        Map<String, Integer> stores = new HashMap<>();
        Set<String> seenPairs = new HashSet<>();

        for (JsonNode req : allRequests) {
            String sku = req.path("product_id").asText();
            String store = req.path("store_id").asText();
            String cat = req.path("category").asText();
            int horizon = req.path("horizon_days").asInt();
            double price = req.path("sell_price").asDouble();
            JsonNode sales = req.path("recent_daily_sales");

            assertThat(sku).isNotBlank();
            assertThat(store).isIn("CA_1", "CA_2", "CA_3", "TX_1");
            assertThat(cat).isIn("GROCERY", "BEVERAGES", "PERSONAL_CARE", "HOUSEHOLD", "ELECTRONICS", "STATIONERY");
            assertThat(horizon).isEqualTo(28);
            assertThat(price).isPositive();
            assertThat(sales.isArray()).isTrue();
            assertThat(sales).hasSize(60);
            for (JsonNode pt : sales) {
                assertThat(pt.asDouble()).isGreaterThanOrEqualTo(0.0);
            }
            // Confirm Java omits optional fields absent from catalog/ledger schema without fabricating them
            assertThat(req.has("historical_mean_price")).isFalse();
            assertThat(req.has("recent_daily_prices")).isFalse();
            assertThat(req.has("event_dates")).isFalse();

            assertThat(seenPairs.add(sku + "@" + store)).isTrue();
            cats.merge(cat, 1, Integer::sum);
            stores.merge(store, 1, Integer::sum);
        }

        assertThat(cats).hasSize(6);
        assertThat(cats.values()).allSatisfy(v -> assertThat(v).isEqualTo(10));
        assertThat(stores).hasSize(4);
        assertThat(stores.values()).allSatisfy(v -> assertThat(v).isEqualTo(15));

        // Verify persisted DB records and HTTP /api/v1/forecasts never mislabel STATISTICAL_BASELINE as ML_SERVICE
        String demoJwt = JsonPath.read(
                mvc.perform(post("/api/v1/auth/demo")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken"
        );
        String forecastsJson = mvc.perform(get("/api/v1/forecasts").header("Authorization", "Bearer " + demoJwt))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> apiForecasts = JsonPath.read(forecastsJson, "$");
        assertThat(apiForecasts).hasSize(68);

        long mlApiCount = apiForecasts.stream()
                .filter(f -> DemoForecastProvisioningService.ML_SOURCE.equals(f.get("source")))
                .peek(f -> assertThat(f.get("modelVersion")).isEqualTo("shelfsense-m5-hgbr-1.0.0"))
                .count();
        long baseApiCount = apiForecasts.stream()
                .filter(f -> DemoForecastProvisioningService.BASELINE_SOURCE.equals(f.get("source")))
                .peek(f -> assertThat(f.get("modelVersion")).isEqualTo(DemoForecastProvisioningService.BASELINE_MODEL_VERSION))
                .count();
        assertThat(mlApiCount).isEqualTo(60L);
        assertThat(baseApiCount).isEqualTo(8L);

        List<DemandForecast> dbForecasts = forecastRepository.findAll();
        assertThat(dbForecasts).hasSize(68);
    }

    @Test
    void historicalDemandSeederAndInferenceAgreeOnStateSpecificCaAndTxSnapSchedules() throws Exception {
        // Verify CA_1..CA_3 vs TX_1 schedule definitions across representative dates and Python main.py
        List<Integer> snapDays = List.of(1, 2, 5, 10, 11, 13, 15, 16, 28);
        for (int day : snapDays) {
            LocalDate date = LocalDate.of(2026, 5, day);
            boolean caExpected = day <= 10;
            boolean txExpected = Set.of(1, 3, 5, 6, 7, 9, 11, 12, 13, 15).contains(day);

            assertThat(com.nisatsama.shelfsense.demo.M5SnapSchedule.isSnapActive("CA_1", date)).isEqualTo(caExpected);
            assertThat(com.nisatsama.shelfsense.demo.M5SnapSchedule.isSnapActive("CA_2", date)).isEqualTo(caExpected);
            assertThat(com.nisatsama.shelfsense.demo.M5SnapSchedule.isSnapActive("CA_3", date)).isEqualTo(caExpected);
            assertThat(com.nisatsama.shelfsense.demo.M5SnapSchedule.isSnapActive("TX_1", date)).isEqualTo(txExpected);
        }

        // Verify TX_1 vs CA_1 historical demand seeder responds differently on TX-off day (May 2) and TX-on day (May 13)
        int txOffDayUnits = invokeComputeDailyUnits("TX_1", LocalDate.of(2026, 5, 2));
        int caOnSameDayUnits = invokeComputeDailyUnits("CA_1", LocalDate.of(2026, 5, 2));
        int txOnDayUnits = invokeComputeDailyUnits("TX_1", LocalDate.of(2026, 5, 13));
        int caOffSameDayUnits = invokeComputeDailyUnits("CA_1", LocalDate.of(2026, 5, 13));
        assertThat(txOffDayUnits).isLessThan(caOnSameDayUnits);
        assertThat(txOnDayUnits).isGreaterThan(caOffSameDayUnits);

        // Parse Python M5_SNAP_DAYS_BY_STATE in ml/src/api/main.py to ensure zero drift between Java and FastAPI
        String pySource = java.nio.file.Files.readString(java.nio.file.Path.of("ml/src/api/main.py"));
        assertThat(pySource).contains("\"CA\": frozenset(range(1, 11))");
        assertThat(pySource).contains("\"TX\": frozenset({1, 3, 5, 6, 7, 9, 11, 12, 13, 15})");
        assertThat(pySource).contains("\"WI\": frozenset({2, 3, 5, 6, 8, 9, 11, 12, 14, 15})");
    }

    private static int invokeComputeDailyUnits(String locationCode, LocalDate date) throws Exception {
        var method = com.nisatsama.shelfsense.demo.DemoHistoricalDemandSeeder.class.getDeclaredMethod(
                "computeDailyUnits", double.class, int.class, LocalDate.class, String.class, double.class, double.class, java.util.Random.class
        );
        method.setAccessible(true);
        // Zero Gaussian noise so pure deterministic SNAP boost ratio (1.09 vs 0.97) is isolated cleanly
        java.util.Random zeroNoiseRng = new java.util.Random(0L) {
            @Override
            public double nextGaussian() {
                return 0.0;
            }
        };
        return (int) method.invoke(null, 50.0, 0, date, locationCode, 0.0, 0.0, zeroNoiseRng);
    }
}

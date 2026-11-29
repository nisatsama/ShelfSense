package com.nisatsama.shelfsense;

import com.jayway.jsonpath.JsonPath;
import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.inventory.InventoryService;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.product.Product;
import com.nisatsama.shelfsense.product.ProductRepository;
import com.nisatsama.shelfsense.reservation.Reservation;
import com.nisatsama.shelfsense.reservation.ReservationRepository;
import com.nisatsama.shelfsense.reservation.ReservationStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import javax.sql.DataSource;
import jakarta.servlet.Filter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RecruiterDemoProfileIsolationTests {

    @Autowired MockMvc mvc;
    @Autowired AccountRepository accountRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ProductRepository productRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired InventoryService inventoryService;
    @Autowired ReservationRepository reservationRepository;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired DataSource dataSource;
    @Autowired JwtDecoder operationalJwtDecoder;

    @Test
    void demoProfileFailsStartupWhenDemoDatasourceIsMissingOrMatchesOperationalUrl() {
        SpringApplicationBuilder missingConfig = new SpringApplicationBuilder(ShelfsenseApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("demo")
                .properties(
                        "spring.flyway.enabled=false",
                        "shelfsense.reservations.expiry.scheduling-enabled=false"
                );

        assertThatThrownBy(() -> missingConfig.run())
                .isInstanceOf(Exception.class)
                .hasStackTraceContaining("Demo profile requires SHELF_SENSE_DEMO_DATASOURCE_URL");

        String operationalUrl = "jdbc:postgresql://localhost:5432/shelfsense";
        SpringApplicationBuilder matchingOperational = new SpringApplicationBuilder(ShelfsenseApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("demo")
                .properties(
                        "SHELF_SENSE_DEMO_DATASOURCE_URL=" + operationalUrl,
                        "SHELF_SENSE_DEMO_DATASOURCE_USERNAME=shelfsense",
                        "SHELF_SENSE_DEMO_DATASOURCE_PASSWORD=test-pass",
                        "SPRING_DATASOURCE_URL=" + operationalUrl,
                        "SHELF_SENSE_DEMO_JWT_SECRET=" + encodeBase64Secret("isolated-demo-jwt-secret-key-32b!"),
                        "shelfsense.reservations.expiry.scheduling-enabled=false"
                );

        assertThatThrownBy(() -> matchingOperational.run())
                .isInstanceOf(Exception.class)
                .hasStackTraceContaining("Demo datasource target matches an operational database");

        // Equivalent operational URL via IP alias, omitted default port, and query params must ALSO fail
        SpringApplicationBuilder equivalentUrlParams = new SpringApplicationBuilder(ShelfsenseApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("demo")
                .properties(
                        "SHELF_SENSE_DEMO_DATASOURCE_URL=jdbc:postgresql://127.0.0.1/shelfsense?sslmode=require&ApplicationName=demo",
                        "SHELF_SENSE_DEMO_DATASOURCE_USERNAME=shelfsense",
                        "SHELF_SENSE_DEMO_DATASOURCE_PASSWORD=test-pass",
                        "SPRING_DATASOURCE_URL=jdbc:postgresql://LOCALHOST:5432/shelfsense/",
                        "SHELF_SENSE_DEMO_JWT_SECRET=" + encodeBase64Secret("isolated-demo-jwt-secret-key-32b!"),
                        "shelfsense.reservations.expiry.scheduling-enabled=false"
                );

        assertThatThrownBy(() -> equivalentUrlParams.run())
                .isInstanceOf(Exception.class)
                .hasStackTraceContaining("Demo datasource target matches an operational database");

        // Fallback default operational DB (without SPRING_DATASOURCE_URL set explicitly) must ALSO be rejected
        SpringApplicationBuilder defaultOpTarget = new SpringApplicationBuilder(ShelfsenseApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("demo")
                .properties(
                        "SHELF_SENSE_DEMO_DATASOURCE_URL=jdbc:postgresql://localhost:5432/shelfsense?sslmode=disable",
                        "SHELF_SENSE_DEMO_DATASOURCE_USERNAME=shelfsense",
                        "SHELF_SENSE_DEMO_DATASOURCE_PASSWORD=test-pass",
                        "SHELF_SENSE_DEMO_JWT_SECRET=" + encodeBase64Secret("isolated-demo-jwt-secret-key-32b!"),
                        "shelfsense.reservations.expiry.scheduling-enabled=false"
                );

        assertThatThrownBy(() -> defaultOpTarget.run())
                .isInstanceOf(Exception.class)
                .hasStackTraceContaining("Demo datasource target matches an operational database");

        // Mismatched Hikari override URL must fail
        SpringApplicationBuilder hikariMismatch = new SpringApplicationBuilder(ShelfsenseApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("demo")
                .properties(
                        "SHELF_SENSE_DEMO_DATASOURCE_URL=jdbc:postgresql://localhost:5432/shelfsense_demo",
                        "spring.datasource.hikari.jdbc-url=jdbc:postgresql://localhost:5432/shelfsense",
                        "SHELF_SENSE_DEMO_DATASOURCE_USERNAME=shelfsense_demo",
                        "SHELF_SENSE_DEMO_DATASOURCE_PASSWORD=test-pass",
                        "SHELF_SENSE_DEMO_JWT_SECRET=" + encodeBase64Secret("isolated-demo-jwt-secret-key-32b!"),
                        "shelfsense.reservations.expiry.scheduling-enabled=false"
                );

        assertThatThrownBy(() -> hikariMismatch.run())
                .isInstanceOf(Exception.class)
                .hasStackTraceContaining("spring.datasource.hikari.jdbc-url must match spring.datasource.url");
    }

    @Test
    void isolatedDemoContextMigratesAndSeedsIsolatedSchemaWithoutTouchingOperationalTables() throws Exception {
        String schema = "demo_iso_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String jdbcBaseUrl;
        String username;
        try (Connection conn = dataSource.getConnection()) {
            jdbcBaseUrl = conn.getMetaData().getURL().split("\\?")[0];
            username = conn.getMetaData().getUserName();
        }
        String password = jdbcTemplate.getDataSource() != null
                ? resolveDbPassword()
                : "";
        String demoUrl = jdbcBaseUrl + "?currentSchema=" + schema;
        String demoSecret = encodeBase64Secret("isolated-recruiter-demo-jwt-32bytes!");

        long publicProductsBefore = countPublic("products");
        long publicAccountsBefore = countPublic("accounts");
        long publicOrdersBefore = countPublic("purchase_orders");

        jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS " + schema);
        try (ConfigurableApplicationContext demoCtx = new SpringApplicationBuilder(ShelfsenseApplication.class)
                .profiles("demo")
                .properties(
                        "SHELF_SENSE_DEMO_DATASOURCE_URL=" + demoUrl,
                        "SHELF_SENSE_DEMO_DATASOURCE_USERNAME=" + username,
                        "SHELF_SENSE_DEMO_DATASOURCE_PASSWORD=" + password,
                        "spring.flyway.schemas=" + schema,
                        "spring.jpa.properties.hibernate.default_schema=" + schema,
                        "SHELF_SENSE_DEMO_JWT_SECRET=" + demoSecret,
                        "SHELF_SENSE_DEMO_JWT_ISSUER=shelfsense-demo",
                        "SHELF_SENSE_DEMO_ENABLED=true",
                        "SHELF_SENSE_DEMO_SEED_ON_STARTUP=true",
                        "shelfsense.reservations.expiry.scheduling-enabled=false"
                )
                .run("--server.port=0")) {

            // Verify operational public schema was NOT touched at all
            assertThat(countPublic("products")).isEqualTo(publicProductsBefore);
            assertThat(countPublic("accounts")).isEqualTo(publicAccountsBefore);
            assertThat(countPublic("purchase_orders")).isEqualTo(publicOrdersBefore);

            // Verify isolated demo schema migrated & seeded
            Integer seededProducts = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + schema + ".products", Integer.class);
            Integer seededAccounts = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + schema + ".accounts", Integer.class);
            assertThat(seededProducts).isGreaterThanOrEqualTo(8);
            assertThat(seededAccounts).isEqualTo(1);

            MockMvc demoMvc = MockMvcBuilders.webAppContextSetup((WebApplicationContext) demoCtx)
                    .addFilters(demoCtx.getBean("springSecurityFilterChain", Filter.class))
                    .build();

            String tokenBody = demoMvc.perform(post("/api/v1/auth/demo"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andReturn().getResponse().getContentAsString();
            String demoJwt = JsonPath.read(tokenBody, "$.accessToken");

            Jwt decodedOnDemo = demoCtx.getBean(JwtDecoder.class).decode(demoJwt);
            assertThat(decodedOnDemo.getClaimAsString("iss")).isEqualTo("shelfsense-demo");
            assertThat(decodedOnDemo.getClaimAsBoolean("demo")).isTrue();
            assertThat(decodedOnDemo.getClaimAsString("role")).isEqualTo("USER");

            // Operational backend MUST reject demo backend's JWT (different secret & issuer)
            assertThatThrownBy(() -> operationalJwtDecoder.decode(demoJwt))
                    .isInstanceOf(Exception.class);
            mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + demoJwt))
                    .andExpect(status().isUnauthorized());

            // Demo backend serves seeded data on GET and blocks writes with 403
            demoMvc.perform(get("/api/v1/dashboard/summary").header("Authorization", "Bearer " + demoJwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalProducts").value(org.hamcrest.Matchers.greaterThanOrEqualTo(8)));
            demoMvc.perform(post("/api/v1/reservations")
                            .header("Authorization", "Bearer " + demoJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"productId\":1,\"locationId\":1,\"quantity\":1}"))
                    .andExpect(status().isForbidden());
        } finally {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @Test
    @Transactional
    void dashboardActiveReservationCountIsScopedToOwnerForStandardUsersAndGlobalForAdmins() throws Exception {
        Account userA = createAccount(AccountRole.USER, "DashUserAPass123!");
        Account userB = createAccount(AccountRole.USER, "DashUserBPass123!");
        Account admin = createAccount(AccountRole.ADMIN, "DashAdminPass123!");

        String u = UUID.randomUUID().toString().substring(0, 8);
        Product product = new Product();
        product.setSku("DASH-SKU-" + u);
        product.setName("Dash Product");
        product.setCategory("FOODS");
        product.setUnitPrice(new BigDecimal("5.00"));
        product = productRepository.saveAndFlush(product);

        Location loc = new Location();
        loc.setCode("DASH-LOC-" + u);
        loc.setName("Dash Store");
        loc.setType(LocationType.STORE);
        loc = locationRepository.saveAndFlush(loc);

        inventoryService.create(product.getId(), loc.getId(), 50);

        saveActiveReservation(product, loc, userA, 2);
        saveActiveReservation(product, loc, userA, 1);
        saveActiveReservation(product, loc, userB, 3);

        String tokenA = login(userA.getLoginIdentifier(), "DashUserAPass123!");
        String tokenB = login(userB.getLoginIdentifier(), "DashUserBPass123!");
        String tokenAdmin = login(admin.getLoginIdentifier(), "DashAdminPass123!");

        mvc.perform(get("/api/v1/dashboard/summary").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeReservations").value(2));

        mvc.perform(get("/api/v1/dashboard/summary").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeReservations").value(1));

        mvc.perform(get("/api/v1/dashboard/summary").header("Authorization", "Bearer " + tokenAdmin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeReservations").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)));
    }

    @Test
    @Transactional
    void disablingDemoModeDoesNotAlterExistingOperationalData() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 8);
        Product p = new Product();
        p.setSku("SAFE-SKU-" + u);
        p.setName("Operational Safe Product");
        p.setCategory("FOODS");
        p.setUnitPrice(new BigDecimal("7.50"));
        p = productRepository.saveAndFlush(p);

        long productsBefore = productRepository.count();

        // Default context has shelfsense.demo.enabled=false
        mvc.perform(post("/api/v1/auth/demo"))
                .andExpect(status().isForbidden());

        assertThat(productRepository.count()).isEqualTo(productsBefore);
        assertThat(productRepository.findById(p.getId())).isPresent();
    }

    private long countPublic(String table) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM public." + table, Long.class);
        return count != null ? count : 0L;
    }

    private String resolveDbPassword() {
        String prop = System.getProperty("spring.datasource.password");
        if (prop != null && !prop.isBlank()) return prop;
        try {
            java.nio.file.Path envPath = java.nio.file.Path.of(".env");
            if (java.nio.file.Files.exists(envPath)) {
                for (String line : java.nio.file.Files.readAllLines(envPath)) {
                    line = line.trim();
                    if (line.startsWith("SPRING_DATASOURCE_PASSWORD=") || line.startsWith("POSTGRES_PASSWORD=")) {
                        String val = line.substring(line.indexOf('=') + 1).trim();
                        if (!val.isBlank()) return val;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String encodeBase64Secret(String raw) {
        return Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private Account createAccount(AccountRole role, String rawPassword) {
        Account a = new Account();
        a.setLoginIdentifier(role.name().toLowerCase() + "-dash-" + UUID.randomUUID() + "@example.com");
        a.setPasswordHash(passwordEncoder.encode(rawPassword));
        a.setRole(role);
        a.setEnabled(true);
        return accountRepository.saveAndFlush(a);
    }

    private String login(String identifier, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"" + identifier + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private void saveActiveReservation(Product p, Location l, Account owner, int qty) {
        Reservation r = new Reservation();
        r.setProduct(p);
        r.setLocation(l);
        r.setQuantity(qty);
        r.setStatus(ReservationStatus.ACTIVE);
        r.setCreatedAt(LocalDateTime.now());
        r.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        r.setAccountId(owner.getId());
        reservationRepository.saveAndFlush(r);
    }
}

package com.nisatsama.shelfsense;

import com.jayway.jsonpath.JsonPath;
import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.inventory.InventoryService;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.procurement.Supplier;
import com.nisatsama.shelfsense.procurement.SupplierRepository;
import com.nisatsama.shelfsense.product.Product;
import com.nisatsama.shelfsense.product.ProductRepository;
import com.nisatsama.shelfsense.reservation.Reservation;
import com.nisatsama.shelfsense.reservation.ReservationRepository;
import com.nisatsama.shelfsense.reservation.ReservationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "shelfsense.demo.enabled=true",
        "shelfsense.demo.seed-on-startup=false"
})
class RecruiterDemoReadOnlySecurityIntegrationTests {

    @Autowired MockMvc mvc;
    @Autowired AccountRepository accountRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ProductRepository productRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired InventoryService inventoryService;
    @Autowired ReservationRepository reservationRepository;
    @Autowired SupplierRepository supplierRepository;

    private String demoToken;
    private String normalUserToken;
    private String adminToken;
    private Account demoAccount;
    private Account normalUser;
    private Product product;
    private Location warehouse;
    private Location store;
    private Supplier supplier;
    private Reservation demoReservation;
    private Reservation normalUserReservation;

    @BeforeEach
    void setUp() throws Exception {
        demoAccount = accountRepository.findByLoginIdentifier("demo@shelfsense.local").orElseGet(() -> {
            Account account = new Account();
            account.setLoginIdentifier("demo@shelfsense.local");
            account.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString() + UUID.randomUUID()));
            account.setRole(AccountRole.USER);
            account.setEnabled(true);
            return accountRepository.saveAndFlush(account);
        });

        normalUser = createUser(AccountRole.USER, "NormalUserPass123!");
        Account admin = createUser(AccountRole.ADMIN, "AdminUserPass123!");

        demoToken = JsonPath.read(
                mvc.perform(post("/api/v1/auth/demo")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken"
        );
        normalUserToken = login(normalUser.getLoginIdentifier(), "NormalUserPass123!");
        adminToken = login(admin.getLoginIdentifier(), "AdminUserPass123!");

        String u = UUID.randomUUID().toString().substring(0, 8);
        product = new Product();
        product.setSku("RO-SKU-" + u);
        product.setName("ReadOnly Test Product");
        product.setCategory("FOODS");
        product.setUnitPrice(new BigDecimal("9.50"));
        product = productRepository.saveAndFlush(product);

        warehouse = new Location();
        warehouse.setCode("RO-WH-" + u);
        warehouse.setName("ReadOnly Warehouse");
        warehouse.setType(LocationType.WAREHOUSE);
        warehouse = locationRepository.saveAndFlush(warehouse);

        store = new Location();
        store.setCode("RO-ST-" + u);
        store.setName("ReadOnly Store");
        store.setType(LocationType.STORE);
        store = locationRepository.saveAndFlush(store);

        inventoryService.create(product.getId(), warehouse.getId(), 100);
        inventoryService.create(product.getId(), store.getId(), 25);

        supplier = new Supplier();
        supplier.setCode("RO-SUP-" + u);
        supplier.setName("ReadOnly Supplier");
        supplier.setLeadTimeDays(5);
        supplier.setActive(true);
        supplier = supplierRepository.saveAndFlush(supplier);

        demoReservation = createReservation(demoAccount);
        normalUserReservation = createReservation(normalUser);
    }

    @Test
    void demoGetHeadAndOptionsRequestsSucceedOnOperationalRoutes() throws Exception {
        String[] readablePaths = {
                "/api/v1/auth/me",
                "/api/v1/dashboard/summary",
                "/api/v1/products",
                "/api/v1/products/" + product.getId(),
                "/api/v1/locations",
                "/api/v1/locations/" + warehouse.getId(),
                "/api/v1/inventory",
                "/api/v1/inventory/products/" + product.getId() + "/locations/" + warehouse.getId(),
                "/api/v1/inventory/adjustments",
                "/api/v1/inventory/transactions",
                "/api/v1/reservations",
                "/api/v1/reservations/" + demoReservation.getId(),
                "/api/v1/transfers",
                "/api/v1/suppliers",
                "/api/v1/purchase-orders",
                "/api/v1/forecasts",
                "/api/v1/replenishment"
        };

        for (String path : readablePaths) {
            mvc.perform(get(path).header("Authorization", "Bearer " + demoToken))
                    .andExpect(status().isOk());
        }

        mvc.perform(head("/api/v1/products").header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isOk());
        mvc.perform(options("/api/v1/products").header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isOk());
    }

    @Test
    void demoSessionCannotAccessAdminEndpointsOrOtherUsersReservations() throws Exception {
        mvc.perform(get("/api/v1/accounts").header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(get("/api/v1/accounts/" + normalUser.getId()).header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(get("/api/v1/reservations/" + normalUserReservation.getId())
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void demoSessionRejectsAllMutatingHttpMethodsAcrossAllControllers() throws Exception {
        // User-accessible write endpoints MUST be 403 for demo sessions
        mvc.perform(post("/api/v1/reservations")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"locationId\":" + warehouse.getId() + ",\"quantity\":1}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(put("/api/v1/reservations/" + demoReservation.getId() + "/confirm")
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(put("/api/v1/reservations/" + demoReservation.getId() + "/release")
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(post("/api/v1/forecasts/generate")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"locationId\":" + store.getId() + ",\"horizonDays\":7}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        // Catalog, inventory, transfer, procurement, replenishment, account mutations -> all 403
        mvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"NEW\",\"name\":\"X\",\"category\":\"FOODS\",\"unitPrice\":1.00}"))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/v1/products/" + product.getId())
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Changed\",\"category\":\"FOODS\",\"unitPrice\":2.00,\"active\":true}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/locations")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"NEW-LOC\",\"name\":\"New\",\"type\":\"STORE\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/inventory")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"locationId\":" + store.getId() + ",\"onHand\":10}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"locationId\":" + warehouse.getId() + ",\"quantityDelta\":5,\"reason\":\"CYCLE_COUNT\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/transfers")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"sourceLocationId\":" + warehouse.getId() + ",\"destinationLocationId\":" + store.getId() + ",\"quantity\":5}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"SUP-X\",\"name\":\"Sup\",\"leadTimeDays\":5,\"active\":true}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplier.getId() + ",\"destinationLocationId\":" + warehouse.getId() + ",\"items\":[{\"productId\":" + product.getId() + ",\"orderedQuantity\":10,\"unitCost\":5.00}]}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/replenishment/generate")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/api/v1/accounts/" + normalUser.getId() + "/status")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/v1/products/" + product.getId())
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(patch("/api/v1/products/" + product.getId())
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mvc.perform(post("/api/v1/auth/register")
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"attacker@example.com\",\"password\":\"StrongPass123!\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void forgedDemoHeadersQueryParamsAndTamperedTokensCannotBypassSecurity() throws Exception {
        // Forged headers/params on normal USER session do not grant or coerce demo state
        mvc.perform(get("/api/v1/auth/me?demo=true")
                        .header("Authorization", "Bearer " + normalUserToken)
                        .header("X-Demo", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demo").value(false));

        // Tampered or malformed demo token is rejected with 401
        String tampered = demoToken.substring(0, demoToken.length() - 2) + "aa";
        mvc.perform(get("/api/v1/products")
                        .header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/products")
                        .header("Authorization", "Bearer invalid-demo-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void normalUserAndAdminWritePermissionsRemainUnchanged() throws Exception {
        // Normal USER can still create and release their own reservation
        String resJson = mvc.perform(post("/api/v1/reservations")
                        .header("Authorization", "Bearer " + normalUserToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"locationId\":" + warehouse.getId() + ",\"quantity\":2}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number resId = JsonPath.read(resJson, "$.id");

        mvc.perform(put("/api/v1/reservations/" + resId + "/release")
                        .header("Authorization", "Bearer " + normalUserToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        // ADMIN can still create products and access accounts
        String sku = "ADM-SKU-" + UUID.randomUUID().toString().substring(0, 8);
        mvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"" + sku + "\",\"name\":\"Admin Created\",\"category\":\"FOODS\",\"unitPrice\":4.99}"))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/accounts")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    private Account createUser(AccountRole role, String rawPassword) {
        Account account = new Account();
        account.setLoginIdentifier(role.name().toLowerCase() + "-ro-" + UUID.randomUUID() + "@example.com");
        account.setPasswordHash(passwordEncoder.encode(rawPassword));
        account.setRole(role);
        account.setEnabled(true);
        return accountRepository.saveAndFlush(account);
    }

    private String login(String identifier, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginIdentifier\":\"" + identifier + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private Reservation createReservation(Account owner) {
        Reservation r = new Reservation();
        r.setProduct(product);
        r.setLocation(warehouse);
        r.setQuantity(1);
        r.setStatus(ReservationStatus.ACTIVE);
        r.setCreatedAt(LocalDateTime.now());
        r.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        r.setAccountId(owner.getId());
        return reservationRepository.saveAndFlush(r);
    }
}

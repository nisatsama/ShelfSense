package com.nisatsama.shelfsense;

import com.jayway.jsonpath.JsonPath;
import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.demo.DemoDataSeeder;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.inventory.InventoryRepository;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.procurement.PurchaseOrderRepository;
import com.nisatsama.shelfsense.procurement.SupplierRepository;
import com.nisatsama.shelfsense.product.ProductRepository;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendationRepository;
import com.nisatsama.shelfsense.reservation.ReservationRepository;
import com.nisatsama.shelfsense.transfer.InventoryTransferRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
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
class RecruiterDemoProvisioningIntegrationTests {

    @Autowired DemoDataSeeder demoDataSeeder;
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accountRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ProductRepository productRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired InventoryRepository inventoryRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired InventoryTransferRepository transferRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired DemandForecastRepository forecastRepository;
    @Autowired ReplenishmentRecommendationRepository replenishmentRepository;

    @Test
    void repeatedProvisioningIsIdempotentAndDoesNotDuplicateOrOverwriteExistingAccounts() throws Exception {
        // Pre-existing normal user & admin must never be altered
        Account realUser = new Account();
        realUser.setLoginIdentifier("real-user-" + UUID.randomUUID() + "@example.com");
        String realHash = passwordEncoder.encode("RealUserPass123!");
        realUser.setPasswordHash(realHash);
        realUser.setRole(AccountRole.USER);
        realUser.setEnabled(true);
        realUser = accountRepository.saveAndFlush(realUser);

        demoDataSeeder.seedDemoData();

        long productCountAfterFirst = productRepository.count();
        long locationCountAfterFirst = locationRepository.count();
        long inventoryCountAfterFirst = inventoryRepository.count();
        long transferCountAfterFirst = transferRepository.count();
        long supplierCountAfterFirst = supplierRepository.count();
        long poCountAfterFirst = purchaseOrderRepository.count();
        long forecastCountAfterFirst = forecastRepository.count();
        long replenishmentCountAfterFirst = replenishmentRepository.count();

        Account demoAccount = accountRepository.findByLoginIdentifier("demo@shelfsense.local").orElseThrow();
        assertThat(demoAccount.getRole()).isEqualTo(AccountRole.USER);
        assertThat(demoAccount.isEnabled()).isTrue();
        long demoReservationCount = reservationRepository.findByAccountIdOrderByCreatedAtDescIdDesc(demoAccount.getId()).size();
        assertThat(demoReservationCount).isGreaterThanOrEqualTo(4);

        // Execute seeding a second time -> zero duplicates
        demoDataSeeder.seedDemoData();

        assertThat(productRepository.count()).isEqualTo(productCountAfterFirst);
        assertThat(locationRepository.count()).isEqualTo(locationCountAfterFirst);
        assertThat(inventoryRepository.count()).isEqualTo(inventoryCountAfterFirst);
        assertThat(transferRepository.count()).isEqualTo(transferCountAfterFirst);
        assertThat(supplierRepository.count()).isEqualTo(supplierCountAfterFirst);
        assertThat(purchaseOrderRepository.count()).isEqualTo(poCountAfterFirst);
        assertThat(forecastRepository.count()).isEqualTo(forecastCountAfterFirst);
        assertThat(replenishmentRepository.count()).isEqualTo(replenishmentCountAfterFirst);
        assertThat(reservationRepository.findByAccountIdOrderByCreatedAtDescIdDesc(demoAccount.getId())).hasSize((int) demoReservationCount);

        // Real account remains completely unchanged
        Account reloadedReal = accountRepository.findById(realUser.getId()).orElseThrow();
        assertThat(reloadedReal.getPasswordHash()).isEqualTo(realHash);
        assertThat(reloadedReal.getRole()).isEqualTo(AccountRole.USER);

        // Demo session can explore populated dashboard, inventory, transfers, procurement, forecasts, replenishment, and own reservations
        String token = JsonPath.read(
                mvc.perform(post("/api/v1/auth/demo")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.accessToken"
        );

        mvc.perform(get("/api/v1/dashboard/summary").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProducts").value(org.hamcrest.Matchers.greaterThanOrEqualTo(8)))
                .andExpect(jsonPath("$.totalLocations").value(org.hamcrest.Matchers.greaterThanOrEqualTo(4)))
                .andExpect(jsonPath("$.lowStockItems").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.activeReservations").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.pendingTransfers").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.pendingPurchaseOrders").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.pendingReplenishments").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.totalForecasts").value(org.hamcrest.Matchers.greaterThanOrEqualTo(6)));
    }
}

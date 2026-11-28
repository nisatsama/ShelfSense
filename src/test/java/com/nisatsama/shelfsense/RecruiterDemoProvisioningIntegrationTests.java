package com.nisatsama.shelfsense;

import com.jayway.jsonpath.JsonPath;
import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.demo.DemoDataSeeder;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.inventory.AdjustmentReason;
import com.nisatsama.shelfsense.inventory.Inventory;
import com.nisatsama.shelfsense.inventory.InventoryAdjustment;
import com.nisatsama.shelfsense.inventory.InventoryAdjustmentRepository;
import com.nisatsama.shelfsense.inventory.InventoryRepository;
import com.nisatsama.shelfsense.inventory.InventoryService;
import com.nisatsama.shelfsense.inventory.InventoryTransaction;
import com.nisatsama.shelfsense.inventory.InventoryTransactionRepository;
import com.nisatsama.shelfsense.inventory.InventoryTransactionType;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.procurement.PurchaseOrderRepository;
import com.nisatsama.shelfsense.procurement.Supplier;
import com.nisatsama.shelfsense.procurement.SupplierRepository;
import com.nisatsama.shelfsense.product.Product;
import com.nisatsama.shelfsense.product.ProductRepository;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendationRepository;
import com.nisatsama.shelfsense.reservation.ReservationRepository;
import com.nisatsama.shelfsense.transfer.InventoryTransfer;
import com.nisatsama.shelfsense.transfer.InventoryTransferRepository;
import com.nisatsama.shelfsense.transfer.TransferStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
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
    @Autowired InventoryService inventoryService;
    @Autowired InventoryTransactionRepository transactionRepository;
    @Autowired InventoryAdjustmentRepository adjustmentRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired InventoryTransferRepository transferRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired DemandForecastRepository forecastRepository;
    @Autowired ReplenishmentRecommendationRepository replenishmentRepository;

    @Test
    void repeatedProvisioningIsIdempotentAndDoesNotDuplicateOrOverwriteExistingAccounts() throws Exception {
        // Pre-existing normal user must never be altered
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

        // Execute seeding a second and third time -> zero duplicates
        demoDataSeeder.seedDemoData();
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

        assertInventoryLedgerConsistency();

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

    @Test
    void existingInventoryWithFewerThanThirtyUnitsIsPreservedSafely() {
        Product oats = ensureExistingProduct("FOODS_3_090", "Existing Oats", "FOODS", "4.50");
        Location wh = ensureExistingLocation("WH_WEST_01", "Existing WH", LocationType.WAREHOUSE);
        Inventory preExistingLow = inventoryService.create(oats.getId(), wh.getId(), 12);

        demoDataSeeder.seedDemoData();

        Inventory reloaded = inventoryRepository.findById(preExistingLow.getId()).orElseThrow();
        assertThat(reloaded.getOnHand()).isEqualTo(12);
        assertThat(reloaded.getReserved()).isZero();
        assertThat(transferRepository.existsByTransferNumber("DEMO-TRF-1001")).isFalse();
        assertThat(adjustmentRepository.findByIdempotencyKey("DEMO-ADJ-001")).isEmpty();
        assertInventoryLedgerConsistency();
    }

    @Test
    void existingInventoryWithSufficientNonDemoUnitsIsNeverSubtractedOrOverwritten() {
        Product oats = ensureExistingProduct("FOODS_3_090", "Real Operational Oats", "FOODS", "4.50");
        Location wh = ensureExistingLocation("WH_WEST_01", "Real Operational WH", LocationType.WAREHOUSE);
        Location dc = ensureExistingLocation("DC_CA_01", "Real Operational DC", LocationType.DISTRIBUTION_CENTER);
        Inventory preExistingWh = inventoryService.create(oats.getId(), wh.getId(), 120);
        Inventory preExistingDc = inventoryService.create(oats.getId(), dc.getId(), 50);

        demoDataSeeder.seedDemoData();

        assertThat(inventoryRepository.findById(preExistingWh.getId()).orElseThrow().getOnHand()).isEqualTo(120);
        assertThat(inventoryRepository.findById(preExistingDc.getId()).orElseThrow().getOnHand()).isEqualTo(50);
        assertThat(transferRepository.existsByTransferNumber("DEMO-TRF-1001")).isFalse();
        assertThat(adjustmentRepository.findByIdempotencyKey("DEMO-ADJ-001")).isEmpty();
        assertInventoryLedgerConsistency();
    }

    @Test
    void partiallySeededDatabaseCompletesSafelyWithConsistentBalancesAndLedger() {
        // Pre-seed catalog nodes, one supplier, one demo transfer (1003), and a proven demo inventory + adjustment (without 1001)
        Product oats = ensureExistingProduct("FOODS_3_090", "Organic Rolled Oats 1kg", "FOODS", "4.50");
        Product towels = ensureExistingProduct("HOUSE_2_088", "Bamboo Paper Towels 6-Roll", "HOUSEHOLD", "9.80");
        Location wh = ensureExistingLocation("WH_WEST_01", "West Coast Regional Warehouse", LocationType.WAREHOUSE);
        Location ca2 = ensureExistingLocation("CA_2", "Palo Alto Retail Store", LocationType.STORE);

        Supplier supplier = new Supplier();
        supplier.setCode("SUP-PACIFIC");
        supplier.setName("Pacific Natural Foods Co.");
        supplier.setLeadTimeDays(5);
        supplier.setActive(true);
        supplierRepository.saveAndFlush(supplier);

        Inventory demoWhOats = inventoryService.create(oats.getId(), wh.getId(), 260);
        InventoryTransaction adjTx = transactionRepository.append(InventoryTransaction.create(
                demoWhOats, InventoryTransactionType.ADJUSTMENT, 12, 0, null
        ));
        demoWhOats.setOnHand(272);
        inventoryRepository.saveAndFlush(demoWhOats);
        InventoryAdjustment adj = new InventoryAdjustment();
        adj.setInventory(demoWhOats);
        adj.setTransaction(adjTx);
        adj.setQuantityDelta(12);
        adj.setPreviousOnHand(260);
        adj.setNewOnHand(272);
        adj.setReason(AdjustmentReason.CYCLE_COUNT);
        adj.setIdempotencyKey("DEMO-ADJ-001");
        adjustmentRepository.saveAndFlush(adj);

        InventoryTransfer existing1003 = new InventoryTransfer();
        existing1003.setTransferNumber("DEMO-TRF-1003");
        existing1003.setProduct(towels);
        existing1003.setSourceLocation(wh);
        existing1003.setDestinationLocation(ca2);
        existing1003.setRequestedQuantity(15);
        existing1003.setStatus(TransferStatus.APPROVED);
        transferRepository.saveAndFlush(existing1003);

        // Run seeder to complete remaining items safely
        demoDataSeeder.seedDemoData();
        // Re-run again to verify idempotency on resumed state
        demoDataSeeder.seedDemoData();

        assertThat(transferRepository.existsByTransferNumber("DEMO-TRF-1001")).isTrue();
        assertThat(transferRepository.existsByTransferNumber("DEMO-TRF-1002")).isTrue();
        assertThat(transferRepository.existsByTransferNumber("DEMO-TRF-1003")).isTrue();
        assertThat(transferRepository.existsByTransferNumber("DEMO-TRF-1004")).isTrue();

        // 272 - 30 (DEMO-TRF-1001 TRANSFER_OUT) = 242
        Inventory reloadedWhOats = inventoryRepository.findById(demoWhOats.getId()).orElseThrow();
        assertThat(reloadedWhOats.getOnHand()).isEqualTo(242);
        assertInventoryLedgerConsistency();
    }

    private Product ensureExistingProduct(String sku, String name, String category, String price) {
        return productRepository.findBySku(sku).orElseGet(() -> {
            Product p = new Product();
            p.setSku(sku);
            p.setName(name);
            p.setCategory(category);
            p.setUnitPrice(new BigDecimal(price));
            p.setActive(true);
            return productRepository.saveAndFlush(p);
        });
    }

    private Location ensureExistingLocation(String code, String name, LocationType type) {
        return locationRepository.findByCode(code).orElseGet(() -> {
            Location l = new Location();
            l.setCode(code);
            l.setName(name);
            l.setType(type);
            return locationRepository.saveAndFlush(l);
        });
    }

    private void assertInventoryLedgerConsistency() {
        for (Inventory inv : inventoryRepository.findAll()) {
            List<InventoryTransaction> txs = transactionRepository.findByInventoryIdOrderByCreatedAtAscIdAsc(inv.getId());
            int ledgerOnHand = txs.stream().mapToInt(InventoryTransaction::getOnHandDelta).sum();
            int ledgerReserved = txs.stream().mapToInt(InventoryTransaction::getReservedDelta).sum();
            assertThat(inv.getOnHand()).isEqualTo(ledgerOnHand);
            assertThat(inv.getReserved()).isEqualTo(ledgerReserved);
            assertThat(inv.getReserved()).isBetween(0, inv.getOnHand());
        }
    }
}

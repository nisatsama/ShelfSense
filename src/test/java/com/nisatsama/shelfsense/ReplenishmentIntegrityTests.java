package com.nisatsama.shelfsense;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.demo.DemoDataSeeder;
import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.forecast.MlServiceClient;
import com.nisatsama.shelfsense.inventory.Inventory;
import com.nisatsama.shelfsense.inventory.InventoryRepository;
import com.nisatsama.shelfsense.inventory.InventoryService;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.procurement.PurchaseOrder;
import com.nisatsama.shelfsense.procurement.PurchaseOrderItem;
import com.nisatsama.shelfsense.procurement.PurchaseOrderRepository;
import com.nisatsama.shelfsense.procurement.PurchaseOrderStatus;
import com.nisatsama.shelfsense.procurement.Supplier;
import com.nisatsama.shelfsense.procurement.SupplierRepository;
import com.nisatsama.shelfsense.product.Product;
import com.nisatsama.shelfsense.product.ProductRepository;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendation;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendationRepository;
import com.nisatsama.shelfsense.replenishment.ReplenishmentService;
import com.nisatsama.shelfsense.replenishment.ReplenishmentStatus;
import com.nisatsama.shelfsense.transfer.InventoryTransfer;
import com.nisatsama.shelfsense.transfer.InventoryTransferRepository;
import com.nisatsama.shelfsense.transfer.TransferStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "shelfsense.demo.enabled=true",
        "shelfsense.demo.seed-on-startup=false"
})
class ReplenishmentIntegrityTests {

    @Autowired ReplenishmentService replenishmentService;
    @Autowired ReplenishmentRecommendationRepository replenishmentRepository;
    @Autowired DemoDataSeeder demoDataSeeder;
    @Autowired InventoryService inventoryService;
    @Autowired InventoryRepository inventoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired InventoryTransferRepository transferRepository;
    @Autowired DemandForecastRepository forecastRepository;
    @Autowired AccountRepository accountRepository;

    @MockitoBean
    MlServiceClient mlServiceClient;

    private Product product;
    private Location store;
    private Location warehouse;
    private Supplier supplier;
    private Account actor;

    @BeforeEach
    void setupFixture() {
        when(mlServiceClient.predictBatch(anyList())).thenReturn(List.of());

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        supplier = new Supplier();
        supplier.setCode("SUP-TEST-" + suffix);
        supplier.setName("Test Supplier");
        supplier.setLeadTimeDays(4); // avgDailyDemand=4.0 => safety=ceil(4*2*0.5)=4, ROP=4*4+4=20, target=4*18+4=76
        supplier.setActive(true);
        supplier = supplierRepository.saveAndFlush(supplier);

        product = new Product();
        product.setSku("REP-SKU-" + suffix);
        product.setName("Replenishment Integrity Product");
        product.setCategory("GROCERY");
        product.setUnitPrice(new BigDecimal("10.00"));
        product.setPreferredSupplier(supplier);
        product = productRepository.saveAndFlush(product);

        warehouse = new Location();
        warehouse.setCode("WH-REP-" + suffix);
        warehouse.setName("Warehouse");
        warehouse.setType(LocationType.WAREHOUSE);
        warehouse = locationRepository.saveAndFlush(warehouse);

        store = new Location();
        store.setCode("ST-REP-" + suffix);
        store.setName("Store");
        store.setType(LocationType.STORE);
        store = locationRepository.saveAndFlush(store);

        actor = new Account();
        actor.setLoginIdentifier("rep-actor-" + suffix + "@example.com");
        actor.setPasswordHash("unused");
        actor.setRole(AccountRole.ADMIN);
        actor.setEnabled(true);
        actor = accountRepository.saveAndFlush(actor);

        DemandForecast df = new DemandForecast();
        df.setProduct(product);
        df.setLocation(store);
        df.setHorizonDays(28);
        df.setPredictedDailyDemand(new BigDecimal("4.0000"));
        df.setPredictedTotalDemand(new BigDecimal("112.0000"));
        df.setModelVersion("shelfsense-m5-hgbr-1.0.0");
        df.setSource("ML_SERVICE");
        df.setGeneratedAt(LocalDateTime.now());
        df.setDailyBreakdownJson("[]");
        forecastRepository.saveAndFlush(df);
    }

    @Test
    void effectiveStockBelowReorderPointGeneratesExactTargetDeficit() {
        Inventory inv = inventoryService.create(product.getId(), store.getId(), 15); // available=15 <= ROP 20

        ReplenishmentService.ReplenishmentCalculation calc = replenishmentService.calculateMetrics(
                inv, new BigDecimal("4.0000"), 4, 14
        );
        assertThat(calc.safetyStock()).isEqualTo(4);
        assertThat(calc.reorderPoint()).isEqualTo(20);
        assertThat(calc.targetStock()).isEqualTo(76);
        assertThat(calc.effectiveStock()).isEqualTo(15);
        assertThat(calc.needsReplenishment()).isTrue();
        assertThat(calc.recommendedQuantity()).isEqualTo(61);

        List<ReplenishmentRecommendation> generated = replenishmentService.generateRecommendations(null, null, null);
        ReplenishmentRecommendation rec = generated.stream()
                .filter(r -> r.getProduct().getId().equals(product.getId()) && r.getLocation().getId().equals(store.getId()))
                .findFirst().orElseThrow();
        assertThat(rec.getRecommendedQuantity()).isEqualTo(61);
        assertThat(rec.getReorderPoint()).isEqualTo(20);
    }

    @Test
    void effectiveStockAboveReorderPointAndAboveTargetStockDoNotGeneratePositiveRecommendations() {
        // Above ROP (available=25 > 20, below target 76)
        Inventory aboveRop = inventoryService.create(product.getId(), store.getId(), 25);
        ReplenishmentService.ReplenishmentCalculation calcAboveRop = replenishmentService.calculateMetrics(
                aboveRop, new BigDecimal("4.0000"), 4, 14
        );
        assertThat(calcAboveRop.needsReplenishment()).isFalse();

        // Above Target Stock (available=90 > target 76)
        aboveRop.setOnHand(90);
        inventoryRepository.saveAndFlush(aboveRop);
        ReplenishmentService.ReplenishmentCalculation calcAboveTarget = replenishmentService.calculateMetrics(
                aboveRop, new BigDecimal("4.0000"), 4, 14
        );
        assertThat(calcAboveTarget.needsReplenishment()).isFalse();
        assertThat(calcAboveTarget.recommendedQuantity()).isZero();

        List<ReplenishmentRecommendation> generated = replenishmentService.generateRecommendations(null, null, null);
        assertThat(generated).noneMatch(r ->
                r.getProduct().getId().equals(product.getId()) && r.getLocation().getId().equals(store.getId()));
    }

    @Test
    void incomingPoAndTransferQuantitiesAndReservedStockAreCountedOnceWithoutDoubleCounting() {
        // onHand=30, reserved=18 => available=12 (<= ROP 20 on its own)
        Inventory inv = inventoryService.create(product.getId(), store.getId(), 30);
        inv.setReserved(18);
        inv = inventoryRepository.saveAndFlush(inv);

        // Open PO: ordered 20, received 12 => incomingPo = 8
        PurchaseOrder openPo = new PurchaseOrder();
        openPo.setPoNumber("PO-TST-" + UUID.randomUUID().toString().substring(0, 8));
        openPo.setSupplier(supplier);
        openPo.setDestinationLocation(store);
        openPo.setStatus(PurchaseOrderStatus.PARTIALLY_RECEIVED);
        openPo.setTotalAmount(new BigDecimal("200.00"));
        openPo.setCreatedByAccountId(actor.getId());
        PurchaseOrderItem poItem = new PurchaseOrderItem();
        poItem.setProduct(product);
        poItem.setOrderedQuantity(20);
        poItem.setReceivedQuantity(12);
        poItem.setUnitCost(new BigDecimal("10.00"));
        openPo.addItem(poItem);
        purchaseOrderRepository.saveAndFlush(openPo);

        // In-transit transfer: dispatched 10, received 4, damaged 1 => incomingTransfer = 5
        InventoryTransfer inTransit = new InventoryTransfer();
        inTransit.setTransferNumber("TRF-INT-" + UUID.randomUUID().toString().substring(0, 8));
        inTransit.setProduct(product);
        inTransit.setSourceLocation(warehouse);
        inTransit.setDestinationLocation(store);
        inTransit.setRequestedQuantity(10);
        inTransit.setDispatchedQuantity(10);
        inTransit.setReceivedQuantity(4);
        inTransit.setDamagedQuantity(1);
        inTransit.setStatus(TransferStatus.PARTIALLY_RECEIVED);
        inTransit.setCreatedByAccountId(actor.getId());
        transferRepository.saveAndFlush(inTransit);

        // Approved transfer (not yet dispatched): requested = 3
        InventoryTransfer approvedTrf = new InventoryTransfer();
        approvedTrf.setTransferNumber("TRF-APP-" + UUID.randomUUID().toString().substring(0, 8));
        approvedTrf.setProduct(product);
        approvedTrf.setSourceLocation(warehouse);
        approvedTrf.setDestinationLocation(store);
        approvedTrf.setRequestedQuantity(3);
        approvedTrf.setStatus(TransferStatus.APPROVED);
        approvedTrf.setCreatedByAccountId(actor.getId());
        transferRepository.saveAndFlush(approvedTrf);

        // effectiveStock = available(12) + po(8) + transfer(5 + 3 = 8) = 28 (> ROP 20)
        ReplenishmentService.ReplenishmentCalculation calc = replenishmentService.calculateMetrics(
                inv, new BigDecimal("4.0000"), 4, 14
        );
        assertThat(calc.availableStock()).isEqualTo(12);
        assertThat(calc.reservedStock()).isEqualTo(18);
        assertThat(calc.incomingPoQuantity()).isEqualTo(8);
        assertThat(calc.incomingTransferQuantity()).isEqualTo(8);
        assertThat(calc.incomingStock()).isEqualTo(16);
        assertThat(calc.effectiveStock()).isEqualTo(28);
        assertThat(calc.needsReplenishment()).isFalse();
        assertThat(calc.recommendedQuantity()).isEqualTo(48); // target 76 - effective 28
    }

    @Test
    void demoSeederEnforcesBusinessRulesAndIdempotencyAcrossAllSeededRecommendations() {
        demoDataSeeder.seedDemoData();
        long countAfterFirst = replenishmentRepository.count();

        demoDataSeeder.seedDemoData();
        assertThat(replenishmentRepository.count()).isEqualTo(countAfterFirst);

        List<ReplenishmentRecommendation> seeded = replenishmentRepository.findAll();
        assertThat(seeded).hasSizeGreaterThanOrEqualTo(30);
        assertThat(seeded).allSatisfy(r -> {
            int effectiveStock = r.getAvailableStock() + r.getIncomingStock();
            assertThat(r.getRecommendedQuantity()).isPositive();
            assertThat(effectiveStock).isLessThan(r.getTargetStock());
            assertThat(r.getRecommendedQuantity()).isEqualTo(r.getTargetStock() - effectiveStock);
            if (r.getStatus() == ReplenishmentStatus.PENDING || r.getStatus() == ReplenishmentStatus.APPROVED) {
                assertThat(effectiveStock).isLessThanOrEqualTo(r.getReorderPoint());
            }
        });
    }
}

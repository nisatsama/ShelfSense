package com.nisatsama.shelfsense.demo;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.auth.DemoProperties;
import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.inventory.AdjustmentReason;
import com.nisatsama.shelfsense.inventory.Inventory;
import com.nisatsama.shelfsense.inventory.InventoryAdjustment;
import com.nisatsama.shelfsense.inventory.InventoryAdjustmentRepository;
import com.nisatsama.shelfsense.inventory.InventoryRepository;
import com.nisatsama.shelfsense.inventory.InventoryTransaction;
import com.nisatsama.shelfsense.inventory.InventoryTransactionRepository;
import com.nisatsama.shelfsense.inventory.InventoryTransactionType;
import com.nisatsama.shelfsense.location.Location;
import com.nisatsama.shelfsense.location.LocationRepository;
import com.nisatsama.shelfsense.location.LocationType;
import com.nisatsama.shelfsense.procurement.GoodsReceipt;
import com.nisatsama.shelfsense.procurement.GoodsReceiptItem;
import com.nisatsama.shelfsense.procurement.GoodsReceiptRepository;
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
import com.nisatsama.shelfsense.reservation.Reservation;
import com.nisatsama.shelfsense.reservation.ReservationRepository;
import com.nisatsama.shelfsense.reservation.ReservationStatus;
import com.nisatsama.shelfsense.transfer.InventoryTransfer;
import com.nisatsama.shelfsense.transfer.InventoryTransferRepository;
import com.nisatsama.shelfsense.transfer.TransferStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Idempotently provisions the dedicated recruiter demo account and an interconnected enterprise retail dataset:
 * 7 locations, 15 suppliers, 120 products across 6 categories, ~500 inventory records, ledger-consistent
 * adjustments/sales/reservations/transfers/purchase orders/goods receipts, 210 days of historical demand,
 * real FastAPI ML forecasts, and forecast-driven replenishment recommendations.
 */
@Service
public class DemoDataSeeder {

    public static final String DEMO_FORECAST_SOURCE = DemoForecastProvisioningService.BASELINE_SOURCE;
    private static final String DEMO_ADJUSTMENT_KEY_PREFIX = "DEMO-ADJ-";
    private static final String DEMO_RECEIPT_KEY_PREFIX = "DEMO-DEMO-GRN-";

    private final DemoProperties demoProperties;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final ProductRepository productRepository;
    private final LocationRepository locationRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final InventoryAdjustmentRepository adjustmentRepository;
    private final ReservationRepository reservationRepository;
    private final InventoryTransferRepository transferRepository;
    private final SupplierRepository supplierRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final GoodsReceiptRepository goodsReceiptRepository;
    private final DemandForecastRepository forecastRepository;
    private final ReplenishmentRecommendationRepository replenishmentRepository;
    private final ReplenishmentService replenishmentService;
    private final DemoHistoricalDemandSeeder historicalDemandSeeder;
    private final DemoForecastProvisioningService forecastProvisioningService;
    private final Clock clock;

    public DemoDataSeeder(
            DemoProperties demoProperties,
            AccountRepository accountRepository,
            PasswordEncoder passwordEncoder,
            ProductRepository productRepository,
            LocationRepository locationRepository,
            InventoryRepository inventoryRepository,
            InventoryTransactionRepository transactionRepository,
            InventoryAdjustmentRepository adjustmentRepository,
            ReservationRepository reservationRepository,
            InventoryTransferRepository transferRepository,
            SupplierRepository supplierRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            GoodsReceiptRepository goodsReceiptRepository,
            DemandForecastRepository forecastRepository,
            ReplenishmentRecommendationRepository replenishmentRepository,
            ReplenishmentService replenishmentService,
            DemoHistoricalDemandSeeder historicalDemandSeeder,
            DemoForecastProvisioningService forecastProvisioningService,
            Clock clock
    ) {
        this.demoProperties = demoProperties;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.productRepository = productRepository;
        this.locationRepository = locationRepository;
        this.inventoryRepository = inventoryRepository;
        this.transactionRepository = transactionRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.reservationRepository = reservationRepository;
        this.transferRepository = transferRepository;
        this.supplierRepository = supplierRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.goodsReceiptRepository = goodsReceiptRepository;
        this.forecastRepository = forecastRepository;
        this.replenishmentRepository = replenishmentRepository;
        this.replenishmentService = replenishmentService;
        this.historicalDemandSeeder = historicalDemandSeeder;
        this.forecastProvisioningService = forecastProvisioningService;
        this.clock = clock;
    }

    @Transactional
    public Account seedDemoData() {
        Account demoAccount = ensureDemoAccount();

        Map<String, Supplier> suppliers = seedSuppliers();
        Map<String, Product> products = seedProducts(suppliers);
        Map<String, Location> locations = seedLocations();

        Set<Long> demoOwnedInventoryIds = seedInventory(products, locations);
        seedAdjustments(products, locations, demoAccount, demoOwnedInventoryIds);
        seedReservations(products, locations, demoAccount, demoOwnedInventoryIds);
        seedTransfers(products, locations, demoAccount, demoOwnedInventoryIds);
        Map<String, PurchaseOrder> purchaseOrders = seedPurchaseOrders(products, locations, suppliers, demoAccount, demoOwnedInventoryIds);

        historicalDemandSeeder.seedHistoricalDemand(products, locations);
        forecastProvisioningService.provisionDemoForecasts("STARTUP_SEED");

        seedReplenishments(products, locations, suppliers, purchaseOrders, demoOwnedInventoryIds);

        return demoAccount;
    }

    private Account ensureDemoAccount() {
        String identifier = demoProperties.getAccountIdentifier();
        return accountRepository.findByLoginIdentifier(identifier).orElseGet(() -> {
            Account account = new Account();
            account.setLoginIdentifier(identifier);
            account.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString() + UUID.randomUUID()));
            account.setRole(AccountRole.USER);
            account.setEnabled(true);
            return accountRepository.saveAndFlush(account);
        });
    }

    private Map<String, Supplier> seedSuppliers() {
        Map<String, Supplier> existing = new HashMap<>();
        for (Supplier s : supplierRepository.findAll()) {
            existing.put(s.getCode(), s);
        }
        Map<String, Supplier> map = new LinkedHashMap<>();
        for (DemoCatalogData.SupplierSpec spec : DemoCatalogData.suppliers()) {
            Supplier supplier = existing.get(spec.code());
            if (supplier == null) {
                Supplier s = new Supplier();
                s.setCode(spec.code());
                s.setName(spec.name());
                s.setContactEmail(spec.email());
                s.setPhone(spec.phone());
                s.setAddress(spec.address());
                s.setLeadTimeDays(spec.leadTimeDays());
                s.setActive(true);
                supplier = supplierRepository.saveAndFlush(s);
            }
            map.put(spec.code(), supplier);
        }
        return map;
    }

    private Map<String, Product> seedProducts(Map<String, Supplier> suppliers) {
        Map<String, Product> existing = new HashMap<>();
        for (Product p : productRepository.findAll()) {
            existing.put(p.getSku(), p);
        }
        Map<String, Product> map = new LinkedHashMap<>();
        for (DemoCatalogData.ProductSpec spec : DemoCatalogData.products()) {
            Product product = existing.get(spec.sku());
            if (product == null) {
                Product p = new Product();
                p.setSku(spec.sku());
                p.setName(spec.name());
                p.setCategory(spec.category());
                p.setUnitPrice(new BigDecimal(spec.unitPrice()));
                p.setActive(true);
                p.setPreferredSupplier(suppliers.get(spec.supplierCode()));
                product = productRepository.saveAndFlush(p);
            }
            map.put(spec.sku(), product);
        }
        return map;
    }

    private Map<String, Location> seedLocations() {
        Map<String, Location> existing = new HashMap<>();
        for (Location l : locationRepository.findAll()) {
            existing.put(l.getCode(), l);
        }
        Map<String, Location> map = new LinkedHashMap<>();
        for (DemoCatalogData.LocationSpec spec : DemoCatalogData.locations()) {
            Location location = existing.get(spec.code());
            if (location == null) {
                Location l = new Location();
                l.setCode(spec.code());
                l.setName(spec.name());
                l.setType(spec.type());
                l.setAddress(spec.address());
                location = locationRepository.saveAndFlush(l);
            }
            map.put(spec.code(), location);
        }
        return map;
    }

    private Set<Long> seedInventory(Map<String, Product> products, Map<String, Location> locations) {
        Map<String, Inventory> existingByPair = new HashMap<>();
        for (Inventory inv : inventoryRepository.findAllByOrderByIdAsc()) {
            existingByPair.put(inv.getProduct().getId() + ":" + inv.getLocation().getId(), inv);
        }

        Set<Long> demoAdjustmentInventoryIds = new HashSet<>();
        for (InventoryAdjustment adj : adjustmentRepository.findAll()) {
            if (adj.getIdempotencyKey() != null && adj.getIdempotencyKey().startsWith(DEMO_ADJUSTMENT_KEY_PREFIX)) {
                demoAdjustmentInventoryIds.add(adj.getInventory().getId());
            }
        }
        Set<String> demoReceiptPairs = new HashSet<>();
        for (GoodsReceipt gr : goodsReceiptRepository.findAll()) {
            if (gr.getIdempotencyKey() != null && gr.getIdempotencyKey().startsWith(DEMO_RECEIPT_KEY_PREFIX)) {
                Long locId = gr.getPurchaseOrder().getDestinationLocation().getId();
                for (GoodsReceiptItem item : gr.getItems()) {
                    demoReceiptPairs.add(locId + ":" + item.getProduct().getId());
                }
            }
        }

        Set<Long> demoOwnedInventoryIds = new HashSet<>();

        // Core baseline records preserved for test compatibility and predictable KPIs
        ensureInventory(products.get("FOODS_3_090"), locations.get("WH_WEST_01"), 260, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("FOODS_1_218"), locations.get("WH_WEST_01"), 180, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("WH_WEST_01"), 220, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("HOUSE_1_301"), locations.get("WH_WEST_01"), 150, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("HOUSE_2_088"), locations.get("WH_WEST_01"), 190, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);

        ensureInventory(products.get("FOODS_3_090"), locations.get("DC_CA_01"), 95, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("DC_CA_01"), 84, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("CARE_1_055"), locations.get("DC_CA_01"), 110, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);

        ensureInventory(products.get("FOODS_3_090"), locations.get("CA_1"), 16, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("FOODS_2_144"), locations.get("CA_1"), 4, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("FOODS_1_218"), locations.get("CA_1"), 38, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("CA_1"), 14, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("HOUSE_1_301"), locations.get("CA_1"), 42, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);

        ensureInventory(products.get("FOODS_3_090"), locations.get("CA_2"), 3, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("CA_2"), 19, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_2_115"), locations.get("CA_2"), 54, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
        ensureInventory(products.get("CARE_1_055"), locations.get("CA_2"), 9, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);

        // Expand deterministically across all 7 locations & 120 SKUs (~515 inventory records total)
        List<DemoCatalogData.ProductSpec> specs = DemoCatalogData.products();
        Location whWest = locations.get("WH_WEST_01");
        Location whCentral = locations.get("WH_CENTRAL_01");
        Location dcCa = locations.get("DC_CA_01");
        Location ca1 = locations.get("CA_1");
        Location ca2 = locations.get("CA_2");
        Location ca3 = locations.get("CA_3");
        Location tx1 = locations.get("TX_1");

        for (int idx = 0; idx < specs.size(); idx++) {
            DemoCatalogData.ProductSpec spec = specs.get(idx);
            Product p = products.get(spec.sku());

            int whWestQty = 140 + ((idx * 17) % 210);
            ensureInventory(p, whWest, whWestQty, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);

            if (idx % 3 != 2) {
                int whCentQty = 110 + ((idx * 13) % 160);
                ensureInventory(p, whCentral, whCentQty, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
            }

            if (idx % 4 != 3) {
                int dcQty = (idx % 19 == 0) ? 14 : 65 + ((idx * 11) % 115);
                ensureInventory(p, dcCa, dcQty, 0, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
            }

            if (idx % 5 != 4) {
                int qty = storeStockLevel(idx, 1);
                int recentSales = qty >= 10 ? 6 + (idx % 7) : 0;
                ensureInventory(p, ca1, qty, recentSales, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
            }

            if (idx % 2 == 0) {
                int qty = storeStockLevel(idx, 2);
                int recentSales = qty >= 10 ? 5 + (idx % 6) : 0;
                ensureInventory(p, ca2, qty, recentSales, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
            }

            if (idx % 2 == 1 || idx < 8) {
                int qty = storeStockLevel(idx, 3);
                int recentSales = qty >= 10 ? 4 + (idx % 8) : 0;
                ensureInventory(p, ca3, qty, recentSales, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
            }

            if (idx % 5 < 2) {
                int qty = storeStockLevel(idx, 4);
                int recentSales = qty >= 10 ? 4 + (idx % 5) : 0;
                ensureInventory(p, tx1, qty, recentSales, existingByPair, demoAdjustmentInventoryIds, demoReceiptPairs, demoOwnedInventoryIds);
            }
        }

        return demoOwnedInventoryIds;
    }

    private static int storeStockLevel(int idx, int storeOffset) {
        int slot = (idx * 7 + storeOffset * 3) % 23;
        if (slot == 0) return 0;                // Out-of-stock (~4%)
        if (slot <= 2) return 2 + (idx % 3);    // Critical 2..4 (~9%)
        if (slot <= 6) return 8 + (idx % 11);   // Low stock 8..18 (~17%)
        return 26 + ((idx * 9 + storeOffset * 5) % 62); // Healthy 26..87 (~70%)
    }

    private Inventory ensureInventory(
            Product product,
            Location location,
            int targetOnHand,
            int recentSaleUnits,
            Map<String, Inventory> existingByPair,
            Set<Long> demoAdjustmentInventoryIds,
            Set<String> demoReceiptPairs,
            Set<Long> demoOwnedInventoryIds
    ) {
        String key = product.getId() + ":" + location.getId();
        Inventory existing = existingByPair.get(key);
        if (existing != null) {
            if (demoAdjustmentInventoryIds.contains(existing.getId())
                    || demoReceiptPairs.contains(location.getId() + ":" + product.getId())) {
                demoOwnedInventoryIds.add(existing.getId());
            }
            return existing;
        }

        int initialStock = targetOnHand + Math.max(0, recentSaleUnits);
        Inventory inv = new Inventory();
        inv.setProduct(product);
        inv.setLocation(location);
        inv.setOnHand(initialStock);
        inv.setReserved(0);
        Inventory saved = inventoryRepository.saveAndFlush(inv);
        transactionRepository.append(InventoryTransaction.create(
                saved, InventoryTransactionType.INITIAL_STOCK, initialStock, 0, null
        ));
        if (recentSaleUnits > 0) {
            int firstDaySale = Math.max(1, recentSaleUnits / 2);
            int secondDaySale = recentSaleUnits - firstDaySale;
            transactionRepository.append(InventoryTransaction.create(
                    saved, InventoryTransactionType.SALE, -firstDaySale, 0, null
            ));
            if (secondDaySale > 0) {
                transactionRepository.append(InventoryTransaction.create(
                        saved, InventoryTransactionType.SALE, -secondDaySale, 0, null
                ));
            }
            saved.setOnHand(targetOnHand);
            saved = inventoryRepository.saveAndFlush(saved);
        }
        existingByPair.put(key, saved);
        demoOwnedInventoryIds.add(saved.getId());
        return saved;
    }

    private void seedAdjustments(
            Map<String, Product> products,
            Map<String, Location> locations,
            Account demoAccount,
            Set<Long> demoOwnedInventoryIds
    ) {
        ensureAdjustment("DEMO-ADJ-001", products.get("FOODS_3_090"), locations.get("WH_WEST_01"), 12, AdjustmentReason.CYCLE_COUNT, "Scheduled Q4 pallet reconciliation (+12 units)", demoAccount, demoOwnedInventoryIds);
        ensureAdjustment("DEMO-ADJ-002", products.get("HOUSE_1_301"), locations.get("WH_WEST_01"), -4, AdjustmentReason.DAMAGE, "Damaged outer cases removed during warehouse inspection", demoAccount, demoOwnedInventoryIds);
        ensureAdjustment("DEMO-ADJ-003", products.get("BEV_1_042"), locations.get("WH_WEST_01"), 8, AdjustmentReason.RESTOCK_CORRECTION, "Inbound dock miscount reconciliation (+8 cases)", demoAccount, demoOwnedInventoryIds);
        ensureAdjustment("DEMO-ADJ-004", products.get("FOODS_1_218"), locations.get("DC_CA_01"), -2, AdjustmentReason.DAMAGE, "Broken glass seal removed at cross-dock", demoAccount, demoOwnedInventoryIds);
        ensureAdjustment("DEMO-ADJ-005", products.get("ELEC_1_001"), locations.get("WH_WEST_01"), 5, AdjustmentReason.CYCLE_COUNT, "Electronics cage cycle audit (+5 units)", demoAccount, demoOwnedInventoryIds);
        ensureAdjustment("DEMO-ADJ-006", products.get("STAT_1_001"), locations.get("WH_CENTRAL_01"), -3, AdjustmentReason.SHRINKAGE, "Missing carton unit count correction", demoAccount, demoOwnedInventoryIds);
        ensureAdjustment("DEMO-ADJ-007", products.get("CARE_1_055"), locations.get("DC_CA_01"), 6, AdjustmentReason.RETURN_RESTOCK, "Verified unopened store return restocked", demoAccount, demoOwnedInventoryIds);
        ensureAdjustment("DEMO-ADJ-008", products.get("GROC_1_005"), locations.get("WH_CENTRAL_01"), 10, AdjustmentReason.CYCLE_COUNT, "Pantry bin count adjustment", demoAccount, demoOwnedInventoryIds);
    }

    private void ensureAdjustment(
            String idempotencyKey,
            Product product,
            Location location,
            int delta,
            AdjustmentReason reason,
            String notes,
            Account actor,
            Set<Long> demoOwnedInventoryIds
    ) {
        if (product == null || location == null || adjustmentRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
            return;
        }
        Inventory inv = inventoryRepository.findByProductIdAndLocationId(product.getId(), location.getId()).orElse(null);
        if (inv == null || !demoOwnedInventoryIds.contains(inv.getId())) {
            return;
        }
        int previousOnHand = inv.getOnHand();
        int newOnHand = previousOnHand + delta;
        if (newOnHand < 0 || newOnHand < inv.getReserved()) {
            return;
        }
        inv.setOnHand(newOnHand);
        inventoryRepository.saveAndFlush(inv);

        InventoryTransaction tx = transactionRepository.append(InventoryTransaction.create(
                inv, InventoryTransactionType.ADJUSTMENT, delta, 0, null
        ));

        InventoryAdjustment adj = new InventoryAdjustment();
        adj.setInventory(inv);
        adj.setTransaction(tx);
        adj.setQuantityDelta(delta);
        adj.setPreviousOnHand(previousOnHand);
        adj.setNewOnHand(newOnHand);
        adj.setReason(reason);
        adj.setNotes(notes);
        adj.setIdempotencyKey(idempotencyKey);
        adj.setPerformedByAccountId(actor.getId());
        adjustmentRepository.saveAndFlush(adj);
    }

    private void seedReservations(
            Map<String, Product> products,
            Map<String, Location> locations,
            Account demoAccount,
            Set<Long> demoOwnedInventoryIds
    ) {
        if (!reservationRepository.findByAccountIdOrderByCreatedAtDescIdDesc(demoAccount.getId()).isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);

        // Preserve original 5 reservations
        createDemoReservation(products.get("FOODS_3_090"), locations.get("CA_1"), 4, ReservationStatus.ACTIVE, now.minusMinutes(2), now.plusDays(7), demoAccount, demoOwnedInventoryIds);
        createDemoReservation(products.get("BEV_1_042"), locations.get("CA_2"), 3, ReservationStatus.ACTIVE, now.minusMinutes(1), now.plusDays(7), demoAccount, demoOwnedInventoryIds);
        createDemoReservation(products.get("FOODS_1_218"), locations.get("CA_1"), 5, ReservationStatus.CONFIRMED, now.minusHours(4), now.minusHours(3).minusMinutes(50), demoAccount, demoOwnedInventoryIds);
        createDemoReservation(products.get("HOUSE_1_301"), locations.get("CA_1"), 2, ReservationStatus.RELEASED, now.minusHours(6), now.minusHours(5).minusMinutes(50), demoAccount, demoOwnedInventoryIds);
        createDemoReservation(products.get("BEV_2_115"), locations.get("CA_2"), 2, ReservationStatus.EXPIRED, now.minusDays(1), now.minusDays(1).plusMinutes(10), demoAccount, demoOwnedInventoryIds);

        // Expand up to 48 realistic reservations across stores
        List<DemoCatalogData.ProductSpec> specs = DemoCatalogData.products();
        List<Location> stores = List.of(locations.get("CA_1"), locations.get("CA_2"), locations.get("CA_3"), locations.get("TX_1"));
        int created = 5;
        for (int i = 8; i < specs.size() && created < 48; i++) {
            Product p = products.get(specs.get(i).sku());
            for (int s = 0; s < stores.size() && created < 48; s++) {
                Location store = stores.get((i + s) % stores.size());
                ReservationStatus st = switch (created % 4) {
                    case 0 -> ReservationStatus.ACTIVE;
                    case 1 -> ReservationStatus.CONFIRMED;
                    case 2 -> ReservationStatus.RELEASED;
                    default -> ReservationStatus.EXPIRED;
                };
                int qty = 2 + (created % 4);
                LocalDateTime createdAt = now.minusHours(created * 2L);
                LocalDateTime expiresAt = st == ReservationStatus.ACTIVE ? now.plusDays(5 + (created % 4)) : createdAt.plusMinutes(20);
                if (createDemoReservation(p, store, qty, st, createdAt, expiresAt, demoAccount, demoOwnedInventoryIds)) {
                    created++;
                    break;
                }
            }
        }
    }

    private boolean createDemoReservation(
            Product product,
            Location location,
            int quantity,
            ReservationStatus targetStatus,
            LocalDateTime createdAt,
            LocalDateTime expiresAt,
            Account owner,
            Set<Long> demoOwnedInventoryIds
    ) {
        if (product == null || location == null) {
            return false;
        }
        Inventory inv = inventoryRepository.findByProductIdAndLocationId(product.getId(), location.getId()).orElse(null);
        if (inv == null || !demoOwnedInventoryIds.contains(inv.getId()) || inv.getAvailable() < quantity) {
            return false;
        }
        Reservation r = new Reservation();
        r.setProduct(product);
        r.setLocation(location);
        r.setQuantity(quantity);
        r.setStatus(targetStatus);
        r.setCreatedAt(createdAt);
        r.setExpiresAt(expiresAt);
        r.setAccountId(owner.getId());
        Reservation saved = reservationRepository.saveAndFlush(r);

        if (targetStatus == ReservationStatus.ACTIVE) {
            inv.setReserved(inv.getReserved() + quantity);
            inventoryRepository.saveAndFlush(inv);
            transactionRepository.append(InventoryTransaction.create(
                    inv, InventoryTransactionType.RESERVATION_CREATED, 0, quantity, saved.getId()
            ));
        } else {
            transactionRepository.append(InventoryTransaction.create(
                    inv, InventoryTransactionType.RESERVATION_CREATED, 0, quantity, saved.getId()
            ));
            if (targetStatus == ReservationStatus.CONFIRMED) {
                inv.setOnHand(inv.getOnHand() - quantity);
                inventoryRepository.saveAndFlush(inv);
                transactionRepository.append(InventoryTransaction.create(
                        inv, InventoryTransactionType.RESERVATION_CONFIRMED, -quantity, -quantity, saved.getId()
                ));
            } else if (targetStatus == ReservationStatus.RELEASED) {
                transactionRepository.append(InventoryTransaction.create(
                        inv, InventoryTransactionType.RESERVATION_RELEASED, 0, -quantity, saved.getId()
                ));
            } else if (targetStatus == ReservationStatus.EXPIRED) {
                transactionRepository.append(InventoryTransaction.create(
                        inv, InventoryTransactionType.RESERVATION_EXPIRED, 0, -quantity, saved.getId()
                ));
            }
        }
        return true;
    }

    private void seedTransfers(
            Map<String, Product> products,
            Map<String, Location> locations,
            Account actor,
            Set<Long> demoOwnedInventoryIds
    ) {
        LocalDateTime now = LocalDateTime.now(clock);

        // Preserve original 4 transfers for test compatibility
        seedDispatchedOrReceivedTransfer("DEMO-TRF-1001", products.get("FOODS_3_090"), locations.get("WH_WEST_01"), locations.get("DC_CA_01"),
                30, 29, 1, TransferStatus.RECEIVED, "Regional replenishment batch; 1 carton dented in transit", now.minusDays(2), now.minusDays(1), actor, demoOwnedInventoryIds);
        seedDispatchedOrReceivedTransfer("DEMO-TRF-1002", products.get("BEV_1_042"), locations.get("DC_CA_01"), locations.get("CA_1"),
                18, 0, 0, TransferStatus.IN_TRANSIT, "Flagship store cold-brew restock in transit", now.minusHours(5), null, actor, demoOwnedInventoryIds);
        seedPlannedTransfer("DEMO-TRF-1003", products.get("HOUSE_2_088"), locations.get("WH_WEST_01"), locations.get("CA_2"),
                15, TransferStatus.APPROVED, "Approved for morning truck dispatch", actor);
        seedPlannedTransfer("DEMO-TRF-1004", products.get("CARE_1_055"), locations.get("DC_CA_01"), locations.get("CA_1"),
                12, TransferStatus.CREATED, "Requested for weekend promotion", actor);

        // Expand 20 more transfers (total 24 transfers) across network
        List<DemoCatalogData.ProductSpec> specs = DemoCatalogData.products();
        Location whWest = locations.get("WH_WEST_01");
        Location whCentral = locations.get("WH_CENTRAL_01");
        Location dcCa = locations.get("DC_CA_01");
        List<Location> stores = List.of(locations.get("CA_1"), locations.get("CA_2"), locations.get("CA_3"), locations.get("TX_1"));

        for (int num = 1005; num <= 1024; num++) {
            String trfNum = "DEMO-TRF-" + num;
            if (transferRepository.existsByTransferNumber(trfNum)) {
                continue;
            }
            int idx = (num * 5) % specs.size();
            Product prod = products.get(specs.get(idx).sku());
            Location dst = (num % 4 == 0) ? dcCa : stores.get(num % stores.size());
            Location src = (dst.equals(dcCa) || dst.getCode().startsWith("TX")) ? whCentral : whWest;
            if (inventoryRepository.findByProductIdAndLocationId(prod.getId(), src.getId()).isEmpty()) {
                src = whWest;
            }
            if (inventoryRepository.findByProductIdAndLocationId(prod.getId(), dst.getId()).isEmpty()) {
                dst = dcCa;
            }
            if (src.equals(dst)) {
                continue;
            }
            int qty = 10 + (num % 18);
            int stage = num % 5;
            if (stage == 0) {
                seedDispatchedOrReceivedTransfer(trfNum, prod, src, dst, qty, qty, 0, TransferStatus.RECEIVED,
                        "Scheduled inter-facility stock rebalance", now.minusDays(4), now.minusDays(2), actor, demoOwnedInventoryIds);
            } else if (stage == 1) {
                int rcv = Math.max(4, qty / 2);
                seedDispatchedOrReceivedTransfer(trfNum, prod, src, dst, qty, rcv, 0, TransferStatus.PARTIALLY_RECEIVED,
                        "First pallet checked in; trailing split arriving tomorrow", now.minusDays(1), now.minusHours(6), actor, demoOwnedInventoryIds);
            } else if (stage == 2) {
                seedDispatchedOrReceivedTransfer(trfNum, prod, src, dst, qty, 0, 0, TransferStatus.IN_TRANSIT,
                        "Carrier en route to retail store dock", now.minusHours(8), null, actor, demoOwnedInventoryIds);
            } else if (stage == 3) {
                seedPlannedTransfer(trfNum, prod, src, dst, qty, TransferStatus.APPROVED,
                        "Approved warehouse allocation awaiting pick", actor);
            } else {
                seedPlannedTransfer(trfNum, prod, src, dst, qty, TransferStatus.CREATED,
                        "Forecast-triggered inter-store replenishment request", actor);
            }
        }
    }

    private void seedDispatchedOrReceivedTransfer(
            String transferNumber,
            Product product,
            Location src,
            Location dst,
            int dispatchQty,
            int receivedQty,
            int damagedQty,
            TransferStatus status,
            String notes,
            LocalDateTime dispatchedAt,
            LocalDateTime receivedAt,
            Account actor,
            Set<Long> demoOwnedInventoryIds
    ) {
        if (product == null || src == null || dst == null || transferRepository.existsByTransferNumber(transferNumber)) {
            return;
        }
        Inventory srcInv = inventoryRepository.findByProductIdAndLocationId(product.getId(), src.getId()).orElse(null);
        Inventory dstInv = inventoryRepository.findByProductIdAndLocationId(product.getId(), dst.getId()).orElse(null);
        boolean needsDst = receivedQty > 0;
        if (srcInv == null || !demoOwnedInventoryIds.contains(srcInv.getId())
                || srcInv.getOnHand() < dispatchQty || srcInv.getAvailable() < dispatchQty) {
            return;
        }
        if (needsDst && (dstInv == null || !demoOwnedInventoryIds.contains(dstInv.getId()))) {
            return;
        }

        InventoryTransfer t = new InventoryTransfer();
        t.setTransferNumber(transferNumber);
        t.setProduct(product);
        t.setSourceLocation(src);
        t.setDestinationLocation(dst);
        t.setRequestedQuantity(dispatchQty);
        t.setDispatchedQuantity(dispatchQty);
        t.setReceivedQuantity(receivedQty);
        t.setDamagedQuantity(damagedQty);
        t.setStatus(status);
        t.setNotes(notes);
        t.setCreatedByAccountId(actor.getId());
        t.setApprovedByAccountId(actor.getId());
        t.setDispatchedAt(dispatchedAt);
        t.setReceivedAt(receivedAt);
        InventoryTransfer saved = transferRepository.saveAndFlush(t);

        srcInv.setOnHand(srcInv.getOnHand() - dispatchQty);
        inventoryRepository.saveAndFlush(srcInv);
        transactionRepository.append(InventoryTransaction.createWithReference(
                srcInv, InventoryTransactionType.TRANSFER_OUT, -dispatchQty, 0, saved.getId()
        ));

        if (receivedQty > 0 && dstInv != null) {
            dstInv.setOnHand(dstInv.getOnHand() + receivedQty);
            inventoryRepository.saveAndFlush(dstInv);
            transactionRepository.append(InventoryTransaction.createWithReference(
                    dstInv, InventoryTransactionType.TRANSFER_IN, receivedQty, 0, saved.getId()
            ));
        }
    }

    private void seedPlannedTransfer(
            String transferNumber,
            Product product,
            Location src,
            Location dst,
            int requestedQty,
            TransferStatus status,
            String notes,
            Account actor
    ) {
        if (product == null || src == null || dst == null || transferRepository.existsByTransferNumber(transferNumber)) {
            return;
        }
        InventoryTransfer t = new InventoryTransfer();
        t.setTransferNumber(transferNumber);
        t.setProduct(product);
        t.setSourceLocation(src);
        t.setDestinationLocation(dst);
        t.setRequestedQuantity(requestedQty);
        t.setStatus(status);
        t.setNotes(notes);
        t.setCreatedByAccountId(actor.getId());
        if (status == TransferStatus.APPROVED) {
            t.setApprovedByAccountId(actor.getId());
        }
        transferRepository.saveAndFlush(t);
    }

    private Map<String, PurchaseOrder> seedPurchaseOrders(
            Map<String, Product> products,
            Map<String, Location> locations,
            Map<String, Supplier> suppliers,
            Account actor,
            Set<Long> demoOwnedInventoryIds
    ) {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);
        Map<String, PurchaseOrder> poMap = new LinkedHashMap<>();

        // Original 4 POs preserved cleanly
        PurchaseOrder po2001 = purchaseOrderRepository.findByPoNumber("DEMO-PO-2001").orElseGet(() -> {
            Product coffee = products.get("BEV_1_042");
            Location dc = locations.get("DC_CA_01");
            Inventory dstInv = inventoryRepository.findByProductIdAndLocationId(coffee.getId(), dc.getId()).orElse(null);

            if (dstInv == null || !demoOwnedInventoryIds.contains(dstInv.getId())) {
                return purchaseOrderRepository.saveAndFlush(buildSingleItemPo(
                        "DEMO-PO-2001", suppliers.get("SUP-COASTAL"), dc,
                        PurchaseOrderStatus.ORDERED, today.plusDays(3),
                        "Quarterly cold-brew replenishment", actor,
                        coffee, 40, 0, new BigDecimal("5.40")
                ));
            }
            PurchaseOrder po = buildSingleItemPo(
                    "DEMO-PO-2001", suppliers.get("SUP-COASTAL"), dc,
                    PurchaseOrderStatus.RECEIVED, today.minusDays(1),
                    "Quarterly cold-brew replenishment", actor,
                    coffee, 40, 40, new BigDecimal("5.40")
            );
            PurchaseOrder savedPo = purchaseOrderRepository.saveAndFlush(po);
            dstInv.setOnHand(dstInv.getOnHand() + 40);
            inventoryRepository.saveAndFlush(dstInv);
            transactionRepository.append(InventoryTransaction.createWithReference(
                    dstInv, InventoryTransactionType.PURCHASE_RECEIVED, 40, 0, savedPo.getId()
            ));
            saveGoodsReceipt("DEMO-GRN-2001", savedPo, List.of(new ReceiptLine(savedPo.getItems().getFirst(), 40)),
                    "Full dock delivery verified", now.minusDays(1), actor);
            return savedPo;
        });
        poMap.put("DEMO-PO-2001", po2001);

        PurchaseOrder po2002 = purchaseOrderRepository.findByPoNumber("DEMO-PO-2002").orElseGet(() -> {
            Product oats = products.get("FOODS_3_090");
            Location dc = locations.get("DC_CA_01");
            Inventory dstInv = inventoryRepository.findByProductIdAndLocationId(oats.getId(), dc.getId()).orElse(null);

            if (dstInv == null || !demoOwnedInventoryIds.contains(dstInv.getId())) {
                return purchaseOrderRepository.saveAndFlush(buildSingleItemPo(
                        "DEMO-PO-2002", suppliers.get("SUP-PACIFIC"), dc,
                        PurchaseOrderStatus.ORDERED, today.plusDays(2),
                        "Split shipment scheduled", actor,
                        oats, 60, 0, new BigDecimal("2.85")
                ));
            }
            PurchaseOrder po = buildSingleItemPo(
                    "DEMO-PO-2002", suppliers.get("SUP-PACIFIC"), dc,
                    PurchaseOrderStatus.PARTIALLY_RECEIVED, today.plusDays(2),
                    "Split shipment: 35 received, 25 backordered", actor,
                    oats, 60, 35, new BigDecimal("2.85")
            );
            PurchaseOrder savedPo = purchaseOrderRepository.saveAndFlush(po);
            dstInv.setOnHand(dstInv.getOnHand() + 35);
            inventoryRepository.saveAndFlush(dstInv);
            transactionRepository.append(InventoryTransaction.createWithReference(
                    dstInv, InventoryTransactionType.PURCHASE_RECEIVED, 35, 0, savedPo.getId()
            ));
            saveGoodsReceipt("DEMO-GRN-2002", savedPo, List.of(new ReceiptLine(savedPo.getItems().getFirst(), 35)),
                    "Partial pallet receipt", now.minusHours(10), actor);
            return savedPo;
        });
        poMap.put("DEMO-PO-2002", po2002);

        poMap.put("DEMO-PO-2003", purchaseOrderRepository.findByPoNumber("DEMO-PO-2003").orElseGet(() ->
                purchaseOrderRepository.saveAndFlush(buildSingleItemPo(
                        "DEMO-PO-2003", suppliers.get("SUP-PACIFIC"), locations.get("CA_1"),
                        PurchaseOrderStatus.ORDERED, today.plusDays(4),
                        "Direct store delivery for artisan bakery & oats", actor,
                        products.get("FOODS_2_144"), 30, 0, new BigDecimal("3.10")
                ))));

        poMap.put("DEMO-PO-2004", purchaseOrderRepository.findByPoNumber("DEMO-PO-2004").orElseGet(() ->
                purchaseOrderRepository.saveAndFlush(buildSingleItemPo(
                        "DEMO-PO-2004", suppliers.get("SUP-GREENHOME"), locations.get("WH_WEST_01"),
                        PurchaseOrderStatus.DRAFT, today.plusDays(10),
                        "Awaiting buyer approval for Q4 household restock", actor,
                        products.get("HOUSE_1_301"), 80, 0, new BigDecimal("7.25")
                ))));

        // Expand 26 multi-line purchase orders (DEMO-PO-2005..2030) -> 30 POs total, ~75 PO items, 18 GRNs
        List<DemoCatalogData.SupplierSpec> supplierSpecs = DemoCatalogData.suppliers();
        List<DemoCatalogData.ProductSpec> productSpecs = DemoCatalogData.products();
        List<Location> destinations = List.of(
                locations.get("WH_WEST_01"),
                locations.get("DC_CA_01"),
                locations.get("CA_1"),
                locations.get("CA_2"),
                locations.get("CA_3"),
                locations.get("TX_1")
        );

        int receiptSeq = 2003;
        for (int num = 2005; num <= 2030; num++) {
            String poNumber = "DEMO-PO-" + num;
            final int poIdx = num;
            Optional<PurchaseOrder> existing = purchaseOrderRepository.findByPoNumber(poNumber);
            if (existing.isPresent()) {
                poMap.put(poNumber, existing.get());
                continue;
            }

            DemoCatalogData.SupplierSpec supSpec = supplierSpecs.get(poIdx % supplierSpecs.size());
            Supplier supplier = suppliers.get(supSpec.code());

            List<DemoCatalogData.ProductSpec> supProducts = productSpecs.stream()
                    .filter(ps -> ps.supplierCode().equals(supSpec.code()))
                    .toList();
            if (supProducts.isEmpty()) {
                supProducts = productSpecs.subList(0, 3);
            }

            int lineCount = Math.min(supProducts.size(), 2 + (poIdx % 2)); // 2 or 3 line items
            int statusBucket = (poIdx - 2005) % 13;
            PurchaseOrderStatus targetStatus = switch (statusBucket) {
                case 0, 1, 2, 3 -> PurchaseOrderStatus.RECEIVED;
                case 4, 5, 6, 7 -> PurchaseOrderStatus.PARTIALLY_RECEIVED;
                case 8, 9 -> PurchaseOrderStatus.ORDERED;
                case 10, 11 -> PurchaseOrderStatus.APPROVED;
                default -> PurchaseOrderStatus.DRAFT;
            };

            boolean receivesStock = targetStatus == PurchaseOrderStatus.RECEIVED
                    || targetStatus == PurchaseOrderStatus.PARTIALLY_RECEIVED;

            Location destination = destinations.get(poIdx % destinations.size());
            List<DemoCatalogData.ProductSpec> candidateSpecs = supProducts;
            if (receivesStock) {
                // Pick a destination and stocked SKU subset whose available balance stays well above reorder thresholds
                // so PO receipts never eliminate low-stock replenishment candidates or downgrade to ORDERED.
                int startIdx = poIdx % destinations.size();
                for (int offset = 0; offset < destinations.size(); offset++) {
                    Location candidateDest = destinations.get((startIdx + offset) % destinations.size());
                    List<DemoCatalogData.ProductSpec> healthyOwned = supProducts.stream()
                            .filter(ps -> {
                                Product prod = products.get(ps.sku());
                                Inventory inv = inventoryRepository
                                        .findByProductIdAndLocationId(prod.getId(), candidateDest.getId())
                                        .orElse(null);
                                return inv != null
                                        && demoOwnedInventoryIds.contains(inv.getId())
                                        && inv.getAvailable() > 24;
                            })
                            .toList();
                    if (healthyOwned.size() >= lineCount) {
                        destination = candidateDest;
                        candidateSpecs = healthyOwned;
                        break;
                    }
                }
            }

            List<Product> chosenProducts = new ArrayList<>();
            List<Inventory> chosenInventories = new ArrayList<>();
            boolean allOwned = true;
            for (int k = 0; k < lineCount; k++) {
                Product lineProduct = products.get(candidateSpecs.get((k + poIdx) % candidateSpecs.size()).sku());
                if (chosenProducts.contains(lineProduct)) continue;
                Inventory inv = inventoryRepository.findByProductIdAndLocationId(lineProduct.getId(), destination.getId()).orElse(null);
                if (inv == null || !demoOwnedInventoryIds.contains(inv.getId())) {
                    allOwned = false;
                }
                chosenProducts.add(lineProduct);
                chosenInventories.add(inv);
            }

            if (receivesStock && !allOwned) {
                targetStatus = PurchaseOrderStatus.ORDERED;
            }

            PurchaseOrder po = new PurchaseOrder();
            po.setPoNumber(poNumber);
            po.setSupplier(supplier);
            po.setDestinationLocation(destination);
            po.setStatus(targetStatus);
            po.setExpectedDeliveryDate(targetStatus == PurchaseOrderStatus.RECEIVED
                    ? today.minusDays(1 + (poIdx % 6))
                    : today.plusDays(supplier.getLeadTimeDays()));
            po.setNotes("Supplier replenishment batch for " + destination.getCode());
            po.setCreatedByAccountId(actor.getId());
            if (targetStatus != PurchaseOrderStatus.DRAFT) {
                po.setApprovedByAccountId(actor.getId());
            }

            BigDecimal total = BigDecimal.ZERO;
            List<Integer> receivedQtys = new ArrayList<>();
            for (int k = 0; k < chosenProducts.size(); k++) {
                Product lp = chosenProducts.get(k);
                int orderedQty = 20 + ((poIdx * 7 + k * 5) % 45);
                int recQty = switch (targetStatus) {
                    case RECEIVED -> orderedQty;
                    case PARTIALLY_RECEIVED -> Math.max(8, orderedQty / 2);
                    default -> 0;
                };
                BigDecimal unitCost = lp.getUnitPrice().multiply(new BigDecimal("0.62")).setScale(2, RoundingMode.HALF_UP);
                PurchaseOrderItem item = new PurchaseOrderItem();
                item.setProduct(lp);
                item.setOrderedQuantity(orderedQty);
                item.setReceivedQuantity(recQty);
                item.setUnitCost(unitCost);
                po.addItem(item);
                total = total.add(unitCost.multiply(BigDecimal.valueOf(orderedQty)));
                receivedQtys.add(recQty);
            }
            po.setTotalAmount(total);
            PurchaseOrder savedPo = purchaseOrderRepository.saveAndFlush(po);

            if (targetStatus == PurchaseOrderStatus.RECEIVED || targetStatus == PurchaseOrderStatus.PARTIALLY_RECEIVED) {
                List<ReceiptLine> receiptLines = new ArrayList<>();
                for (int k = 0; k < savedPo.getItems().size(); k++) {
                    int rcv = receivedQtys.get(k);
                    if (rcv > 0) {
                        Inventory dstInv = chosenInventories.get(k);
                        dstInv.setOnHand(dstInv.getOnHand() + rcv);
                        inventoryRepository.saveAndFlush(dstInv);
                        transactionRepository.append(InventoryTransaction.createWithReference(
                                dstInv, InventoryTransactionType.PURCHASE_RECEIVED, rcv, 0, savedPo.getId()
                        ));
                        receiptLines.add(new ReceiptLine(savedPo.getItems().get(k), rcv));
                    }
                }
                if (!receiptLines.isEmpty()) {
                    saveGoodsReceipt("DEMO-GRN-" + (receiptSeq++), savedPo, receiptLines,
                            targetStatus == PurchaseOrderStatus.RECEIVED ? "Full PO dock receipt" : "Partial shipment checked in",
                            now.minusDays(1 + (poIdx % 4)), actor);
                }
            }
            poMap.put(poNumber, savedPo);
        }

        return poMap;
    }

    private PurchaseOrder buildSingleItemPo(
            String poNumber,
            Supplier supplier,
            Location destination,
            PurchaseOrderStatus status,
            LocalDate expectedDate,
            String notes,
            Account actor,
            Product product,
            int orderedQty,
            int receivedQty,
            BigDecimal unitCost
    ) {
        PurchaseOrder po = new PurchaseOrder();
        po.setPoNumber(poNumber);
        po.setSupplier(supplier);
        po.setDestinationLocation(destination);
        po.setStatus(status);
        po.setExpectedDeliveryDate(expectedDate);
        po.setNotes(notes);
        po.setCreatedByAccountId(actor.getId());
        if (status != PurchaseOrderStatus.DRAFT) {
            po.setApprovedByAccountId(actor.getId());
        }
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setProduct(product);
        item.setOrderedQuantity(orderedQty);
        item.setReceivedQuantity(receivedQty);
        item.setUnitCost(unitCost);
        po.addItem(item);
        po.setTotalAmount(unitCost.multiply(BigDecimal.valueOf(orderedQty)));
        return po;
    }

    private void saveGoodsReceipt(
            String receiptNumber,
            PurchaseOrder po,
            List<ReceiptLine> lines,
            String notes,
            LocalDateTime receivedAt,
            Account actor
    ) {
        GoodsReceipt receipt = new GoodsReceipt();
        receipt.setReceiptNumber(receiptNumber);
        receipt.setPurchaseOrder(po);
        receipt.setNotes(notes);
        receipt.setIdempotencyKey("DEMO-" + receiptNumber);
        receipt.setReceivedAt(receivedAt);
        receipt.setReceivedByAccountId(actor.getId());

        for (ReceiptLine line : lines) {
            GoodsReceiptItem gri = new GoodsReceiptItem();
            gri.setPurchaseOrderItem(line.poItem());
            gri.setProduct(line.poItem().getProduct());
            gri.setReceivedQuantity(line.receivedQty());
            receipt.addItem(gri);
        }
        goodsReceiptRepository.saveAndFlush(receipt);
    }

    private void seedReplenishments(
            Map<String, Product> products,
            Map<String, Location> locations,
            Map<String, Supplier> suppliers,
            Map<String, PurchaseOrder> purchaseOrders,
            Set<Long> demoOwnedInventoryIds
    ) {
        Set<String> existingStatusKeys = new HashSet<>();
        int totalCreatedOrPresent = 0;
        for (ReplenishmentRecommendation rec : replenishmentRepository.findAll()) {
            existingStatusKeys.add(rec.getProduct().getId() + ":" + rec.getLocation().getId() + ":" + rec.getStatus());
            totalCreatedOrPresent++;
        }
        if (totalCreatedOrPresent >= 36) {
            return;
        }

        Map<String, Inventory> invByPair = new HashMap<>();
        for (Inventory inv : inventoryRepository.findAllByOrderByIdAsc()) {
            invByPair.put(inv.getProduct().getId() + ":" + inv.getLocation().getId(), inv);
        }
        Map<String, DemandForecast> latestForecastByPair = new HashMap<>();
        for (DemandForecast df : forecastRepository.findAllByOrderByGeneratedAtDescIdDesc()) {
            latestForecastByPair.putIfAbsent(df.getProduct().getId() + ":" + df.getLocation().getId(), df);
        }

        // Core 5 demo replenishment entries (idempotent across statuses)
        if (seedSingleReplenishment(products.get("FOODS_3_090"), locations.get("CA_2"), ReplenishmentStatus.PENDING,
                null, suppliers, existingStatusKeys, invByPair, latestForecastByPair, "Demo alert: store on-hand critically low")) {
            totalCreatedOrPresent++;
        }
        if (seedSingleReplenishment(products.get("FOODS_3_090"), locations.get("CA_1"), ReplenishmentStatus.PENDING,
                null, suppliers, existingStatusKeys, invByPair, latestForecastByPair, "Demo alert: high forecast demand at flagship store")) {
            totalCreatedOrPresent++;
        }
        if (seedSingleReplenishment(products.get("CARE_1_055"), locations.get("CA_2"), ReplenishmentStatus.PENDING,
                null, suppliers, existingStatusKeys, invByPair, latestForecastByPair, "Demo alert: reorder point reached")) {
            totalCreatedOrPresent++;
        }

        PurchaseOrder po2003 = purchaseOrders.get("DEMO-PO-2003");
        if (seedSingleReplenishment(products.get("FOODS_2_144"), locations.get("CA_1"), ReplenishmentStatus.ORDERED,
                po2003 != null ? po2003.getId() : null, suppliers, existingStatusKeys, invByPair, latestForecastByPair,
                po2003 != null ? "Linked to " + po2003.getPoNumber() + " (30 units ordered)" : "Linked store restock")) {
            totalCreatedOrPresent++;
        }

        if (seedSingleReplenishment(products.get("BEV_1_042"), locations.get("CA_1"), ReplenishmentStatus.DISMISSED,
                null, suppliers, existingStatusKeys, invByPair, latestForecastByPair,
                "Dismissed: covered by in-transit transfer DEMO-TRF-1002")) {
            totalCreatedOrPresent++;
        }

        if (totalCreatedOrPresent >= 36) {
            return;
        }

        // Index open POs that reference specific (productId, locationId) so ORDERED statuses link to real POs
        Map<String, PurchaseOrder> openPoByPair = new HashMap<>();
        for (PurchaseOrder po : purchaseOrderRepository.findAllByOrderByCreatedAtDescIdDesc()) {
            if (po.getStatus() == PurchaseOrderStatus.ORDERED || po.getStatus() == PurchaseOrderStatus.PARTIALLY_RECEIVED) {
                for (PurchaseOrderItem item : po.getItems()) {
                    openPoByPair.putIfAbsent(item.getProduct().getId() + ":" + po.getDestinationLocation().getId(), po);
                }
            }
        }

        // Add forecast-backed replenishment recommendations up to ~42 total across low/critical/out-of-stock store & DC rows
        List<Inventory> candidates = invByPair.values().stream()
                .filter(inv -> demoOwnedInventoryIds.contains(inv.getId()))
                .filter(inv -> inv.getLocation().getType() != LocationType.WAREHOUSE || inv.getAvailable() <= 30)
                .filter(inv -> inv.getAvailable() <= 24)
                .sorted(java.util.Comparator.comparing(Inventory::getId))
                .toList();

        int handledIndex = 0;
        for (Inventory inv : candidates) {
            if (totalCreatedOrPresent >= 42) {
                break;
            }
            Long pid = inv.getProduct().getId();
            Long lid = inv.getLocation().getId();
            String prefix = pid + ":" + lid + ":";
            if (existingStatusKeys.contains(prefix + ReplenishmentStatus.PENDING)
                    || existingStatusKeys.contains(prefix + ReplenishmentStatus.ORDERED)
                    || existingStatusKeys.contains(prefix + ReplenishmentStatus.APPROVED)
                    || existingStatusKeys.contains(prefix + ReplenishmentStatus.DISMISSED)) {
                continue;
            }

            PurchaseOrder linkedPo = openPoByPair.get(pid + ":" + lid);
            ReplenishmentStatus targetStatus;
            Long linkedPoId = null;
            String note;
            if (linkedPo != null) {
                targetStatus = ReplenishmentStatus.ORDERED;
                linkedPoId = linkedPo.getId();
                note = "Linked to active " + linkedPo.getPoNumber() + " (" + linkedPo.getSupplier().getName() + ")";
            } else if (handledIndex % 7 == 5 && inv.getAvailable() > 8) {
                targetStatus = ReplenishmentStatus.APPROVED;
                note = "Approved by supply planner; queued for supplier PO release";
            } else if (handledIndex % 9 == 7 && inv.getAvailable() > 12) {
                targetStatus = ReplenishmentStatus.DISMISSED;
                note = "Deferred following local promotion adjustment";
            } else {
                targetStatus = ReplenishmentStatus.PENDING;
                note = "Forecast-driven reorder alert: effective stock below reorder threshold";
            }

            if (seedSingleReplenishment(inv.getProduct(), inv.getLocation(), targetStatus, linkedPoId, suppliers,
                    existingStatusKeys, invByPair, latestForecastByPair, note)) {
                totalCreatedOrPresent++;
                handledIndex++;
            }
        }
    }

    private boolean seedSingleReplenishment(
            Product product,
            Location location,
            ReplenishmentStatus status,
            Long purchaseOrderId,
            Map<String, Supplier> suppliers,
            Set<String> existingStatusKeys,
            Map<String, Inventory> invByPair,
            Map<String, DemandForecast> latestForecastByPair,
            String notes
    ) {
        if (product == null || location == null) {
            return false;
        }
        String statusKey = product.getId() + ":" + location.getId() + ":" + status;
        if (existingStatusKeys.contains(statusKey)) {
            return false;
        }
        Inventory inv = invByPair.get(product.getId() + ":" + location.getId());
        if (inv == null) {
            return false;
        }

        DemandForecast forecast = latestForecastByPair.get(product.getId() + ":" + location.getId());
        Optional<DemandForecast> forecastOpt = Optional.ofNullable(forecast);
        BigDecimal avgDemand = forecastOpt
                .map(DemandForecast::getPredictedDailyDemand)
                .filter(d -> d.compareTo(BigDecimal.ZERO) > 0)
                .orElse(new BigDecimal("2.6000"));

        Supplier supplier = product.getPreferredSupplier();
        if (supplier == null && !suppliers.isEmpty()) {
            supplier = suppliers.values().iterator().next();
        }
        int leadTimeDays = supplier != null ? supplier.getLeadTimeDays() : 5;

        ReplenishmentService.ReplenishmentCalculation calc = replenishmentService.calculateMetrics(
                inv, avgDemand, leadTimeDays, 14
        );

        // Enforce real replenishment engine rules:
        // - Active PENDING/APPROVED recommendations require effectiveStock <= reorderPoint and positive deficit.
        // - Historical ORDERED/DISMISSED traces require available <= reorderPoint and positive target deficit.
        if (status == ReplenishmentStatus.PENDING || status == ReplenishmentStatus.APPROVED) {
            if (!calc.needsReplenishment()) {
                return false;
            }
        } else if (calc.availableStock() > calc.reorderPoint() || calc.recommendedQuantity() <= 0) {
            return false;
        }

        ReplenishmentRecommendation rec = new ReplenishmentRecommendation();
        rec.setProduct(product);
        rec.setLocation(location);
        rec.setCurrentOnHand(calc.currentOnHand());
        rec.setReservedStock(calc.reservedStock());
        rec.setAvailableStock(calc.availableStock());
        rec.setIncomingStock(calc.incomingStock());
        rec.setIncomingPoQuantity(calc.incomingPoQuantity());
        rec.setIncomingTransferQuantity(calc.incomingTransferQuantity());
        rec.setPreferredSupplier(supplier);
        rec.setAvgDailyDemand(avgDemand.setScale(4, RoundingMode.HALF_UP));
        rec.setLeadTimeDays(leadTimeDays);
        rec.setSafetyStock(calc.safetyStock());
        rec.setReorderPoint(calc.reorderPoint());
        rec.setTargetStock(calc.targetStock());
        rec.setRecommendedQuantity(calc.recommendedQuantity());
        rec.setPriority(calc.priority());
        rec.setStatus(status);
        rec.setForecastId(forecastOpt.map(DemandForecast::getId).orElse(null));
        rec.setPurchaseOrderId(purchaseOrderId);
        rec.setNotes(notes);
        replenishmentRepository.saveAndFlush(rec);
        existingStatusKeys.add(statusKey);
        return true;
    }

    private record ReceiptLine(PurchaseOrderItem poItem, int receivedQty) {
    }
}

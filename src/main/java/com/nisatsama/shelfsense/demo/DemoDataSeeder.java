package com.nisatsama.shelfsense.demo;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRepository;
import com.nisatsama.shelfsense.account.AccountRole;
import com.nisatsama.shelfsense.auth.DemoProperties;
import com.nisatsama.shelfsense.forecast.DemandForecast;
import com.nisatsama.shelfsense.forecast.DemandForecastRepository;
import com.nisatsama.shelfsense.forecast.dto.ForecastResponse;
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
import com.nisatsama.shelfsense.replenishment.ReplenishmentPriority;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendation;
import com.nisatsama.shelfsense.replenishment.ReplenishmentRecommendationRepository;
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
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Idempotently provisions the dedicated recruiter demo account and realistic retail sample data.
 * Never overwrites existing accounts, administrator credentials, or real user reservations.
 */
@Service
public class DemoDataSeeder {

    public static final String DEMO_FORECAST_SOURCE = "DEMO_SEED";
    private static final String DEMO_FORECAST_MODEL_VERSION = "demo-sample-v1";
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
    private final ObjectMapper objectMapper;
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
            ObjectMapper objectMapper,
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
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public Account seedDemoData() {
        Account demoAccount = ensureDemoAccount();

        Map<String, Product> products = seedProducts();
        Map<String, Location> locations = seedLocations();

        Set<Long> demoOwnedInventoryIds = seedInventory(products, locations);
        seedAdjustments(products, locations, demoAccount, demoOwnedInventoryIds);
        seedReservations(products, locations, demoAccount, demoOwnedInventoryIds);
        seedTransfers(products, locations, demoAccount, demoOwnedInventoryIds);
        Map<String, Supplier> suppliers = seedSuppliers();
        Map<String, PurchaseOrder> purchaseOrders = seedPurchaseOrders(products, locations, suppliers, demoAccount, demoOwnedInventoryIds);
        Map<String, DemandForecast> forecasts = seedForecasts(products, locations);
        seedReplenishments(products, locations, purchaseOrders, forecasts);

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

    private Map<String, Product> seedProducts() {
        return Map.of(
                "FOODS_3_090", ensureProduct("FOODS_3_090", "Organic Rolled Oats 1kg", "FOODS", "4.50"),
                "FOODS_2_144", ensureProduct("FOODS_2_144", "Artisan Sourdough Loaf", "FOODS", "5.25"),
                "FOODS_1_218", ensureProduct("FOODS_1_218", "Extra Virgin Olive Oil 750ml", "FOODS", "14.90"),
                "BEV_1_042", ensureProduct("BEV_1_042", "Cold Brew Coffee Concentrate 1L", "BEVERAGES", "8.75"),
                "BEV_2_115", ensureProduct("BEV_2_115", "Sparkling Mineral Water 12-Pack", "BEVERAGES", "7.40"),
                "HOUSE_1_301", ensureProduct("HOUSE_1_301", "Plant-Based Laundry Detergent 2L", "HOUSEHOLD", "12.50"),
                "HOUSE_2_088", ensureProduct("HOUSE_2_088", "Bamboo Paper Towels 6-Roll", "HOUSEHOLD", "9.80"),
                "CARE_1_055", ensureProduct("CARE_1_055", "Botanical Hand Soap 500ml", "PERSONAL_CARE", "6.20")
        );
    }

    private Product ensureProduct(String sku, String name, String category, String unitPrice) {
        return productRepository.findBySku(sku).orElseGet(() -> {
            Product product = new Product();
            product.setSku(sku);
            product.setName(name);
            product.setCategory(category);
            product.setUnitPrice(new BigDecimal(unitPrice));
            product.setActive(true);
            return productRepository.saveAndFlush(product);
        });
    }

    private Map<String, Location> seedLocations() {
        return Map.of(
                "WH_WEST_01", ensureLocation("WH_WEST_01", "West Coast Regional Warehouse", LocationType.WAREHOUSE, "1400 Harbor Logistics Way, Oakland, CA"),
                "DC_CA_01", ensureLocation("DC_CA_01", "Northern California Distribution Center", LocationType.DISTRIBUTION_CENTER, "820 Central Valley Pkwy, Tracy, CA"),
                "CA_1", ensureLocation("CA_1", "San Francisco Flagship Store", LocationType.STORE, "450 Market St, San Francisco, CA"),
                "CA_2", ensureLocation("CA_2", "Palo Alto Retail Store", LocationType.STORE, "210 University Ave, Palo Alto, CA")
        );
    }

    private Location ensureLocation(String code, String name, LocationType type, String address) {
        return locationRepository.findByCode(code).orElseGet(() -> {
            Location location = new Location();
            location.setCode(code);
            location.setName(name);
            location.setType(type);
            location.setAddress(address);
            return locationRepository.saveAndFlush(location);
        });
    }

    private Set<Long> seedInventory(Map<String, Product> products, Map<String, Location> locations) {
        Set<Long> demoOwnedInventoryIds = new HashSet<>();

        // Warehouse bulk stock
        ensureInventory(products.get("FOODS_3_090"), locations.get("WH_WEST_01"), 260, demoOwnedInventoryIds);
        ensureInventory(products.get("FOODS_1_218"), locations.get("WH_WEST_01"), 180, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("WH_WEST_01"), 220, demoOwnedInventoryIds);
        ensureInventory(products.get("HOUSE_1_301"), locations.get("WH_WEST_01"), 150, demoOwnedInventoryIds);
        ensureInventory(products.get("HOUSE_2_088"), locations.get("WH_WEST_01"), 190, demoOwnedInventoryIds);

        // Distribution center buffer stock
        ensureInventory(products.get("FOODS_3_090"), locations.get("DC_CA_01"), 95, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("DC_CA_01"), 84, demoOwnedInventoryIds);
        ensureInventory(products.get("CARE_1_055"), locations.get("DC_CA_01"), 110, demoOwnedInventoryIds);

        // Store stock (mix of healthy, low <= 20, and critical <= 5)
        ensureInventory(products.get("FOODS_3_090"), locations.get("CA_1"), 16, demoOwnedInventoryIds);
        ensureInventory(products.get("FOODS_2_144"), locations.get("CA_1"), 4, demoOwnedInventoryIds);
        ensureInventory(products.get("FOODS_1_218"), locations.get("CA_1"), 38, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("CA_1"), 14, demoOwnedInventoryIds);
        ensureInventory(products.get("HOUSE_1_301"), locations.get("CA_1"), 42, demoOwnedInventoryIds);

        ensureInventory(products.get("FOODS_3_090"), locations.get("CA_2"), 3, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_1_042"), locations.get("CA_2"), 19, demoOwnedInventoryIds);
        ensureInventory(products.get("BEV_2_115"), locations.get("CA_2"), 54, demoOwnedInventoryIds);
        ensureInventory(products.get("CARE_1_055"), locations.get("CA_2"), 9, demoOwnedInventoryIds);

        return demoOwnedInventoryIds;
    }

    private Inventory ensureInventory(
            Product product,
            Location location,
            int initialOnHand,
            Set<Long> demoOwnedInventoryIds
    ) {
        return inventoryRepository.findByProductIdAndLocationId(product.getId(), location.getId())
                .map(existing -> {
                    if (isProvenDemoFixtureInventory(existing)) {
                        demoOwnedInventoryIds.add(existing.getId());
                    }
                    return existing;
                })
                .orElseGet(() -> {
                    Inventory inv = new Inventory();
                    inv.setProduct(product);
                    inv.setLocation(location);
                    inv.setOnHand(initialOnHand);
                    inv.setReserved(0);
                    Inventory saved = inventoryRepository.saveAndFlush(inv);
                    transactionRepository.append(InventoryTransaction.create(
                            saved, InventoryTransactionType.INITIAL_STOCK, initialOnHand, 0, null
                    ));
                    demoOwnedInventoryIds.add(saved.getId());
                    return saved;
                });
    }

    /**
     * An existing inventory row is treated as belonging to the demo fixture only if
     * a deterministic demo seed adjustment or demo goods receipt already references it.
     * Pre-existing operational inventory is never mutated.
     */
    private boolean isProvenDemoFixtureInventory(Inventory inventory) {
        boolean hasDemoAdjustment = adjustmentRepository.findByInventoryIdOrderByCreatedAtDescIdDesc(inventory.getId())
                .stream()
                .anyMatch(adj -> adj.getIdempotencyKey() != null
                        && adj.getIdempotencyKey().startsWith(DEMO_ADJUSTMENT_KEY_PREFIX));
        if (hasDemoAdjustment) {
            return true;
        }
        return goodsReceiptRepository.findAll().stream()
                .filter(gr -> gr.getIdempotencyKey() != null
                        && gr.getIdempotencyKey().startsWith(DEMO_RECEIPT_KEY_PREFIX))
                .anyMatch(gr -> gr.getPurchaseOrder().getDestinationLocation().getId().equals(inventory.getLocation().getId())
                        && gr.getItems().stream().anyMatch(item ->
                                item.getProduct().getId().equals(inventory.getProduct().getId())));
    }

    private void seedAdjustments(
            Map<String, Product> products,
            Map<String, Location> locations,
            Account demoAccount,
            Set<Long> demoOwnedInventoryIds
    ) {
        ensureAdjustment(
                "DEMO-ADJ-001",
                products.get("FOODS_3_090"),
                locations.get("WH_WEST_01"),
                12,
                AdjustmentReason.CYCLE_COUNT,
                "Scheduled Q4 pallet reconciliation (+12 units)",
                demoAccount,
                demoOwnedInventoryIds
        );
        ensureAdjustment(
                "DEMO-ADJ-002",
                products.get("HOUSE_1_301"),
                locations.get("WH_WEST_01"),
                -4,
                AdjustmentReason.DAMAGE,
                "Damaged outer cases removed during warehouse inspection",
                demoAccount,
                demoOwnedInventoryIds
        );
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
        if (adjustmentRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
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

        // Two ACTIVE reservations (long-lived in demo seed so they stay visible for exploration)
        createDemoReservation(products.get("FOODS_3_090"), locations.get("CA_1"), 4, ReservationStatus.ACTIVE, now.minusMinutes(2), now.plusDays(7), demoAccount, demoOwnedInventoryIds);
        createDemoReservation(products.get("BEV_1_042"), locations.get("CA_2"), 3, ReservationStatus.ACTIVE, now.minusMinutes(1), now.plusDays(7), demoAccount, demoOwnedInventoryIds);

        // Terminal reservation examples
        createDemoReservation(products.get("FOODS_1_218"), locations.get("CA_1"), 5, ReservationStatus.CONFIRMED, now.minusHours(4), now.minusHours(3).minusMinutes(50), demoAccount, demoOwnedInventoryIds);
        createDemoReservation(products.get("HOUSE_1_301"), locations.get("CA_1"), 2, ReservationStatus.RELEASED, now.minusHours(6), now.minusHours(5).minusMinutes(50), demoAccount, demoOwnedInventoryIds);
        createDemoReservation(products.get("BEV_2_115"), locations.get("CA_2"), 2, ReservationStatus.EXPIRED, now.minusDays(1), now.minusDays(1).plusMinutes(10), demoAccount, demoOwnedInventoryIds);
    }

    private void createDemoReservation(
            Product product,
            Location location,
            int quantity,
            ReservationStatus targetStatus,
            LocalDateTime createdAt,
            LocalDateTime expiresAt,
            Account owner,
            Set<Long> demoOwnedInventoryIds
    ) {
        Inventory inv = inventoryRepository.findByProductIdAndLocationId(product.getId(), location.getId()).orElse(null);
        if (inv == null || !demoOwnedInventoryIds.contains(inv.getId()) || inv.getAvailable() < quantity) {
            return;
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
    }

    private void seedTransfers(
            Map<String, Product> products,
            Map<String, Location> locations,
            Account actor,
            Set<Long> demoOwnedInventoryIds
    ) {
        LocalDateTime now = LocalDateTime.now(clock);

        if (!transferRepository.existsByTransferNumber("DEMO-TRF-1001")) {
            Product oats = products.get("FOODS_3_090");
            Location wh = locations.get("WH_WEST_01");
            Location dc = locations.get("DC_CA_01");

            Inventory srcInv = inventoryRepository.findByProductIdAndLocationId(oats.getId(), wh.getId()).orElse(null);
            Inventory dstInv = inventoryRepository.findByProductIdAndLocationId(oats.getId(), dc.getId()).orElse(null);
            int dispatchQty = 30;
            int receivedQty = 29;
            int damagedQty = 1;

            if (srcInv != null && dstInv != null
                    && demoOwnedInventoryIds.contains(srcInv.getId())
                    && demoOwnedInventoryIds.contains(dstInv.getId())
                    && srcInv.getOnHand() >= dispatchQty
                    && srcInv.getAvailable() >= dispatchQty) {
                InventoryTransfer t = new InventoryTransfer();
                t.setTransferNumber("DEMO-TRF-1001");
                t.setProduct(oats);
                t.setSourceLocation(wh);
                t.setDestinationLocation(dc);
                t.setRequestedQuantity(dispatchQty);
                t.setDispatchedQuantity(dispatchQty);
                t.setReceivedQuantity(receivedQty);
                t.setDamagedQuantity(damagedQty);
                t.setStatus(TransferStatus.RECEIVED);
                t.setNotes("Regional replenishment batch; 1 carton dented in transit");
                t.setCreatedByAccountId(actor.getId());
                t.setApprovedByAccountId(actor.getId());
                t.setDispatchedAt(now.minusDays(2));
                t.setReceivedAt(now.minusDays(1));
                InventoryTransfer saved = transferRepository.saveAndFlush(t);

                srcInv.setOnHand(srcInv.getOnHand() - dispatchQty);
                inventoryRepository.saveAndFlush(srcInv);
                transactionRepository.append(InventoryTransaction.createWithReference(
                        srcInv, InventoryTransactionType.TRANSFER_OUT, -dispatchQty, 0, saved.getId()
                ));

                dstInv.setOnHand(dstInv.getOnHand() + receivedQty);
                inventoryRepository.saveAndFlush(dstInv);
                transactionRepository.append(InventoryTransaction.createWithReference(
                        dstInv, InventoryTransactionType.TRANSFER_IN, receivedQty, 0, saved.getId()
                ));
            }
        }

        if (!transferRepository.existsByTransferNumber("DEMO-TRF-1002")) {
            Product coffee = products.get("BEV_1_042");
            Location dc = locations.get("DC_CA_01");
            Location ca1 = locations.get("CA_1");

            Inventory srcInv = inventoryRepository.findByProductIdAndLocationId(coffee.getId(), dc.getId()).orElse(null);
            int dispatchQty = 18;

            if (srcInv != null
                    && demoOwnedInventoryIds.contains(srcInv.getId())
                    && srcInv.getOnHand() >= dispatchQty
                    && srcInv.getAvailable() >= dispatchQty) {
                InventoryTransfer t = new InventoryTransfer();
                t.setTransferNumber("DEMO-TRF-1002");
                t.setProduct(coffee);
                t.setSourceLocation(dc);
                t.setDestinationLocation(ca1);
                t.setRequestedQuantity(dispatchQty);
                t.setDispatchedQuantity(dispatchQty);
                t.setStatus(TransferStatus.IN_TRANSIT);
                t.setNotes("Flagship store cold-brew restock in transit");
                t.setCreatedByAccountId(actor.getId());
                t.setApprovedByAccountId(actor.getId());
                t.setDispatchedAt(now.minusHours(5));
                InventoryTransfer saved = transferRepository.saveAndFlush(t);

                srcInv.setOnHand(srcInv.getOnHand() - dispatchQty);
                inventoryRepository.saveAndFlush(srcInv);
                transactionRepository.append(InventoryTransaction.createWithReference(
                        srcInv, InventoryTransactionType.TRANSFER_OUT, -dispatchQty, 0, saved.getId()
                ));
            }
        }

        if (!transferRepository.existsByTransferNumber("DEMO-TRF-1003")) {
            InventoryTransfer t = new InventoryTransfer();
            t.setTransferNumber("DEMO-TRF-1003");
            t.setProduct(products.get("HOUSE_2_088"));
            t.setSourceLocation(locations.get("WH_WEST_01"));
            t.setDestinationLocation(locations.get("CA_2"));
            t.setRequestedQuantity(15);
            t.setStatus(TransferStatus.APPROVED);
            t.setNotes("Approved for morning truck dispatch");
            t.setCreatedByAccountId(actor.getId());
            t.setApprovedByAccountId(actor.getId());
            transferRepository.saveAndFlush(t);
        }

        if (!transferRepository.existsByTransferNumber("DEMO-TRF-1004")) {
            InventoryTransfer t = new InventoryTransfer();
            t.setTransferNumber("DEMO-TRF-1004");
            t.setProduct(products.get("CARE_1_055"));
            t.setSourceLocation(locations.get("DC_CA_01"));
            t.setDestinationLocation(locations.get("CA_1"));
            t.setRequestedQuantity(12);
            t.setStatus(TransferStatus.CREATED);
            t.setNotes("Requested for weekend promotion");
            t.setCreatedByAccountId(actor.getId());
            transferRepository.saveAndFlush(t);
        }
    }

    private Map<String, Supplier> seedSuppliers() {
        return Map.of(
                "SUP-PACIFIC", ensureSupplier("SUP-PACIFIC", "Pacific Natural Foods Co.", "orders@pacificnatural.example.com", 5),
                "SUP-COASTAL", ensureSupplier("SUP-COASTAL", "Coastal Beverage Distributors", "supply@coastalbev.example.com", 7),
                "SUP-GREENHOME", ensureSupplier("SUP-GREENHOME", "GreenHome Supply Group", "procurement@greenhome.example.com", 10)
        );
    }

    private Supplier ensureSupplier(String code, String name, String email, int leadTimeDays) {
        return supplierRepository.findByCode(code).orElseGet(() -> {
            Supplier supplier = new Supplier();
            supplier.setCode(code);
            supplier.setName(name);
            supplier.setContactEmail(email);
            supplier.setLeadTimeDays(leadTimeDays);
            supplier.setActive(true);
            return supplierRepository.saveAndFlush(supplier);
        });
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

        PurchaseOrder po2001 = purchaseOrderRepository.findByPoNumber("DEMO-PO-2001").orElseGet(() -> {
            Product coffee = products.get("BEV_1_042");
            Location dc = locations.get("DC_CA_01");
            Inventory dstInv = inventoryRepository.findByProductIdAndLocationId(coffee.getId(), dc.getId()).orElse(null);

            if (dstInv == null || !demoOwnedInventoryIds.contains(dstInv.getId())) {
                return purchaseOrderRepository.saveAndFlush(buildPo(
                        "DEMO-PO-2001", suppliers.get("SUP-COASTAL"), dc,
                        PurchaseOrderStatus.ORDERED, today.plusDays(3),
                        "Quarterly cold-brew replenishment", actor,
                        coffee, 40, 0, new BigDecimal("5.40")
                ));
            }

            PurchaseOrder po = buildPo(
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

            saveGoodsReceipt("DEMO-GRN-2001", savedPo, savedPo.getItems().getFirst(), 40, "Full dock delivery verified", now.minusDays(1), actor);
            return savedPo;
        });

        PurchaseOrder po2002 = purchaseOrderRepository.findByPoNumber("DEMO-PO-2002").orElseGet(() -> {
            Product oats = products.get("FOODS_3_090");
            Location dc = locations.get("DC_CA_01");
            Inventory dstInv = inventoryRepository.findByProductIdAndLocationId(oats.getId(), dc.getId()).orElse(null);

            if (dstInv == null || !demoOwnedInventoryIds.contains(dstInv.getId())) {
                return purchaseOrderRepository.saveAndFlush(buildPo(
                        "DEMO-PO-2002", suppliers.get("SUP-PACIFIC"), dc,
                        PurchaseOrderStatus.ORDERED, today.plusDays(2),
                        "Split shipment scheduled", actor,
                        oats, 60, 0, new BigDecimal("2.85")
                ));
            }

            PurchaseOrder po = buildPo(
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

            saveGoodsReceipt("DEMO-GRN-2002", savedPo, savedPo.getItems().getFirst(), 35, "Partial pallet receipt", now.minusHours(10), actor);
            return savedPo;
        });

        PurchaseOrder po2003 = purchaseOrderRepository.findByPoNumber("DEMO-PO-2003").orElseGet(() ->
                purchaseOrderRepository.saveAndFlush(buildPo(
                        "DEMO-PO-2003", suppliers.get("SUP-PACIFIC"), locations.get("CA_1"),
                        PurchaseOrderStatus.ORDERED, today.plusDays(4),
                        "Direct store delivery for artisan bakery & oats", actor,
                        products.get("FOODS_2_144"), 30, 0, new BigDecimal("3.10")
                )));

        PurchaseOrder po2004 = purchaseOrderRepository.findByPoNumber("DEMO-PO-2004").orElseGet(() ->
                purchaseOrderRepository.saveAndFlush(buildPo(
                        "DEMO-PO-2004", suppliers.get("SUP-GREENHOME"), locations.get("WH_WEST_01"),
                        PurchaseOrderStatus.DRAFT, today.plusDays(10),
                        "Awaiting buyer approval for Q4 household restock", actor,
                        products.get("HOUSE_1_301"), 80, 0, new BigDecimal("7.25")
                )));

        return Map.of(
                "DEMO-PO-2001", po2001,
                "DEMO-PO-2002", po2002,
                "DEMO-PO-2003", po2003,
                "DEMO-PO-2004", po2004
        );
    }

    private PurchaseOrder buildPo(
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
            PurchaseOrderItem poItem,
            int receivedQty,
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

        GoodsReceiptItem gri = new GoodsReceiptItem();
        gri.setPurchaseOrderItem(poItem);
        gri.setProduct(poItem.getProduct());
        gri.setReceivedQuantity(receivedQty);
        receipt.addItem(gri);
        goodsReceiptRepository.saveAndFlush(receipt);
    }

    private Map<String, DemandForecast> seedForecasts(
            Map<String, Product> products,
            Map<String, Location> locations
    ) {
        return Map.of(
                "FOODS_3_090@CA_1", ensureForecast(products.get("FOODS_3_090"), locations.get("CA_1"), 4.20),
                "FOODS_2_144@CA_1", ensureForecast(products.get("FOODS_2_144"), locations.get("CA_1"), 3.60),
                "BEV_1_042@CA_1", ensureForecast(products.get("BEV_1_042"), locations.get("CA_1"), 3.10),
                "FOODS_3_090@CA_2", ensureForecast(products.get("FOODS_3_090"), locations.get("CA_2"), 2.90),
                "BEV_1_042@CA_2", ensureForecast(products.get("BEV_1_042"), locations.get("CA_2"), 2.65),
                "CARE_1_055@CA_2", ensureForecast(products.get("CARE_1_055"), locations.get("CA_2"), 1.85)
        );
    }

    private DemandForecast ensureForecast(Product product, Location location, double baseDailyDemand) {
        if (forecastRepository.existsByProductIdAndLocationIdAndSource(product.getId(), location.getId(), DEMO_FORECAST_SOURCE)) {
            return forecastRepository.findTopByProductIdAndLocationIdOrderByGeneratedAtDescIdDesc(product.getId(), location.getId())
                    .orElseThrow();
        }
        int horizonDays = 14;
        LocalDate startDate = LocalDate.now(clock).plusDays(1);
        List<ForecastResponse.DailyPrediction> breakdown = new ArrayList<>(horizonDays);
        double total = 0.0;
        for (int day = 0; day < horizonDays; day++) {
            double seasonalFactor = 1.0 + ((day % 7 == 5 || day % 7 == 6) ? 0.14 : -0.04);
            double predicted = BigDecimal.valueOf(baseDailyDemand * seasonalFactor)
                    .setScale(2, RoundingMode.HALF_UP)
                    .doubleValue();
            total += predicted;
            breakdown.add(new ForecastResponse.DailyPrediction(day + 1, startDate.plusDays(day).toString(), predicted));
        }

        DemandForecast df = new DemandForecast();
        df.setProduct(product);
        df.setLocation(location);
        df.setHorizonDays(horizonDays);
        df.setPredictedDailyDemand(BigDecimal.valueOf(total / horizonDays).setScale(4, RoundingMode.HALF_UP));
        df.setPredictedTotalDemand(BigDecimal.valueOf(total).setScale(4, RoundingMode.HALF_UP));
        df.setModelVersion(DEMO_FORECAST_MODEL_VERSION);
        df.setSource(DEMO_FORECAST_SOURCE);
        df.setGeneratedAt(LocalDateTime.now(clock));
        try {
            df.setDailyBreakdownJson(objectMapper.writeValueAsString(breakdown));
        } catch (Exception ignored) {
            df.setDailyBreakdownJson("[]");
        }
        return forecastRepository.saveAndFlush(df);
    }

    private void seedReplenishments(
            Map<String, Product> products,
            Map<String, Location> locations,
            Map<String, PurchaseOrder> purchaseOrders,
            Map<String, DemandForecast> forecasts
    ) {
        ensureReplenishment(
                products.get("FOODS_3_090"), locations.get("CA_2"),
                ReplenishmentPriority.CRITICAL, ReplenishmentStatus.PENDING,
                0, forecasts.get("FOODS_3_090@CA_2").getId(), null,
                "Seeded demo alert: store on-hand critically low (3 units vs ROP 24)"
        );
        ensureReplenishment(
                products.get("FOODS_3_090"), locations.get("CA_1"),
                ReplenishmentPriority.HIGH, ReplenishmentStatus.PENDING,
                0, forecasts.get("FOODS_3_090@CA_1").getId(), null,
                "Seeded demo alert: high forecast demand at flagship store"
        );
        ensureReplenishment(
                products.get("CARE_1_055"), locations.get("CA_2"),
                ReplenishmentPriority.MEDIUM, ReplenishmentStatus.PENDING,
                0, forecasts.get("CARE_1_055@CA_2").getId(), null,
                "Seeded demo alert: reorder point reached"
        );
        ensureReplenishment(
                products.get("FOODS_2_144"), locations.get("CA_1"),
                ReplenishmentPriority.CRITICAL, ReplenishmentStatus.ORDERED,
                30, forecasts.get("FOODS_2_144@CA_1").getId(), purchaseOrders.get("DEMO-PO-2003").getId(),
                "Linked to DEMO-PO-2003 (30 units ordered)"
        );
        ensureReplenishment(
                products.get("BEV_1_042"), locations.get("CA_1"),
                ReplenishmentPriority.LOW, ReplenishmentStatus.DISMISSED,
                18, forecasts.get("BEV_1_042@CA_1").getId(), null,
                "Dismissed: covered by in-transit transfer DEMO-TRF-1002"
        );
    }

    private void ensureReplenishment(
            Product product,
            Location location,
            ReplenishmentPriority priority,
            ReplenishmentStatus status,
            int incomingStock,
            Long forecastId,
            Long purchaseOrderId,
            String notes
    ) {
        if (replenishmentRepository.existsByProductIdAndLocationIdAndStatus(product.getId(), location.getId(), status)) {
            return;
        }
        Inventory inv = inventoryRepository.findByProductIdAndLocationId(product.getId(), location.getId()).orElseThrow();
        DemandForecast forecast = forecastRepository.findById(forecastId).orElseThrow();
        BigDecimal avgDemand = forecast.getPredictedDailyDemand();
        int leadTimeDays = 5;
        int safetyStock = Math.max(2, (int) Math.ceil(avgDemand.doubleValue() * Math.sqrt(leadTimeDays) * 0.5));
        int reorderPoint = (int) Math.ceil(avgDemand.doubleValue() * leadTimeDays) + safetyStock;
        int targetStock = (int) Math.ceil(avgDemand.doubleValue() * (leadTimeDays + 14)) + safetyStock;
        int recommendedQty = Math.max(10, targetStock - (inv.getAvailable() + incomingStock));

        ReplenishmentRecommendation rec = new ReplenishmentRecommendation();
        rec.setProduct(product);
        rec.setLocation(location);
        rec.setCurrentOnHand(inv.getOnHand());
        rec.setReservedStock(inv.getReserved());
        rec.setAvailableStock(inv.getAvailable());
        rec.setIncomingStock(incomingStock);
        rec.setAvgDailyDemand(avgDemand);
        rec.setLeadTimeDays(leadTimeDays);
        rec.setSafetyStock(safetyStock);
        rec.setReorderPoint(reorderPoint);
        rec.setTargetStock(targetStock);
        rec.setRecommendedQuantity(recommendedQty);
        rec.setPriority(priority);
        rec.setStatus(status);
        rec.setForecastId(forecastId);
        rec.setPurchaseOrderId(purchaseOrderId);
        rec.setNotes(notes);
        replenishmentRepository.saveAndFlush(rec);
    }
}

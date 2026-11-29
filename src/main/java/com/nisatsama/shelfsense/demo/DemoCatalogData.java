package com.nisatsama.shelfsense.demo;

import com.nisatsama.shelfsense.location.LocationType;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic enterprise retail catalog, supplier network, and location topology
 * definitions used strictly for isolated recruiter demo provisioning.
 */
public final class DemoCatalogData {

    private DemoCatalogData() {
    }

    public record LocationSpec(String code, String name, LocationType type, String address, double demandScale) {
    }

    public record SupplierSpec(String code, String name, String email, String phone, String address, int leadTimeDays) {
    }

    public record ProductSpec(
            String sku,
            String name,
            String category,
            String unitPrice,
            String supplierCode,
            double baseDailyDemand
    ) {
    }

    public static List<LocationSpec> locations() {
        return List.of(
                new LocationSpec("WH_WEST_01", "West Coast Regional Warehouse", LocationType.WAREHOUSE, "1400 Harbor Logistics Way, Oakland, CA", 1.0),
                new LocationSpec("WH_CENTRAL_01", "Central Fulfillment Warehouse", LocationType.WAREHOUSE, "3950 Alliance Parkway, Fort Worth, TX", 1.0),
                new LocationSpec("DC_CA_01", "Northern California Distribution Center", LocationType.DISTRIBUTION_CENTER, "820 Central Valley Pkwy, Tracy, CA", 1.0),
                new LocationSpec("CA_1", "San Francisco Flagship Store", LocationType.STORE, "450 Market St, San Francisco, CA", 1.25),
                new LocationSpec("CA_2", "Palo Alto Retail Store", LocationType.STORE, "210 University Ave, Palo Alto, CA", 0.92),
                new LocationSpec("CA_3", "Los Angeles Westside Store", LocationType.STORE, "11400 Olympic Blvd, Los Angeles, CA", 1.15),
                new LocationSpec("TX_1", "Austin Domain Store", LocationType.STORE, "11600 Century Oaks Terrace, Austin, TX", 0.98)
        );
    }

    public static List<SupplierSpec> suppliers() {
        return List.of(
                new SupplierSpec("SUP-PACIFIC", "Pacific Natural Foods Co.", "orders@pacificnatural.example.com", "+1-415-555-0101", "880 Embarcadero, San Francisco, CA", 5),
                new SupplierSpec("SUP-SUNVALLEY", "SunValley Fresh Pantry", "supply@sunvalleypantry.example.com", "+1-559-555-0102", "412 Orchard Way, Fresno, CA", 4),
                new SupplierSpec("SUP-HEARTLAND", "Heartland Grain & Mills", "dispatch@heartlandgrain.example.com", "+1-515-555-0103", "190 Prairie Ave, Des Moines, IA", 6),
                new SupplierSpec("SUP-COASTAL", "Coastal Beverage Distributors", "supply@coastalbev.example.com", "+1-510-555-0104", "720 Maritime Way, Oakland, CA", 7),
                new SupplierSpec("SUP-CASCADE", "Cascade Craft Drinks Ltd.", "orders@cascadedrinks.example.com", "+1-503-555-0105", "305 Columbia Blvd, Portland, OR", 5),
                new SupplierSpec("SUP-BAYBEV", "Bayfront Bottling & Tea", "wholesale@bayfrontbev.example.com", "+1-619-555-0106", "510 Pacific Hwy, San Diego, CA", 6),
                new SupplierSpec("SUP-PUREBODY", "PureBody Botanics Inc.", "replenish@purebody.example.com", "+1-310-555-0107", "218 Abbot Kinney Blvd, Venice, CA", 7),
                new SupplierSpec("SUP-DERMACARE", "Sierra Personal Care Supply", "orders@sierracare.example.com", "+1-775-555-0108", "940 Sierra Ctr, Reno, NV", 8),
                new SupplierSpec("SUP-GREENHOME", "GreenHome Supply Group", "procurement@greenhome.example.com", "+1-206-555-0109", "640 Duwamish Industrial Way, Seattle, WA", 10),
                new SupplierSpec("SUP-APEXHOME", "Apex Home Goods Logistics", "trade@apexhomegoods.example.com", "+1-602-555-0110", "1740 Sky Harbor Cir, Phoenix, AZ", 9),
                new SupplierSpec("SUP-NORDIC", "Nordic Clean Living Co.", "orders@nordicclean.example.com", "+1-612-555-0111", "480 North Loop, Minneapolis, MN", 6),
                new SupplierSpec("SUP-VOLTTECH", "VoltEdge Consumer Electronics", "channel@voltedge.example.com", "+1-408-555-0112", "2200 Innovation Dr, San Jose, CA", 11),
                new SupplierSpec("SUP-LUMEN", "Lumen Smart Accessories Ltd.", "sales@lumensmart.example.com", "+1-512-555-0113", "910 Congress Ave, Austin, TX", 9),
                new SupplierSpec("SUP-SUMMIT", "Summit Office & Paper Goods", "orders@summitoffice.example.com", "+1-303-555-0114", "1320 Blake St, Denver, CO", 5),
                new SupplierSpec("SUP-ARTISAN", "Artisan Desk & Stationery Co.", "trade@artisandesk.example.com", "+1-312-555-0115", "775 Fulton Market, Chicago, IL", 7)
        );
    }

    public static List<ProductSpec> products() {
        List<ProductSpec> list = new ArrayList<>(120);

        // GROCERY (20 items)
        list.add(new ProductSpec("FOODS_3_090", "Organic Rolled Oats 1kg", "GROCERY", "4.50", "SUP-PACIFIC", 6.4));
        list.add(new ProductSpec("FOODS_2_144", "Artisan Sourdough Loaf", "GROCERY", "5.25", "SUP-PACIFIC", 4.8));
        list.add(new ProductSpec("FOODS_1_218", "Extra Virgin Olive Oil 750ml", "GROCERY", "14.90", "SUP-SUNVALLEY", 2.9));
        list.add(new ProductSpec("GROC_1_004", "California Almond Butter 450g", "GROCERY", "9.95", "SUP-SUNVALLEY", 3.1));
        list.add(new ProductSpec("GROC_1_005", "San Marzano Plum Tomatoes 800g", "GROCERY", "4.20", "SUP-SUNVALLEY", 5.2));
        list.add(new ProductSpec("GROC_1_006", "Bronze-Die Spaghetti 500g", "GROCERY", "3.45", "SUP-HEARTLAND", 6.1));
        list.add(new ProductSpec("GROC_1_007", "Aged Sharp Cheddar Block 250g", "GROCERY", "6.80", "SUP-PACIFIC", 4.5));
        list.add(new ProductSpec("GROC_1_008", "Pasture-Raised Large Eggs 12ct", "GROCERY", "5.90", "SUP-PACIFIC", 7.8));
        list.add(new ProductSpec("GROC_1_009", "Greek Strained Yogurt 900g", "GROCERY", "6.40", "SUP-PACIFIC", 5.6));
        list.add(new ProductSpec("GROC_1_010", "Wildflower Raw Honey 500g", "GROCERY", "11.20", "SUP-SUNVALLEY", 2.4));
        list.add(new ProductSpec("GROC_1_011", "Steel-Cut Whole Oats 900g", "GROCERY", "4.85", "SUP-HEARTLAND", 3.8));
        list.add(new ProductSpec("GROC_1_012", "Tri-Color Organic Quinoa 1kg", "GROCERY", "8.40", "SUP-HEARTLAND", 2.7));
        list.add(new ProductSpec("GROC_1_013", "Sea Salt Dark Chocolate 100g", "GROCERY", "3.95", "SUP-PACIFIC", 5.1));
        list.add(new ProductSpec("GROC_1_014", "Roasted Chickpea Crisps 140g", "GROCERY", "4.10", "SUP-SUNVALLEY", 4.4));
        list.add(new ProductSpec("GROC_1_015", "Himalayan Basmati Rice 2kg", "GROCERY", "7.95", "SUP-HEARTLAND", 3.6));
        list.add(new ProductSpec("GROC_1_016", "Smoked Paprika Kettle Chips", "GROCERY", "3.75", "SUP-SUNVALLEY", 5.9));
        list.add(new ProductSpec("GROC_1_017", "Organic Maple Syrup 375ml", "GROCERY", "10.60", "SUP-PACIFIC", 2.2));
        list.add(new ProductSpec("GROC_1_018", "Sprouted Whole Wheat Tortillas", "GROCERY", "4.40", "SUP-HEARTLAND", 4.7));
        list.add(new ProductSpec("GROC_1_019", "Roasted Garlic Pasta Sauce 680g", "GROCERY", "5.60", "SUP-SUNVALLEY", 4.9));
        list.add(new ProductSpec("GROC_1_020", "Mixed Berry Chia Granola 400g", "GROCERY", "6.15", "SUP-HEARTLAND", 3.9));

        // BEVERAGES (20 items)
        list.add(new ProductSpec("BEV_1_042", "Cold Brew Coffee Concentrate 1L", "BEVERAGES", "8.75", "SUP-COASTAL", 5.4));
        list.add(new ProductSpec("BEV_2_115", "Sparkling Mineral Water 12-Pack", "BEVERAGES", "7.40", "SUP-COASTAL", 7.1));
        list.add(new ProductSpec("BEV_1_003", "Matcha Green Tea Latte 6-Pack", "BEVERAGES", "11.50", "SUP-CASCADE", 3.4));
        list.add(new ProductSpec("BEV_1_004", "Cold-Pressed Valencia Orange 1L", "BEVERAGES", "6.20", "SUP-BAYBEV", 5.2));
        list.add(new ProductSpec("BEV_1_005", "Ginger Turmeric Kombucha 473ml", "BEVERAGES", "3.90", "SUP-CASCADE", 6.3));
        list.add(new ProductSpec("BEV_1_006", "Unsweetened Oat Milk Barista 1L", "BEVERAGES", "4.35", "SUP-COASTAL", 6.9));
        list.add(new ProductSpec("BEV_1_007", "Single-Origin Espresso Beans 340g", "BEVERAGES", "15.80", "SUP-CASCADE", 2.8));
        list.add(new ProductSpec("BEV_1_008", "Electrolyte Citrus Hydration 8pk", "BEVERAGES", "10.25", "SUP-BAYBEV", 4.1));
        list.add(new ProductSpec("BEV_1_009", "Blood Orange Sparkling Tonic 4pk", "BEVERAGES", "6.90", "SUP-CASCADE", 3.9));
        list.add(new ProductSpec("BEV_1_010", "Pure Coconut Water 1L", "BEVERAGES", "4.60", "SUP-BAYBEV", 4.8));
        list.add(new ProductSpec("BEV_1_011", "Chamomile Herbal Tea Bags 40ct", "BEVERAGES", "5.40", "SUP-BAYBEV", 3.3));
        list.add(new ProductSpec("BEV_1_012", "Earl Grey Loose Leaf Tin 150g", "BEVERAGES", "12.40", "SUP-CASCADE", 2.1));
        list.add(new ProductSpec("BEV_1_013", "Nitro Oat Draft Latte 4-Pack", "BEVERAGES", "9.80", "SUP-COASTAL", 3.6));
        list.add(new ProductSpec("BEV_1_014", "Grapefruit Seltzer Variety 12pk", "BEVERAGES", "8.95", "SUP-COASTAL", 6.2));
        list.add(new ProductSpec("BEV_1_015", "Tart Cherry Recovery Juice 946ml", "BEVERAGES", "7.85", "SUP-BAYBEV", 2.5));
        list.add(new ProductSpec("BEV_1_016", "Organic Almond Breeze Milk 1.8L", "BEVERAGES", "5.10", "SUP-COASTAL", 5.5));
        list.add(new ProductSpec("BEV_1_017", "Yuzu Sparkling Botanical Drink", "BEVERAGES", "3.40", "SUP-CASCADE", 4.9));
        list.add(new ProductSpec("BEV_1_018", "Classic Lemonade Glass Bottle", "BEVERAGES", "3.95", "SUP-BAYBEV", 4.6));
        list.add(new ProductSpec("BEV_1_019", "Roasted Chicory Coffee Alternative", "BEVERAGES", "9.20", "SUP-CASCADE", 1.9));
        list.add(new ProductSpec("BEV_1_020", "Spring Still Water Case 24pk", "BEVERAGES", "6.50", "SUP-COASTAL", 8.4));

        // PERSONAL_CARE (20 items)
        list.add(new ProductSpec("CARE_1_055", "Botanical Hand Soap 500ml", "PERSONAL_CARE", "6.20", "SUP-PUREBODY", 4.4));
        list.add(new ProductSpec("CARE_1_002", "Niacinamide Gentle Cleanser 250ml", "PERSONAL_CARE", "14.50", "SUP-DERMACARE", 2.9));
        list.add(new ProductSpec("CARE_1_003", "Rosemary Volumizing Shampoo 400ml", "PERSONAL_CARE", "11.80", "SUP-PUREBODY", 3.2));
        list.add(new ProductSpec("CARE_1_004", "Argan Hydrating Conditioner 400ml", "PERSONAL_CARE", "12.20", "SUP-PUREBODY", 2.8));
        list.add(new ProductSpec("CARE_1_005", "Mineral Daily SPF 50 Lotion", "PERSONAL_CARE", "16.90", "SUP-DERMACARE", 2.5));
        list.add(new ProductSpec("CARE_1_006", "Eucalyptus Body Wash 500ml", "PERSONAL_CARE", "9.40", "SUP-PUREBODY", 3.8));
        list.add(new ProductSpec("CARE_1_007", "Bamboo Charcoal Toothpaste 120g", "PERSONAL_CARE", "5.60", "SUP-DERMACARE", 4.9));
        list.add(new ProductSpec("CARE_1_008", "Soft Bamboo Toothbrush 4-Pack", "PERSONAL_CARE", "7.90", "SUP-PUREBODY", 3.4));
        list.add(new ProductSpec("CARE_1_009", "Aluminum-Free Cedar Deodorant", "PERSONAL_CARE", "8.75", "SUP-PUREBODY", 4.1));
        list.add(new ProductSpec("CARE_1_010", "Shea Butter Daily Body Lotion", "PERSONAL_CARE", "10.80", "SUP-DERMACARE", 3.1));
        list.add(new ProductSpec("CARE_1_011", "Peppermint Lip Balm 3-Pack", "PERSONAL_CARE", "6.40", "SUP-PUREBODY", 4.7));
        list.add(new ProductSpec("CARE_1_012", "Micellar Cleansing Water 400ml", "PERSONAL_CARE", "9.90", "SUP-DERMACARE", 3.0));
        list.add(new ProductSpec("CARE_1_013", "Silk Dental Floss Mint 2-Pack", "PERSONAL_CARE", "5.25", "SUP-DERMACARE", 4.2));
        list.add(new ProductSpec("CARE_1_014", "Hyaluronic Eye Gel Serum 15ml", "PERSONAL_CARE", "18.50", "SUP-DERMACARE", 1.8));
        list.add(new ProductSpec("CARE_1_015", "Oatmeal Soothing Bar Soap 3pk", "PERSONAL_CARE", "8.20", "SUP-PUREBODY", 3.9));
        list.add(new ProductSpec("CARE_1_016", "Alcohol-Free Whitening Mouthwash", "PERSONAL_CARE", "6.95", "SUP-DERMACARE", 3.7));
        list.add(new ProductSpec("CARE_1_017", "Ceramide Barrier Night Cream", "PERSONAL_CARE", "19.95", "SUP-DERMACARE", 1.7));
        list.add(new ProductSpec("CARE_1_018", "Organic Cotton Facial Rounds 100", "PERSONAL_CARE", "4.30", "SUP-PUREBODY", 5.3));
        list.add(new ProductSpec("CARE_1_019", "Lavender Bath Salts 750g", "PERSONAL_CARE", "11.40", "SUP-PUREBODY", 2.3));
        list.add(new ProductSpec("CARE_1_020", "Precision Beard & Brow Trimmer Oil", "PERSONAL_CARE", "13.25", "SUP-DERMACARE", 1.9));

        // HOUSEHOLD (20 items)
        list.add(new ProductSpec("HOUSE_1_301", "Plant-Based Laundry Detergent 2L", "HOUSEHOLD", "12.50", "SUP-GREENHOME", 3.9));
        list.add(new ProductSpec("HOUSE_2_088", "Bamboo Paper Towels 6-Roll", "HOUSEHOLD", "9.80", "SUP-GREENHOME", 5.7));
        list.add(new ProductSpec("HOUSE_1_003", "Unscented Bath Tissue 12-Roll", "HOUSEHOLD", "11.90", "SUP-GREENHOME", 6.4));
        list.add(new ProductSpec("HOUSE_1_004", "Citrus Dishwashing Liquid 750ml", "HOUSEHOLD", "4.95", "SUP-NORDIC", 5.8));
        list.add(new ProductSpec("HOUSE_1_005", "Dishwasher Pods Free & Clear 40ct", "HOUSEHOLD", "13.60", "SUP-NORDIC", 3.6));
        list.add(new ProductSpec("HOUSE_1_006", "Compostable Tall Kitchen Bags 45ct", "HOUSEHOLD", "10.40", "SUP-GREENHOME", 4.5));
        list.add(new ProductSpec("HOUSE_1_007", "Multi-Surface Lavender Cleaner", "HOUSEHOLD", "5.40", "SUP-NORDIC", 4.8));
        list.add(new ProductSpec("HOUSE_1_008", "Microfiber Cleaning Cloths 8-Pack", "HOUSEHOLD", "8.90", "SUP-APEXHOME", 3.2));
        list.add(new ProductSpec("HOUSE_1_009", "Airtight Glass Meal Prep Set 5pc", "HOUSEHOLD", "24.90", "SUP-APEXHOME", 1.8));
        list.add(new ProductSpec("HOUSE_1_010", "Heavy-Duty Cellulose Sponges 6pk", "HOUSEHOLD", "5.75", "SUP-NORDIC", 5.1));
        list.add(new ProductSpec("HOUSE_1_011", "Wool Dryer Balls Natural 4-Pack", "HOUSEHOLD", "11.20", "SUP-GREENHOME", 2.3));
        list.add(new ProductSpec("HOUSE_1_012", "Stainless Insulated Tumbler 590ml", "HOUSEHOLD", "17.50", "SUP-APEXHOME", 2.1));
        list.add(new ProductSpec("HOUSE_1_013", "Natural Beeswax Food Wraps 3pc", "HOUSEHOLD", "14.20", "SUP-GREENHOME", 1.9));
        list.add(new ProductSpec("HOUSE_1_014", "Glass Spray Bottle Trigger 500ml", "HOUSEHOLD", "6.80", "SUP-APEXHOME", 2.7));
        list.add(new ProductSpec("HOUSE_1_015", "HEPA Replacement Air Filter 2pk", "HOUSEHOLD", "29.95", "SUP-APEXHOME", 1.5));
        list.add(new ProductSpec("HOUSE_1_016", "Oxygen Stain Remover Powder 1kg", "HOUSEHOLD", "8.45", "SUP-NORDIC", 3.3));
        list.add(new ProductSpec("HOUSE_1_017", "Cedar Closet Moth Blocks 10pk", "HOUSEHOLD", "9.60", "SUP-GREENHOME", 2.0));
        list.add(new ProductSpec("HOUSE_1_018", "Recycled Facial Tissue Cubes 4pk", "HOUSEHOLD", "6.90", "SUP-GREENHOME", 4.6));
        list.add(new ProductSpec("HOUSE_1_019", "Silicone Baking Mats Set 2-Pack", "HOUSEHOLD", "13.80", "SUP-APEXHOME", 1.9));
        list.add(new ProductSpec("HOUSE_1_020", "Soy Cedarwood Scented Candle", "HOUSEHOLD", "15.40", "SUP-NORDIC", 2.4));

        // ELECTRONICS (20 items)
        list.add(new ProductSpec("ELEC_1_001", "USB-C Braided Cable 2m 100W", "ELECTRONICS", "16.90", "SUP-VOLTTECH", 3.8));
        list.add(new ProductSpec("ELEC_1_002", "GaN 65W Dual-Port Wall Charger", "ELECTRONICS", "34.95", "SUP-VOLTTECH", 2.2));
        list.add(new ProductSpec("ELEC_1_003", "10000mAh Slim Power Bank PD", "ELECTRONICS", "29.50", "SUP-VOLTTECH", 2.4));
        list.add(new ProductSpec("ELEC_1_004", "Ergonomic Wireless Mouse Silent", "ELECTRONICS", "24.00", "SUP-LUMEN", 2.1));
        list.add(new ProductSpec("ELEC_1_005", "Noise-Isolating USB-C Earbuds", "ELECTRONICS", "19.95", "SUP-LUMEN", 2.7));
        list.add(new ProductSpec("ELEC_1_006", "Smart Wi-Fi LED Bulb A19 2-Pack", "ELECTRONICS", "21.50", "SUP-LUMEN", 2.6));
        list.add(new ProductSpec("ELEC_1_007", "6-Outlet Surge Strip with USB", "ELECTRONICS", "26.80", "SUP-VOLTTECH", 2.3));
        list.add(new ProductSpec("ELEC_1_008", "Aluminum Foldable Laptop Stand", "ELECTRONICS", "32.00", "SUP-LUMEN", 1.6));
        list.add(new ProductSpec("ELEC_1_009", "MagSafe 15W Wireless Charger Pad", "ELECTRONICS", "27.90", "SUP-VOLTTECH", 2.0));
        list.add(new ProductSpec("ELEC_1_010", "4-Port USB-C 10Gbps Hub Adapter", "ELECTRONICS", "22.40", "SUP-VOLTTECH", 2.5));
        list.add(new ProductSpec("ELEC_1_011", "Clip-On Video Call Ring Light", "ELECTRONICS", "18.90", "SUP-LUMEN", 1.9));
        list.add(new ProductSpec("ELEC_1_012", "Alkaline AA Batteries 16-Pack", "ELECTRONICS", "12.95", "SUP-VOLTTECH", 4.9));
        list.add(new ProductSpec("ELEC_1_013", "Alkaline AAA Batteries 16-Pack", "ELECTRONICS", "12.45", "SUP-VOLTTECH", 4.4));
        list.add(new ProductSpec("ELEC_1_014", "128GB UHS-I microSDXC Card", "ELECTRONICS", "17.99", "SUP-VOLTTECH", 2.8));
        list.add(new ProductSpec("ELEC_1_015", "Smart Energy Monitor Plug 2-Pack", "ELECTRONICS", "24.50", "SUP-LUMEN", 2.2));
        list.add(new ProductSpec("ELEC_1_016", "Bluetooth Tracking Key Tag", "ELECTRONICS", "23.00", "SUP-LUMEN", 2.4));
        list.add(new ProductSpec("ELEC_1_017", "2.1m HDMI 2.1 Ultra-High-Speed", "ELECTRONICS", "14.80", "SUP-VOLTTECH", 2.7));
        list.add(new ProductSpec("ELEC_1_018", "Screen Cleaning Mist Kit & Cloth", "ELECTRONICS", "9.95", "SUP-LUMEN", 3.5));
        list.add(new ProductSpec("ELEC_1_019", "Compact Bluetooth Travel Speaker", "ELECTRONICS", "39.90", "SUP-LUMEN", 1.4));
        list.add(new ProductSpec("ELEC_1_020", "Digital Kitchen & Desk Timer", "ELECTRONICS", "11.50", "SUP-LUMEN", 2.9));

        // STATIONERY (20 items)
        list.add(new ProductSpec("STAT_1_001", "Dotted Hardcover Notebook A5", "STATIONERY", "12.90", "SUP-ARTISAN", 3.4));
        list.add(new ProductSpec("STAT_1_002", "Fine Point Gel Pens Black 12pk", "STATIONERY", "9.60", "SUP-SUMMIT", 5.2));
        list.add(new ProductSpec("STAT_1_003", "Recycled Copy Paper 500-Sheet", "STATIONERY", "8.40", "SUP-SUMMIT", 4.8));
        list.add(new ProductSpec("STAT_1_004", "Pastel Sticky Notes Cube 6-Pack", "STATIONERY", "6.75", "SUP-SUMMIT", 5.5));
        list.add(new ProductSpec("STAT_1_005", "Ergonomic Mechanical Pencil 3pk", "STATIONERY", "8.20", "SUP-ARTISAN", 3.9));
        list.add(new ProductSpec("STAT_1_006", "Weekly Desk Planner Tear-Off Pad", "STATIONERY", "10.50", "SUP-ARTISAN", 3.1));
        list.add(new ProductSpec("STAT_1_007", "Chisel Tip Highlighters 6-Color", "STATIONERY", "5.90", "SUP-SUMMIT", 4.6));
        list.add(new ProductSpec("STAT_1_008", "Stainless Steel Office Scissors", "STATIONERY", "7.40", "SUP-SUMMIT", 2.8));
        list.add(new ProductSpec("STAT_1_009", "Magnetic Dry-Erase Markers 8pk", "STATIONERY", "11.10", "SUP-SUMMIT", 3.3));
        list.add(new ProductSpec("STAT_1_010", "Kraft Manilla File Folders 25pk", "STATIONERY", "9.25", "SUP-SUMMIT", 3.0));
        list.add(new ProductSpec("STAT_1_011", "Brass Bulldog Binder Clips 24pk", "STATIONERY", "6.80", "SUP-ARTISAN", 3.5));
        list.add(new ProductSpec("STAT_1_012", "Archival Fineliner Sketch Set", "STATIONERY", "14.95", "SUP-ARTISAN", 2.2));
        list.add(new ProductSpec("STAT_1_013", "Desktop Tape Dispenser & 3 Rolls", "STATIONERY", "8.90", "SUP-SUMMIT", 3.6));
        list.add(new ProductSpec("STAT_1_014", "College-Ruled Spiral Trio Pack", "STATIONERY", "7.50", "SUP-SUMMIT", 4.4));
        list.add(new ProductSpec("STAT_1_015", "Matte Felt Desk Mat 80x40cm", "STATIONERY", "19.50", "SUP-ARTISAN", 1.7));
        list.add(new ProductSpec("STAT_1_016", "A4 Expanding Accordion Folder", "STATIONERY", "11.80", "SUP-SUMMIT", 2.4));
        list.add(new ProductSpec("STAT_1_017", "Fountain Ink Refill Cartridges", "STATIONERY", "7.90", "SUP-ARTISAN", 2.1));
        list.add(new ProductSpec("STAT_1_018", "Heavy-Duty Desk Stapler + 1000", "STATIONERY", "13.40", "SUP-SUMMIT", 2.3));
        list.add(new ProductSpec("STAT_1_019", "Laminated Monthly Wall Calendar", "STATIONERY", "14.20", "SUP-ARTISAN", 1.9));
        list.add(new ProductSpec("STAT_1_020", "Whiteboard Cleaning Spray & Pad", "STATIONERY", "6.95", "SUP-SUMMIT", 2.8));

        return List.copyOf(list);
    }
}

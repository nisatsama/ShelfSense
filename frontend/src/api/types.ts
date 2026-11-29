export type AccountRole = 'ADMIN' | 'USER';

export interface Account {
  id: number;
  loginIdentifier: string;
  role: AccountRole;
  enabled: boolean;
  demo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresAt: string;
}

export interface Product {
  id: number;
  sku: string;
  name: string;
  category: string;
  unitPrice: number;
  active: boolean;
}

export type LocationType = 'WAREHOUSE' | 'DISTRIBUTION_CENTER' | 'STORE';

export interface Location {
  id: number;
  code: string;
  name: string;
  type: LocationType;
  address?: string | null;
}

export interface InventoryItem {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  locationId: number;
  locationCode: string;
  locationName: string;
  onHand: number;
  reserved: number;
  available: number;
  version: number;
}

export type AdjustmentReason =
  | 'CYCLE_COUNT'
  | 'DAMAGE'
  | 'SHRINKAGE'
  | 'EXPIRY'
  | 'RESTOCK_CORRECTION'
  | 'RETURN_RESTOCK'
  | 'OTHER';

export interface InventoryTransaction {
  id: number;
  inventoryId: number;
  productId: number;
  sku: string;
  locationId: number;
  locationCode: string;
  type: string;
  quantity: number;
  onHandDelta: number;
  reservedDelta: number;
  referenceId?: number | null;
  reservationId?: number | null;
  createdAt: string;
}

export type ReservationStatus = 'ACTIVE' | 'CONFIRMED' | 'RELEASED' | 'EXPIRED';

export interface Reservation {
  id: number;
  productId: number;
  sku: string;
  locationId: number;
  locationCode: string;
  quantity: number;
  status: ReservationStatus;
  createdAt: string;
  expiresAt?: string | null;
  accountId?: number | null;
}

export type TransferStatus =
  | 'CREATED'
  | 'APPROVED'
  | 'DISPATCHED'
  | 'IN_TRANSIT'
  | 'PARTIALLY_RECEIVED'
  | 'RECEIVED'
  | 'CANCELLED';

export interface Transfer {
  id: number;
  transferNumber: string;
  productId: number;
  sku: string;
  productName: string;
  sourceLocationId: number;
  sourceLocationCode: string;
  sourceLocationName: string;
  destinationLocationId: number;
  destinationLocationCode: string;
  destinationLocationName: string;
  requestedQuantity: number;
  dispatchedQuantity: number;
  receivedQuantity: number;
  damagedQuantity: number;
  remainingToReceive: number;
  status: TransferStatus;
  notes?: string | null;
  dispatchedAt?: string | null;
  receivedAt?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface Supplier {
  id: number;
  code: string;
  name: string;
  contactEmail?: string | null;
  phone?: string | null;
  address?: string | null;
  leadTimeDays: number;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export type PurchaseOrderStatus =
  | 'DRAFT'
  | 'APPROVED'
  | 'ORDERED'
  | 'PARTIALLY_RECEIVED'
  | 'RECEIVED'
  | 'CANCELLED';

export interface PurchaseOrderItem {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  orderedQuantity: number;
  receivedQuantity: number;
  remainingQuantity: number;
  unitCost: number;
}

export interface PurchaseOrder {
  id: number;
  poNumber: string;
  supplierId: number;
  supplierCode: string;
  supplierName: string;
  destinationLocationId: number;
  destinationLocationCode: string;
  destinationLocationName: string;
  status: PurchaseOrderStatus;
  expectedDeliveryDate?: string | null;
  totalAmount: number;
  notes?: string | null;
  createdAt: string;
  updatedAt: string;
  items: PurchaseOrderItem[];
}

export interface GoodsReceipt {
  id: number;
  receiptNumber: string;
  purchaseOrderId: number;
  poNumber: string;
  notes?: string | null;
  receivedAt: string;
  items: Array<{
    id: number;
    purchaseOrderItemId: number;
    productId: number;
    sku: string;
    receivedQuantity: number;
  }>;
}

export interface Forecast {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  locationId: number;
  locationCode: string;
  locationName: string;
  horizonDays: number;
  predictedDailyDemand: number;
  predictedTotalDemand: number;
  modelVersion: string;
  source: string;
  dailyPredictions: Array<{ dayOffset: number; date: string; predictedDemand: number }>;
  generatedAt: string;
}

export interface EvaluationMetricSet {
  mae: number;
  rmse: number;
  wape: number;
  bias: number;
}

export interface ModelInfo {
  status: string;
  model_version?: string;
  error?: string;
  metadata?: {
    selected_model: string;
    dataset: string;
    target_variable: string;
    forecast_horizon_days: number;
    trained_at: string;
    test_metrics: EvaluationMetricSet;
    test_baselines: Record<string, EvaluationMetricSet>;
    limitations?: string[];
  };
  evaluation?: {
    model_version?: string;
    selected_model?: string;
    evaluation_protocol?: string;
    horizon_14_day?: Record<string, EvaluationMetricSet>;
    horizon_28_day?: Record<string, EvaluationMetricSet>;
    one_step_ahead_teacher_forced_reference?: EvaluationMetricSet;
    compounding_error_analysis?: {
      one_step_wape: number;
      recursive_14d_wape: number;
      recursive_28d_wape: number;
      insight: string;
    };
    by_category?: Record<string, EvaluationMetricSet>;
    by_store?: Record<string, EvaluationMetricSet>;
    daily_actual_vs_predicted?: Array<{ day_offset: number; actual: number; predicted: number }>;
  };
}

export type ReplenishmentPriority = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';
export type ReplenishmentStatus = 'PENDING' | 'APPROVED' | 'ORDERED' | 'DISMISSED';

export interface ReplenishmentRecommendation {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  locationId: number;
  locationCode: string;
  locationName: string;
  currentOnHand: number;
  reservedStock: number;
  availableStock: number;
  incomingStock: number;
  incomingPoQuantity?: number;
  incomingTransferQuantity?: number;
  avgDailyDemand: number;
  leadTimeDays: number;
  safetyStock: number;
  reorderPoint: number;
  targetStock: number;
  recommendedQuantity: number;
  priority: ReplenishmentPriority;
  status: ReplenishmentStatus;
  forecastId?: number | null;
  predictedTotalDemand?: number | null;
  forecastHorizonDays?: number | null;
  forecastModelVersion?: string | null;
  forecastSource?: string | null;
  purchaseOrderId?: number | null;
  purchaseOrderNumber?: string | null;
  preferredSupplierId?: number | null;
  preferredSupplierCode?: string | null;
  preferredSupplierName?: string | null;
  preferredSupplierLeadTimeDays?: number | null;
  notes?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface DashboardSummary {
  totalProducts: number;
  totalLocations: number;
  totalInventoryUnits: number;
  totalReservedUnits: number;
  totalAvailableUnits: number;
  totalInventoryValue?: number;
  lowStockItems: number;
  criticalStockItems: number;
  outOfStockItems?: number;
  activeReservations: number;
  pendingTransfers: number;
  pendingPurchaseOrders: number;
  pendingReplenishments: number;
  totalForecasts: number;
  forecastedSeriesCount?: number;
  forecastCoveragePct?: number;
}

export interface DashboardAnalytics {
  inventoryByCategory: Array<{
    category: string;
    productCount: number;
    totalUnits: number;
    availableUnits: number;
    inventoryValue: number;
  }>;
  stockHealthDistribution: Array<{
    status: string;
    label: string;
    count: number;
  }>;
  inventoryByLocation: Array<{
    locationId: number;
    locationCode: string;
    locationName: string;
    locationType: string;
    totalUnits: number;
    availableUnits: number;
    reservedUnits: number;
    inventoryValue: number;
  }>;
  recentDemandTrends: Array<{
    date: string;
    unitsSold: number;
    revenue: number;
  }>;
  forecastByCategory: Array<{
    category: string;
    forecastCount: number;
    mlForecastCount: number;
    baselineForecastCount: number;
    avgDailyDemand: number;
    totalPredictedDemand: number;
  }>;
  mlForecastCount: number;
  baselineForecastCount: number;
  latestMlModelVersion?: string | null;
  replenishmentByStatus: Array<{ name: string; count: number }>;
  replenishmentByPriority: Array<{ name: string; count: number }>;
}

export interface DemandSeriesResponse {
  granularity: 'DAILY' | 'WEEKLY';
  fromDate: string | null;
  toDate: string | null;
  totalUnits: number;
  totalRevenue: number;
  avgDailyUnits: number;
  observationDays: number;
  series: Array<{
    date: string;
    unitsSold: number;
    revenue: number;
    movingAverage7: number;
  }>;
}

export interface CategoryDemandSummary {
  category: string;
  totalUnits: number;
  totalRevenue: number;
  seriesCount: number;
  sharePct: number;
}

export interface DemandCoverageResponse {
  earliestDate: string | null;
  latestDate: string | null;
  totalObservations: number;
  distinctProducts: number;
  distinctLocations: number;
  totalSeries: number;
  availableSeries: Array<{ productId: number; locationId: number }>;
}

export interface ForecastProvisioningStatus {
  status: string;
  modelVersion?: string | null;
  requestedSeries: number;
  succeededSeries: number;
  failedSeries: number;
  errorMessage?: string | null;
  triggeredBy?: string | null;
  completedAt?: string | null;
  mlForecastCount: number;
  baselineForecastCount: number;
  totalForecastCount: number;
}

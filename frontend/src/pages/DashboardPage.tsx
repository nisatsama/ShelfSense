import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Package,
  MapPin,
  Boxes,
  AlertTriangle,
  Truck,
  ShoppingCart,
  RefreshCw,
  TrendingUp,
  DollarSign,
  BookmarkCheck,
  ArrowRight,
} from 'lucide-react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  AreaChart,
  Area,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid,
  Legend,
  Cell,
} from 'recharts';
import { api, extractErrorMessage } from '../api/client';
import type {
  DashboardAnalytics,
  DashboardSummary,
  InventoryItem,
  ReplenishmentRecommendation,
} from '../api/types';
import { ErrorBanner, LoadingSkeleton, PageHeader, StatCard, StatusBadge } from '../components/UiPrimitives';
import { WalkthroughStepper } from '../components/WalkthroughStepper';

const HEALTH_COLORS: Record<string, string> = {
  HEALTHY: '#10b981',
  LOW_STOCK: '#f59e0b',
  CRITICAL: '#f97316',
  OUT_OF_STOCK: '#e11d48',
};

export const DashboardPage: React.FC = () => {
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [analytics, setAnalytics] = useState<DashboardAnalytics | null>(null);
  const [lowStock, setLowStock] = useState<InventoryItem[]>([]);
  const [replenishments, setReplenishments] = useState<ReplenishmentRecommendation[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const [sumRes, anaRes, invRes, repRes] = await Promise.all([
        api.get<DashboardSummary>('/api/v1/dashboard/summary'),
        api.get<DashboardAnalytics>('/api/v1/dashboard/analytics'),
        api.get<InventoryItem[]>('/api/v1/inventory', { params: { lowStockThreshold: 20 } }),
        api.get<ReplenishmentRecommendation[]>('/api/v1/replenishment', { params: { status: 'PENDING' } }),
      ]);
      setSummary(sumRes.data);
      setAnalytics(
        anaRes.data && !Array.isArray(anaRes.data) && Array.isArray(anaRes.data.inventoryByCategory)
          ? anaRes.data
          : null
      );
      setLowStock(Array.isArray(invRes.data) ? invRes.data.slice(0, 8) : []);
      setReplenishments(Array.isArray(repRes.data) ? repRes.data.slice(0, 8) : []);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load dashboard overview.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  if (loading) return <LoadingSkeleton rows={6} />;

  return (
    <div>
      <WalkthroughStepper />

      <PageHeader
        title="Operations Overview"
        subtitle="Executive inventory health, historical demand velocity, ML forecast coverage, and replenishment pipeline."
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <Link
              to="/demand-history"
              className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-3.5 py-2 text-sm font-semibold text-white hover:bg-indigo-500"
            >
              Explore Demand History
              <ArrowRight className="h-4 w-4" />
            </Link>
            <button
              type="button"
              onClick={load}
              className="rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
            >
              Refresh
            </button>
          </div>
        }
      />

      {error && <ErrorBanner message={error} onRetry={load} />}

      {summary && (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-5">
          <StatCard
            label="Total Products"
            value={summary.totalProducts}
            helper={`${summary.totalLocations} active locations`}
            icon={<Package className="h-5 w-5" />}
            tone="info"
          />
          <StatCard
            label="Inventory Value"
            value={`$${Number(summary.totalInventoryValue ?? 0).toLocaleString(undefined, { minimumFractionDigits: 0, maximumFractionDigits: 0 })}`}
            helper="On-hand valuation at retail price"
            icon={<DollarSign className="h-5 w-5" />}
            tone="success"
          />
          <StatCard
            label="Total Inventory Units"
            value={summary.totalInventoryUnits.toLocaleString()}
            helper={`${summary.totalAvailableUnits.toLocaleString()} available · ${summary.totalReservedUnits.toLocaleString()} reserved`}
            icon={<Boxes className="h-5 w-5" />}
            tone="success"
          />
          <StatCard
            label="Low / Out-of-Stock"
            value={`${summary.lowStockItems} / ${summary.outOfStockItems ?? summary.criticalStockItems}`}
            helper={`Available ≤ 20 / ${summary.outOfStockItems !== undefined ? '0 units' : '≤ 5 units'}`}
            icon={<AlertTriangle className="h-5 w-5" />}
            tone={(summary.outOfStockItems ?? summary.criticalStockItems) > 0 ? 'danger' : 'warning'}
          />
          <StatCard
            label="Forecast Coverage"
            value={`${summary.forecastCoveragePct ?? 0}%`}
            helper={`${summary.forecastedSeriesCount ?? summary.totalForecasts} SKU-locations · ${summary.totalForecasts} runs`}
            icon={<TrendingUp className="h-5 w-5" />}
            tone="info"
          />
          <StatCard
            label="Active Locations"
            value={summary.totalLocations}
            helper="Stores, DCs & warehouses"
            icon={<MapPin className="h-5 w-5" />}
          />
          <StatCard
            label="Pending Transfers"
            value={summary.pendingTransfers}
            helper="Created through in-transit"
            icon={<Truck className="h-5 w-5" />}
          />
          <StatCard
            label="Open Purchase Orders"
            value={summary.pendingPurchaseOrders}
            helper="Draft through partial receipt"
            icon={<ShoppingCart className="h-5 w-5" />}
          />
          <StatCard
            label="Active Reservations"
            value={summary.activeReservations}
            helper="Scoped to active session"
            icon={<BookmarkCheck className="h-5 w-5" />}
          />
          <StatCard
            label="Replenishment Alerts"
            value={summary.pendingReplenishments}
            helper="Below reorder point"
            icon={<RefreshCw className="h-5 w-5" />}
            tone={summary.pendingReplenishments > 0 ? 'warning' : 'default'}
          />
        </div>
      )}

      {/* Primary Charts Grid */}
      {analytics && (
        <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-2">
          {/* 1. Inventory Value by Category */}
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-slate-900">Inventory Valuation by Category</h2>
                <p className="text-xs text-slate-500">On-hand value ($) across retail merchandise groups</p>
              </div>
              <Link to="/products" className="text-xs font-medium text-indigo-600 hover:underline">
                Catalog
              </Link>
            </div>
            {analytics.inventoryByCategory.length === 0 ? (
              <p className="py-12 text-center text-sm text-slate-500">No category inventory data available.</p>
            ) : (
              <div className="h-64">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={analytics.inventoryByCategory}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis dataKey="category" tick={{ fontSize: 10 }} tickFormatter={(v: string) => v.replace(/_/g, ' ')} />
                    <YAxis tick={{ fontSize: 11 }} />
                    <Tooltip formatter={(val: number) => `$${Number(val).toLocaleString()}`} />
                    <Bar dataKey="inventoryValue" name="Inventory Value ($)" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>

          {/* 2. Stock Health Distribution */}
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-slate-900">Stock Health Distribution</h2>
                <p className="text-xs text-slate-500">Healthy (&gt;20), Low (6–20), Critical (1–5), Out of Stock (0)</p>
              </div>
              <Link to="/inventory" className="text-xs font-medium text-indigo-600 hover:underline">
                Inventory
              </Link>
            </div>
            <div className="h-64">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={analytics.stockHealthDistribution}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                  <YAxis tick={{ fontSize: 11 }} />
                  <Tooltip />
                  <Bar dataKey="count" name="SKU-Locations" radius={[4, 4, 0, 0]}>
                    {analytics.stockHealthDistribution.map((entry) => (
                      <Cell key={entry.status} fill={HEALTH_COLORS[entry.status] || '#64748b'} />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>

          {/* 3. Inventory Across Locations */}
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-slate-900">Inventory Across Network Locations</h2>
                <p className="text-xs text-slate-500">Available vs reserved stock across warehouses, DCs, and stores</p>
              </div>
              <Link to="/locations" className="text-xs font-medium text-indigo-600 hover:underline">
                Network
              </Link>
            </div>
            <div className="h-64">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={analytics.inventoryByLocation}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="locationCode" tick={{ fontSize: 11 }} />
                  <YAxis tick={{ fontSize: 11 }} />
                  <Tooltip />
                  <Legend />
                  <Bar dataKey="availableUnits" name="Available" stackId="a" fill="#0ea5e9" />
                  <Bar dataKey="reservedUnits" name="Reserved" stackId="a" fill="#f59e0b" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>

          {/* 4. Recent 30-Day Demand Trend */}
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-slate-900">Recent 30-Day Demand Velocity</h2>
                <p className="text-xs text-slate-500">Aggregated daily store unit sales from seeded retail history</p>
              </div>
              <Link to="/demand-history" className="text-xs font-medium text-indigo-600 hover:underline">
                Full history
              </Link>
            </div>
            {analytics.recentDemandTrends.length === 0 ? (
              <p className="py-12 text-center text-sm text-slate-500">No historical demand observations available yet.</p>
            ) : (
              <div className="h-64">
                <ResponsiveContainer width="100%" height="100%">
                  <AreaChart data={analytics.recentDemandTrends}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis dataKey="date" tick={{ fontSize: 10 }} minTickGap={18} />
                    <YAxis tick={{ fontSize: 11 }} />
                    <Tooltip />
                    <Area type="monotone" dataKey="unitsSold" name="Daily Units Sold" stroke="#0f172a" fill="#e2e8f0" strokeWidth={2} />
                  </AreaChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>

          {/* 5. Forecast Overview by Category */}
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-slate-900">ML Forecast Overview by Category</h2>
                <p className="text-xs text-slate-500">
                  {analytics.mlForecastCount} ML forecasts ({analytics.latestMlModelVersion || 'model ready'}) ·{' '}
                  {analytics.baselineForecastCount} statistical baselines
                </p>
              </div>
              <Link to="/forecasting" className="text-xs font-medium text-indigo-600 hover:underline">
                Inspect forecasts
              </Link>
            </div>
            {analytics.forecastByCategory.length === 0 ? (
              <p className="py-12 text-center text-sm text-slate-500">No persisted forecasts available yet.</p>
            ) : (
              <div className="h-64">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={analytics.forecastByCategory}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis dataKey="category" tick={{ fontSize: 10 }} tickFormatter={(v: string) => v.replace(/_/g, ' ')} />
                    <YAxis tick={{ fontSize: 11 }} />
                    <Tooltip />
                    <Bar dataKey="avgDailyDemand" name="Avg Predicted Daily Units" fill="#6366f1" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>

          {/* 6. Replenishment Pipeline Status */}
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <div className="mb-3 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-slate-900">Replenishment Pipeline Breakdown</h2>
                <p className="text-xs text-slate-500">Recommendation workflow state and urgency tiers</p>
              </div>
              <Link to="/replenishment" className="text-xs font-medium text-indigo-600 hover:underline">
                Manage replenishment
              </Link>
            </div>
            <div className="h-64">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={analytics.replenishmentByStatus}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="name" tick={{ fontSize: 11 }} />
                  <YAxis tick={{ fontSize: 11 }} />
                  <Tooltip />
                  <Bar dataKey="count" name="Recommendations" fill="#0f766e" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
      )}

      {/* Actionable Operational Tables */}
      <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-2">
        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="text-sm font-semibold text-slate-900">Low-Stock Alerts</h2>
            <Link to="/inventory" className="text-xs font-medium text-indigo-600 hover:underline">
              View all inventory
            </Link>
          </div>
          {lowStock.length === 0 ? (
            <p className="py-8 text-center text-sm text-slate-500">All tracked SKUs are above low-stock threshold.</p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-100 text-xs uppercase text-slate-500">
                  <tr>
                    <th className="py-2">SKU</th>
                    <th className="py-2">Location</th>
                    <th className="py-2 text-right">Available</th>
                    <th className="py-2 text-right">Reserved</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {lowStock.map((item) => (
                    <tr key={item.id}>
                      <td className="py-2.5 font-mono text-xs font-semibold text-slate-900">{item.sku}</td>
                      <td className="py-2.5 text-slate-600">{item.locationCode}</td>
                      <td className={`py-2.5 text-right font-semibold ${item.available <= 5 ? 'text-rose-600' : 'text-amber-600'}`}>
                        {item.available}
                      </td>
                      <td className="py-2.5 text-right text-slate-500">{item.reserved}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="text-sm font-semibold text-slate-900">Priority Replenishment Queue</h2>
            <Link to="/replenishment" className="text-xs font-medium text-indigo-600 hover:underline">
              Open replenishment
            </Link>
          </div>
          {replenishments.length === 0 ? (
            <p className="py-8 text-center text-sm text-slate-500">No pending replenishment actions.</p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-100 text-xs uppercase text-slate-500">
                  <tr>
                    <th className="py-2">SKU</th>
                    <th className="py-2">Location</th>
                    <th className="py-2 text-right">Avail</th>
                    <th className="py-2 text-right">ROP</th>
                    <th className="py-2 text-right">Order Qty</th>
                    <th className="py-2">Priority</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {replenishments.map((r) => (
                    <tr key={r.id}>
                      <td className="py-2.5 font-mono text-xs font-semibold text-slate-900">{r.sku}</td>
                      <td className="py-2.5 text-slate-600">{r.locationCode}</td>
                      <td className="py-2.5 text-right">{r.availableStock}</td>
                      <td className="py-2.5 text-right">{r.reorderPoint}</td>
                      <td className="py-2.5 text-right font-semibold text-indigo-700">{r.recommendedQuantity}</td>
                      <td className="py-2.5"><StatusBadge status={r.priority} /></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

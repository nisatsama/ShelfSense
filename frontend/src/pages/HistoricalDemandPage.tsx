import React, { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ResponsiveContainer,
  ComposedChart,
  Area,
  Line,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid,
  Legend,
} from 'recharts';
import { ArrowRight, Calendar, Layers, ShoppingBag, TrendingUp } from 'lucide-react';
import { api, extractErrorMessage } from '../api/client';
import type {
  CategoryDemandSummary,
  DemandCoverageResponse,
  DemandSeriesResponse,
  Location,
  Product,
} from '../api/types';
import { EmptyState, ErrorBanner, LoadingSkeleton, PageHeader, StatCard } from '../components/UiPrimitives';
import { WalkthroughStepper } from '../components/WalkthroughStepper';

export const HistoricalDemandPage: React.FC = () => {
  const navigate = useNavigate();

  const [products, setProducts] = useState<Product[]>([]);
  const [locations, setLocations] = useState<Location[]>([]);
  const [coverage, setCoverage] = useState<DemandCoverageResponse | null>(null);
  const [seriesData, setSeriesData] = useState<DemandSeriesResponse | null>(null);
  const [categorySummary, setCategorySummary] = useState<CategoryDemandSummary[]>([]);

  const [category, setCategory] = useState('');
  const [productId, setProductId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [granularity, setGranularity] = useState<'DAILY' | 'WEEKLY'>('DAILY');
  const [rangePreset, setRangePreset] = useState<'30' | '90' | '180' | 'ALL'>('90');
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');

  const [initialLoading, setInitialLoading] = useState(true);
  const [chartLoading, setChartLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadMetadata = async () => {
    setInitialLoading(true);
    setError(null);
    try {
      const [prodRes, locRes, covRes] = await Promise.all([
        api.get<Product[]>('/api/v1/products'),
        api.get<Location[]>('/api/v1/locations'),
        api.get<DemandCoverageResponse>('/api/v1/demand-history/coverage'),
      ]);
      setProducts(prodRes.data);
      setLocations(locRes.data);
      setCoverage(covRes.data);

      if (covRes.data?.latestDate) {
        setToDate(covRes.data.latestDate);
        const end = new Date(`${covRes.data.latestDate}T00:00:00Z`);
        const start = new Date(end);
        start.setUTCDate(start.getUTCDate() - 89);
        setFromDate(start.toISOString().slice(0, 10));
      }
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load historical demand metadata.'));
    } finally {
      setInitialLoading(false);
    }
  };

  useEffect(() => {
    loadMetadata();
  }, []);

  const applyPreset = (preset: '30' | '90' | '180' | 'ALL') => {
    setRangePreset(preset);
    if (!coverage?.latestDate) return;
    if (preset === 'ALL') {
      setFromDate(coverage.earliestDate || '');
      setToDate(coverage.latestDate || '');
      return;
    }
    const end = new Date(`${coverage.latestDate}T00:00:00Z`);
    const start = new Date(end);
    start.setUTCDate(start.getUTCDate() - (Number(preset) - 1));
    const minDate = coverage.earliestDate || '';
    const computedStart = start.toISOString().slice(0, 10);
    setFromDate(minDate && computedStart < minDate ? minDate : computedStart);
    setToDate(coverage.latestDate);
  };

  const loadSeriesAndCategories = async () => {
    setChartLoading(true);
    setError(null);
    try {
      const params: Record<string, string | number> = { granularity };
      if (productId) params.productId = Number(productId);
      if (locationId) params.locationId = Number(locationId);
      if (!productId && category) params.category = category;
      if (fromDate) params.from = fromDate;
      if (toDate) params.to = toDate;

      const catParams: Record<string, string | number> = {};
      if (locationId) catParams.locationId = Number(locationId);
      if (fromDate) catParams.from = fromDate;
      if (toDate) catParams.to = toDate;

      const [serRes, catRes] = await Promise.all([
        api.get<DemandSeriesResponse>('/api/v1/demand-history/series', { params }),
        api.get<CategoryDemandSummary[]>('/api/v1/demand-history/category-summary', { params: catParams }),
      ]);
      setSeriesData(serRes.data);
      setCategorySummary(catRes.data);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load historical demand series.'));
    } finally {
      setChartLoading(false);
    }
  };

  useEffect(() => {
    if (!initialLoading) {
      loadSeriesAndCategories();
    }
  }, [initialLoading, productId, locationId, category, granularity, fromDate, toDate]);

  const categories = useMemo(
    () => Array.from(new Set(products.map((p) => p.category))).sort(),
    [products]
  );

  const filteredProducts = useMemo(() => {
    let list = products;
    if (category) {
      list = list.filter((p) => p.category === category);
    }
    if (coverage?.availableSeries?.length) {
      const observedProductIds = new Set(
        coverage.availableSeries
          .filter((s) => !locationId || s.locationId === Number(locationId))
          .map((s) => s.productId)
      );
      const filteredByObs = list.filter((p) => observedProductIds.has(p.id));
      if (filteredByObs.length > 0) return filteredByObs;
    }
    return list;
  }, [products, category, locationId, coverage]);

  const storeLocations = useMemo(() => {
    if (coverage?.availableSeries?.length) {
      const ids = new Set(coverage.availableSeries.map((s) => s.locationId));
      const matched = locations.filter((l) => ids.has(l.id));
      if (matched.length > 0) return matched;
    }
    return locations.filter((l) => l.type === 'STORE');
  }, [locations, coverage]);

  if (initialLoading) return <LoadingSkeleton rows={6} />;

  const handleOpenForecast = () => {
    const query = new URLSearchParams();
    if (productId) query.set('productId', productId);
    if (locationId) query.set('locationId', locationId);
    navigate(`/forecasting${query.toString() ? `?${query.toString()}` : ''}`);
  };

  return (
    <div>
      <WalkthroughStepper />

      <PageHeader
        title="Historical Demand Intelligence"
        subtitle="Explore persisted synthetic retail point-of-sale history across stores, categories, and rolling windows."
        actions={
          <button
            type="button"
            onClick={handleOpenForecast}
            className="inline-flex items-center gap-2 rounded-lg bg-indigo-600 px-3.5 py-2 text-sm font-semibold text-white hover:bg-indigo-500"
          >
            Inspect ML Forecasts
            <ArrowRight className="h-4 w-4" />
          </button>
        }
      />

      {error && <ErrorBanner message={error} onRetry={loadSeriesAndCategories} />}

      {/* KPI Summary Strip */}
      <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard
          label="Units Sold (Window)"
          value={(seriesData?.totalUnits ?? 0).toLocaleString()}
          helper={seriesData?.observationDays ? `${seriesData.observationDays} observation days` : 'Synthetic POS history'}
          icon={<ShoppingBag className="h-5 w-5" />}
          tone="info"
        />
        <StatCard
          label="Avg Daily Demand"
          value={Number(seriesData?.avgDailyUnits ?? 0).toFixed(2)}
          helper="Units per day in selected scope"
          icon={<TrendingUp className="h-5 w-5" />}
          tone="success"
        />
        <StatCard
          label="Observed Revenue"
          value={`$${Number(seriesData?.totalRevenue ?? 0).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`}
          helper="Historical unit sales × price"
          icon={<Layers className="h-5 w-5" />}
        />
        <StatCard
          label="Dataset Date Coverage"
          value={coverage?.totalObservations ? `${coverage.totalObservations.toLocaleString()} pts` : '0 pts'}
          helper={
            coverage?.earliestDate && coverage?.latestDate
              ? `${coverage.earliestDate} → ${coverage.latestDate}`
              : 'No history seeded'
          }
          icon={<Calendar className="h-5 w-5" />}
        />
      </div>

      {/* Filters & Controls */}
      <div className="mb-6 rounded-xl border border-slate-200 bg-white p-4 shadow-xs">
        <div className="grid grid-cols-1 gap-3 md:grid-cols-5">
          <div>
            <label htmlFor="hd-category" className="mb-1 block text-xs font-medium text-slate-600">
              Category
            </label>
            <select
              id="hd-category"
              value={category}
              onChange={(e) => {
                setCategory(e.target.value);
                setProductId('');
              }}
              className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-800"
            >
              <option value="">All Categories</option>
              {categories.map((c) => (
                <option key={c} value={c}>
                  {c.replace(/_/g, ' ')}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="hd-product" className="mb-1 block text-xs font-medium text-slate-600">
              Product / SKU
            </label>
            <select
              id="hd-product"
              value={productId}
              onChange={(e) => setProductId(e.target.value)}
              className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-800"
            >
              <option value="">All Products (Aggregated)</option>
              {filteredProducts.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.sku} — {p.name}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="hd-location" className="mb-1 block text-xs font-medium text-slate-600">
              Store Location
            </label>
            <select
              id="hd-location"
              value={locationId}
              onChange={(e) => setLocationId(e.target.value)}
              className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-800"
            >
              <option value="">All Stores (Aggregated)</option>
              {storeLocations.map((l) => (
                <option key={l.id} value={l.id}>
                  {l.code} — {l.name}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="hd-from" className="mb-1 block text-xs font-medium text-slate-600">
              From Date
            </label>
            <input
              id="hd-from"
              type="date"
              value={fromDate}
              onChange={(e) => setFromDate(e.target.value)}
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-800"
            />
          </div>

          <div>
            <label htmlFor="hd-to" className="mb-1 block text-xs font-medium text-slate-600">
              To Date
            </label>
            <input
              id="hd-to"
              type="date"
              value={toDate}
              onChange={(e) => setToDate(e.target.value)}
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-800"
            />
          </div>
        </div>

        <div className="mt-3 flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-3">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="mr-1 text-xs font-medium text-slate-500">Range:</span>
            {([
              ['30', '30D'],
              ['90', '90D'],
              ['180', '6M'],
              ['ALL', 'Full History'],
            ] as const).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => applyPreset(key)}
                className={`rounded-md border px-2.5 py-1 text-xs font-semibold ${
                  rangePreset === key
                    ? 'border-indigo-600 bg-indigo-600 text-white'
                    : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-1.5">
            <span className="mr-1 text-xs font-medium text-slate-500">Aggregation:</span>
            {(['DAILY', 'WEEKLY'] as const).map((g) => (
              <button
                key={g}
                type="button"
                onClick={() => setGranularity(g)}
                className={`rounded-md border px-2.5 py-1 text-xs font-semibold ${
                  granularity === g
                    ? 'border-slate-900 bg-slate-900 text-white'
                    : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
                }`}
              >
                {g === 'DAILY' ? 'Daily' : 'Weekly'}
              </button>
            ))}
          </div>
        </div>
      </div>

      {/* Main Charts */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs lg:col-span-2">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-sm font-semibold text-slate-900">
                Historical Demand Time Series ({granularity === 'WEEKLY' ? 'Weekly Totals' : 'Daily Units'})
              </h2>
              <p className="text-xs text-slate-500">
                Synthetic retail observations with 7-period rolling mean overlay
              </p>
            </div>
            <span className="rounded-full border border-slate-200 bg-slate-50 px-2.5 py-0.5 text-[11px] font-medium text-slate-600">
              Synthetic Historical Data
            </span>
          </div>

          {chartLoading ? (
            <LoadingSkeleton rows={4} />
          ) : !seriesData?.series?.length ? (
            <EmptyState
              title="No demand observations in filter range"
              description="Adjust your date range, category, product, or store selection."
            />
          ) : (
            <div className="h-80">
              <ResponsiveContainer width="100%" height="100%">
                <ComposedChart data={seriesData.series}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="date" tick={{ fontSize: 10 }} minTickGap={24} />
                  <YAxis tick={{ fontSize: 11 }} />
                  <Tooltip />
                  <Legend />
                  <Area
                    type="monotone"
                    dataKey="unitsSold"
                    name="Observed Units Sold"
                    stroke="#0f172a"
                    fill="#e2e8f0"
                    strokeWidth={1.75}
                  />
                  <Line
                    type="monotone"
                    dataKey="movingAverage7"
                    name="7-Period Moving Avg"
                    stroke="#4f46e5"
                    strokeWidth={2.25}
                    dot={false}
                  />
                </ComposedChart>
              </ResponsiveContainer>
            </div>
          )}
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
          <div className="mb-3">
            <h2 className="text-sm font-semibold text-slate-900">Category Demand Comparison</h2>
            <p className="text-xs text-slate-500">Units sold & share across retail categories</p>
          </div>
          {categorySummary.length === 0 ? (
            <p className="py-12 text-center text-sm text-slate-500">No category observations for selected window.</p>
          ) : (
            <>
              <div className="h-52">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={categorySummary} layout="vertical" margin={{ left: 10, right: 10 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis type="number" tick={{ fontSize: 10 }} />
                    <YAxis
                      type="category"
                      dataKey="category"
                      width={102}
                      tick={{ fontSize: 10 }}
                      tickFormatter={(v: string) => v.replace(/_/g, ' ')}
                    />
                    <Tooltip />
                    <Bar dataKey="totalUnits" name="Units Sold" fill="#4f46e5" radius={[0, 4, 4, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
              <div className="mt-4 divide-y divide-slate-100 text-xs">
                {categorySummary.map((cat) => (
                  <div key={cat.category} className="flex items-center justify-between py-2">
                    <span className="font-medium text-slate-800">{cat.category.replace(/_/g, ' ')}</span>
                    <div className="text-right">
                      <span className="font-semibold text-slate-900">{cat.totalUnits.toLocaleString()} units</span>
                      <span className="ml-2 text-slate-500">({cat.sharePct}%)</span>
                    </div>
                  </div>
                ))}
              </div>
            </>
          )}
        </div>
      </div>
    </div>
  );
};

import React, { useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ArrowRight, RefreshCw, Sparkles, AlertCircle } from 'lucide-react';
import {
  ResponsiveContainer,
  ComposedChart,
  LineChart,
  Line,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid,
  Legend,
  ReferenceLine,
} from 'recharts';
import { api, extractErrorMessage } from '../api/client';
import type {
  DemandSeriesResponse,
  Forecast,
  ForecastProvisioningStatus,
  Location,
  ModelInfo,
  Product,
} from '../api/types';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import {
  DemoReadOnlyBadge,
  ErrorBanner,
  LoadingSkeleton,
  PageHeader,
  StatCard,
  StatusBadge,
} from '../components/UiPrimitives';
import { WalkthroughStepper } from '../components/WalkthroughStepper';

interface TimelinePoint {
  date: string;
  historicalActual?: number;
  mlPredicted?: number;
  baselinePredicted?: number;
}

export const ForecastingPage: React.FC = () => {
  const { isAdmin, isDemo } = useAuth();
  const { showSuccess, showError } = useToast();
  const [searchParams] = useSearchParams();

  const [forecasts, setForecasts] = useState<Forecast[]>([]);
  const [selected, setSelected] = useState<Forecast | null>(null);
  const [modelInfo, setModelInfo] = useState<ModelInfo | null>(null);
  const [provisioningStatus, setProvisioningStatus] = useState<ForecastProvisioningStatus | null>(null);
  const [products, setProducts] = useState<Product[]>([]);
  const [locations, setLocations] = useState<Location[]>([]);
  const [historySeries, setHistorySeries] = useState<DemandSeriesResponse['series']>([]);

  const [filterProductId, setFilterProductId] = useState(() => searchParams.get('productId') || '');
  const [filterLocationId, setFilterLocationId] = useState(() => searchParams.get('locationId') || '');
  const [filterSource, setFilterSource] = useState('');
  const [horizonView, setHorizonView] = useState<number>(14);

  const [loading, setLoading] = useState(true);
  const [retryingProvisioning, setRetryingProvisioning] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [productId, setProductId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [horizonDays, setHorizonDays] = useState('14');
  const [generating, setGenerating] = useState(false);

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const [fcRes, infoRes, provRes, prodRes, locRes] = await Promise.all([
        api.get<Forecast[]>('/api/v1/forecasts'),
        api.get<ModelInfo>('/api/v1/forecasts/model-info'),
        api.get<ForecastProvisioningStatus>('/api/v1/forecasts/provisioning-status'),
        api.get<Product[]>('/api/v1/products'),
        api.get<Location[]>('/api/v1/locations'),
      ]);
      const fcList = Array.isArray(fcRes.data) ? fcRes.data : [];
      setForecasts(fcList);
      setModelInfo(infoRes.data && !Array.isArray(infoRes.data) ? infoRes.data : null);
      setProvisioningStatus(
        provRes.data && !Array.isArray(provRes.data) && 'mlForecastCount' in provRes.data
          ? provRes.data
          : null
      );
      setProducts(Array.isArray(prodRes.data) ? prodRes.data : []);
      setLocations(Array.isArray(locRes.data) ? locRes.data : []);

      const qProd = searchParams.get('productId');
      const qLoc = searchParams.get('locationId');
      const matched = fcList.find(
        (f) =>
          (!qProd || f.productId === Number(qProd)) &&
          (!qLoc || f.locationId === Number(qLoc))
      );
      setSelected(matched || fcList[0] || null);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load forecasting intelligence.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const filteredForecasts = useMemo(() => {
    return forecasts.filter((f) => {
      if (filterProductId && f.productId !== Number(filterProductId)) return false;
      if (filterLocationId && f.locationId !== Number(filterLocationId)) return false;
      if (filterSource && f.source !== filterSource) return false;
      return true;
    });
  }, [forecasts, filterProductId, filterLocationId, filterSource]);

  useEffect(() => {
    if (filteredForecasts.length === 0) return;
    if (!selected || !filteredForecasts.some((f) => f.id === selected.id)) {
      setSelected(filteredForecasts[0]);
    }
  }, [filteredForecasts, selected]);

  useEffect(() => {
    if (!selected) {
      setHistorySeries([]);
      return;
    }
    let cancelled = false;
    api
      .get<DemandSeriesResponse>('/api/v1/demand-history/series', {
        params: {
          productId: selected.productId,
          locationId: selected.locationId,
          granularity: 'DAILY',
        },
      })
      .then((res) => {
        if (!cancelled && res.data && Array.isArray(res.data.series)) {
          setHistorySeries(res.data.series.slice(-60));
        }
      })
      .catch(() => {
        if (!cancelled) setHistorySeries([]);
      });
    return () => {
      cancelled = true;
    };
  }, [selected?.id, selected?.productId, selected?.locationId]);

  const handleGenerate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (isDemo) return;
    setGenerating(true);
    try {
      const { data } = await api.post<Forecast>('/api/v1/forecasts/generate', {
        productId: Number(productId),
        locationId: Number(locationId),
        horizonDays: Number(horizonDays),
      });
      showSuccess(`Forecast generated (${data.predictedDailyDemand.toFixed(2)} units/day).`);
      setSelected(data);
      load();
    } catch (err) {
      showError(extractErrorMessage(err, 'Forecast generation failed. Is the ML service running?'));
    } finally {
      setGenerating(false);
    }
  };

  const handleRetryProvisioning = async () => {
    if (isDemo || !isAdmin) return;
    setRetryingProvisioning(true);
    try {
      const { data } = await api.post<{ status: string; succeededSeries: number; failedSeries: number }>(
        '/api/v1/forecasts/provision-demo'
      );
      if (data.status === 'SUCCESS') {
        showSuccess(`Provisioned ${data.succeededSeries} ML forecast series.`);
      } else {
        showError(`Provisioning finished with status ${data.status} (${data.failedSeries} failed).`);
      }
      load();
    } catch (err) {
      showError(extractErrorMessage(err, 'Unable to trigger ML provisioning retry.'));
    } finally {
      setRetryingProvisioning(false);
    }
  };

  const combinedTimeline = useMemo<TimelinePoint[]>(() => {
    if (!selected) return [];
    const recentHist = historySeries.slice(-45);
    const trailing28 = recentHist.slice(-28);
    const ma28 =
      trailing28.length > 0
        ? Number(
            (
              trailing28.reduce((sum, p) => sum + Number(p.unitsSold), 0) /
              trailing28.length
            ).toFixed(2)
          )
        : undefined;

    const points: TimelinePoint[] = recentHist.map((h) => ({
      date: h.date,
      historicalActual: Number(h.unitsSold),
    }));

    const futureSlice = (selected.dailyPredictions || []).slice(0, Math.min(horizonView, selected.horizonDays));
    for (const p of futureSlice) {
      points.push({
        date: p.date,
        mlPredicted: Number(p.predictedDemand),
        baselinePredicted: ma28,
      });
    }
    return points;
  }, [selected, historySeries, horizonView]);

  const forecastOriginDate = useMemo(() => {
    if (!selected?.dailyPredictions?.length) return undefined;
    return selected.dailyPredictions[0].date;
  }, [selected]);

  const visibleHorizonStats = useMemo(() => {
    if (!selected) return null;
    const preds = (selected.dailyPredictions || []).slice(0, horizonView);
    if (preds.length === 0) {
      return {
        days: selected.horizonDays,
        dailyAvg: Number(selected.predictedDailyDemand),
        total: Number(selected.predictedTotalDemand),
      };
    }
    const total = preds.reduce((acc, p) => acc + Number(p.predictedDemand), 0);
    return {
      days: preds.length,
      dailyAvg: total / preds.length,
      total,
    };
  }, [selected, horizonView]);

  if (loading) return <LoadingSkeleton rows={6} />;

  const metrics = modelInfo?.metadata?.test_metrics;
  const actualVsPred = modelInfo?.evaluation?.daily_actual_vs_predicted ?? [];
  const mlUnavailable = modelInfo?.status !== 'READY';

  return (
    <div>
      <WalkthroughStepper />

      <PageHeader
        title="Demand Forecasting Intelligence"
        subtitle="Persisted Walmart M5 HistGradientBoostingRegressor predictions alongside 60-day store demand history and held-out benchmark evaluation."
        actions={
          <div className="flex flex-wrap items-center gap-2">
            {isAdmin && !isDemo && (
              <button
                type="button"
                disabled={retryingProvisioning}
                onClick={handleRetryProvisioning}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-60"
              >
                <RefreshCw className={`h-3.5 w-3.5 ${retryingProvisioning ? 'animate-spin' : ''}`} />
                {retryingProvisioning ? 'Retrying ML Provisioning...' : 'Retry Demo ML Provisioning'}
              </button>
            )}
            <Link
              to={`/replenishment${selected ? `?locationId=${selected.locationId}` : ''}`}
              className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-3.5 py-2 text-sm font-semibold text-white hover:bg-indigo-500"
            >
              View Replenishment Decisions
              <ArrowRight className="h-4 w-4" />
            </Link>
          </div>
        }
      />

      {error && <ErrorBanner message={error} onRetry={load} />}

      {mlUnavailable && (
        <div
          role="status"
          className="mb-5 flex items-start gap-3 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-900"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" />
          <div>
            <div className="font-semibold">
              Live ML Inference Service Status: {modelInfo?.status || 'UNAVAILABLE'}
            </div>
            <p className="mt-0.5 text-amber-800">
              Previously persisted ML predictions remain inspectable below without fabricated fallback values.
              {provisioningStatus?.errorMessage ? ` Latest provisioning note: ${provisioningStatus.errorMessage}` : ''}
            </p>
          </div>
        </div>
      )}

      {/* Model Status & Genuine Evaluation Metrics */}
      <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-6">
        <StatCard
          label="ML Service Status"
          value={modelInfo?.status || 'UNKNOWN'}
          helper={modelInfo?.model_version || modelInfo?.error || 'FastAPI inference service'}
          tone={modelInfo?.status === 'READY' ? 'success' : 'warning'}
        />
        <StatCard
          label="Persisted Forecasts"
          value={provisioningStatus?.mlForecastCount ?? forecasts.filter((f) => f.source === 'ML_SERVICE').length}
          helper={`${provisioningStatus?.baselineForecastCount ?? forecasts.filter((f) => f.source !== 'ML_SERVICE').length} baseline · Provision: ${provisioningStatus?.status ?? 'READY'}`}
          tone="info"
        />
        <StatCard
          label="Test MAE"
          value={typeof metrics?.mae === 'number' ? metrics.mae.toFixed(3) : '—'}
          helper="Held-out 28d units/day"
        />
        <StatCard
          label="Test RMSE"
          value={typeof metrics?.rmse === 'number' ? metrics.rmse.toFixed(3) : '—'}
          helper="Root mean squared error"
        />
        <StatCard
          label="Test WAPE"
          value={typeof metrics?.wape === 'number' ? `${(metrics.wape * 100).toFixed(1)}%` : '—'}
          helper="Weighted absolute % error"
          tone="info"
        />
        <StatCard
          label="Test Bias"
          value={typeof metrics?.bias === 'number' ? `${metrics.bias >= 0 ? '+' : ''}${metrics.bias.toFixed(3)}` : '—'}
          helper="Mean(pred − actual)"
        />
      </div>

      {/* Filters + Generate Forecast Form */}
      <div className="mb-6 grid grid-cols-1 gap-6 lg:grid-cols-2">
        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
          <h2 className="mb-3 text-sm font-semibold text-slate-900">Filter Persisted Forecasts</h2>
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-4">
            <select
              aria-label="Filter forecast product"
              value={filterProductId}
              onChange={(e) => setFilterProductId(e.target.value)}
              className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="">All Products</option>
              {products.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.sku} — {p.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Filter forecast location"
              value={filterLocationId}
              onChange={(e) => setFilterLocationId(e.target.value)}
              className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="">All Locations</option>
              {locations.map((l) => (
                <option key={l.id} value={l.id}>
                  {l.code} — {l.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Filter forecast source"
              value={filterSource}
              onChange={(e) => setFilterSource(e.target.value)}
              className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="">All Sources</option>
              <option value="ML_SERVICE">ML Service</option>
              <option value="STATISTICAL_BASELINE">Statistical Baseline</option>
            </select>
            <div className="flex items-center gap-1 rounded-lg border border-slate-300 bg-slate-50 p-1">
              {[7, 14, 28].map((h) => (
                <button
                  key={h}
                  type="button"
                  onClick={() => setHorizonView(h)}
                  className={`flex-1 rounded-md py-1 text-xs font-semibold ${
                    horizonView === h ? 'bg-indigo-600 text-white' : 'text-slate-600 hover:bg-white'
                  }`}
                >
                  {h}d
                </button>
              ))}
            </div>
          </div>
        </div>

        {/* Generate Forecast Form (Admin/User live workflow; read-only in Demo) */}
        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-sm font-semibold text-slate-900">Run Live Demand Forecast</h2>
            {isDemo && <DemoReadOnlyBadge />}
          </div>
          <form onSubmit={handleGenerate} className="grid grid-cols-1 gap-3 sm:grid-cols-4">
            <select required disabled={isDemo} value={productId} onChange={(e) => setProductId(e.target.value)} className="rounded-lg border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-50 disabled:text-slate-400">
              <option value="">Select product...</option>
              {products.map((p) => <option key={p.id} value={p.id}>{p.sku} — {p.name}</option>)}
            </select>
            <select required disabled={isDemo} value={locationId} onChange={(e) => setLocationId(e.target.value)} className="rounded-lg border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-50 disabled:text-slate-400">
              <option value="">Select location...</option>
              {locations.map((l) => <option key={l.id} value={l.id}>{l.code} — {l.name}</option>)}
            </select>
            <input
              required
              disabled={isDemo}
              type="number"
              min="1"
              max="90"
              value={horizonDays}
              onChange={(e) => setHorizonDays(e.target.value)}
              placeholder="Horizon days"
              className="rounded-lg border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-50 disabled:text-slate-400"
            />
            <button
              type="submit"
              disabled={generating || isDemo}
              title={isDemo ? 'Disabled in recruiter demo mode.' : undefined}
              className="inline-flex items-center justify-center gap-2 rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-60"
            >
              <Sparkles className="h-4 w-4" />
              {generating ? 'Forecasting...' : 'Generate Forecast'}
            </button>
          </form>
        </div>
      </div>

      {/* Hero Chart: Historical Observations vs Future ML Forecast + Statistical Baseline */}
      <div className="mb-6 rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
        <div className="mb-4 flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold text-slate-900">
              {selected
                ? `Historical Actuals vs Predicted Demand: ${selected.sku} @ ${selected.locationCode}`
                : 'Actual vs Predicted Forecast Timeline'}
            </h2>
            <p className="mt-0.5 text-xs text-slate-500">
              {selected
                ? `${selected.productName} · ${selected.locationName} · Generated ${new Date(selected.generatedAt).toLocaleString()}`
                : 'Select a forecast row below to inspect observed demand vs model predictions.'}
            </p>
          </div>
          {selected && visibleHorizonStats && (
            <div className="flex flex-wrap items-center gap-2 text-xs">
              <StatusBadge status={selected.source} />
              <StatusBadge status={selected.modelVersion} />
              <span className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1 font-medium text-slate-700">
                {visibleHorizonStats.days}d Avg: {visibleHorizonStats.dailyAvg.toFixed(2)}/day
              </span>
              <span className="rounded-lg border border-indigo-200 bg-indigo-50 px-2.5 py-1 font-semibold text-indigo-800">
                Horizon Total: {visibleHorizonStats.total.toFixed(1)} units
              </span>
            </div>
          )}
        </div>

        {combinedTimeline.length === 0 ? (
          <p className="py-12 text-center text-sm text-slate-500">
            Select or generate a forecast to inspect historical observations and predicted demand.
          </p>
        ) : (
          <div className="h-80">
            <ResponsiveContainer width="100%" height="100%">
              <ComposedChart data={combinedTimeline}>
                <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                <XAxis dataKey="date" tick={{ fontSize: 10 }} minTickGap={16} />
                <YAxis tick={{ fontSize: 11 }} />
                <Tooltip />
                <Legend />
                {forecastOriginDate && (
                  <ReferenceLine
                    x={forecastOriginDate}
                    stroke="#94a3b8"
                    strokeDasharray="3 3"
                    label={{ value: 'Forecast Start', position: 'insideTopRight', fontSize: 10, fill: '#64748b' }}
                  />
                )}
                <Line
                  type="monotone"
                  dataKey="historicalActual"
                  name="Historical Observations (Units)"
                  stroke="#0f172a"
                  strokeWidth={2}
                  dot={false}
                  connectNulls={false}
                />
                <Line
                  type="monotone"
                  dataKey="mlPredicted"
                  name={
                    selected?.source === 'STATISTICAL_BASELINE'
                      ? 'Baseline Forecast (Units)'
                      : 'ML Predicted Demand (Units)'
                  }
                  stroke="#4f46e5"
                  strokeWidth={2.5}
                  dot={{ r: 2 }}
                  connectNulls={false}
                />
                <Line
                  type="monotone"
                  dataKey="baselinePredicted"
                  name="28-Day MA Reference"
                  stroke="#94a3b8"
                  strokeDasharray="5 5"
                  strokeWidth={1.75}
                  dot={false}
                  connectNulls={false}
                />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        )}
      </div>

      {/* Model Benchmark + Persisted Forecast Table */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-5">
        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs lg:col-span-2">
          <h2 className="mb-1 text-sm font-semibold text-slate-900">
            M5 Held-Out Test Evaluation (28 Days)
          </h2>
          <p className="mb-3 text-xs text-slate-500">
            Out-of-sample benchmark curve from the trained scikit-learn HGBR artifact
          </p>
          {actualVsPred.length === 0 ? (
            <p className="py-12 text-center text-sm text-slate-500">
              Start the Python ML service to display held-out model evaluation curves.
            </p>
          ) : (
            <div className="h-64">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={actualVsPred}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="date" tick={{ fontSize: 10 }} />
                  <YAxis tick={{ fontSize: 11 }} />
                  <Tooltip />
                  <Legend />
                  <Line type="monotone" dataKey="actual" name="Actual Sales" stroke="#0f172a" strokeWidth={2} dot={false} />
                  <Line type="monotone" dataKey="predicted" name="Model Predicted" stroke="#4f46e5" strokeWidth={2} strokeDasharray="5 5" dot={false} />
                </LineChart>
              </ResponsiveContainer>
            </div>
          )}
        </div>

        <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-xs lg:col-span-3">
          <div className="flex items-center justify-between border-b border-slate-200 px-5 py-3">
            <h2 className="text-sm font-semibold text-slate-900">
              Persisted Forecast History ({filteredForecasts.length})
            </h2>
            <span className="text-xs text-slate-500">Click any row to inspect timeline</span>
          </div>
          <div className="max-h-80 overflow-y-auto">
            <table className="w-full text-left text-sm">
              <thead className="sticky top-0 border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500">
                <tr>
                  <th className="px-4 py-3">SKU</th>
                  <th className="px-4 py-3">Location</th>
                  <th className="px-4 py-3 text-right">Horizon</th>
                  <th className="px-4 py-3 text-right">Avg Daily</th>
                  <th className="px-4 py-3 text-right">Total</th>
                  <th className="px-4 py-3">Source / Model</th>
                  <th className="px-4 py-3">Generated</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {filteredForecasts.map((f) => (
                  <tr
                    key={f.id}
                    onClick={() => setSelected(f)}
                    className={`cursor-pointer hover:bg-indigo-50/40 ${selected?.id === f.id ? 'bg-indigo-50/70' : ''}`}
                  >
                    <td className="px-4 py-2.5 font-mono text-xs font-semibold text-slate-900">{f.sku}</td>
                    <td className="px-4 py-2.5 text-slate-600">{f.locationCode}</td>
                    <td className="px-4 py-2.5 text-right">{f.horizonDays}d</td>
                    <td className="px-4 py-2.5 text-right font-semibold text-indigo-700">{Number(f.predictedDailyDemand).toFixed(2)}</td>
                    <td className="px-4 py-2.5 text-right">{Number(f.predictedTotalDemand).toFixed(1)}</td>
                    <td className="px-4 py-2.5">
                      <div className="flex flex-col gap-1">
                        <StatusBadge status={f.source} />
                        <span className="font-mono text-[10px] text-slate-500">{f.modelVersion}</span>
                      </div>
                    </td>
                    <td className="px-4 py-2.5 text-xs text-slate-500">{new Date(f.generatedAt).toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
};

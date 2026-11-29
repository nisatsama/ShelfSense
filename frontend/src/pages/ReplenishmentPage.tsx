import React, { useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { AlertTriangle, CheckCircle2, Info, PackagePlus, RefreshCw, Search } from 'lucide-react';
import { api, extractErrorMessage } from '../api/client';
import type { Location, ReplenishmentRecommendation, Supplier } from '../api/types';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import {
  DemoReadOnlyBadge,
  EmptyState,
  ErrorBanner,
  LoadingSkeleton,
  Modal,
  PageHeader,
  StatCard,
  StatusBadge,
} from '../components/UiPrimitives';
import { WalkthroughStepper } from '../components/WalkthroughStepper';

export const ReplenishmentPage: React.FC = () => {
  const { isAdmin, isDemo } = useAuth();
  const { showSuccess, showError } = useToast();
  const [searchParams] = useSearchParams();

  const [items, setItems] = useState<ReplenishmentRecommendation[]>([]);
  const [suppliers, setSuppliers] = useState<Supplier[]>([]);
  const [locations, setLocations] = useState<Location[]>([]);
  const [selected, setSelected] = useState<ReplenishmentRecommendation | null>(null);

  const [statusFilter, setStatusFilter] = useState(() => searchParams.get('status') ?? 'PENDING');
  const [priorityFilter, setPriorityFilter] = useState('');
  const [locationFilter, setLocationFilter] = useState(() => searchParams.get('locationId') ?? '');
  const [searchQuery, setSearchQuery] = useState('');

  const [loading, setLoading] = useState(true);
  const [running, setRunning] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [approveTarget, setApproveTarget] = useState<ReplenishmentRecommendation | null>(null);
  const [supplierId, setSupplierId] = useState('');
  const [notes, setNotes] = useState('');

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const [repRes, supRes, locRes] = await Promise.all([
        api.get<ReplenishmentRecommendation[]>('/api/v1/replenishment', {
          params: statusFilter ? { status: statusFilter } : {},
        }),
        api.get<Supplier[]>('/api/v1/suppliers'),
        api.get<Location[]>('/api/v1/locations'),
      ]);
      const list = Array.isArray(repRes.data) ? repRes.data : [];
      setItems(list);
      setSuppliers(Array.isArray(supRes.data) ? supRes.data : []);
      setLocations(Array.isArray(locRes.data) ? locRes.data : []);
      setSelected((prev) => (prev && list.find((i) => i.id === prev.id)) || list[0] || null);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load replenishment recommendations.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, [statusFilter]);

  const filteredItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return items.filter((r) => {
      if (priorityFilter && r.priority !== priorityFilter) return false;
      if (locationFilter && r.locationId !== Number(locationFilter)) return false;
      if (
        q &&
        !r.sku.toLowerCase().includes(q) &&
        !r.productName.toLowerCase().includes(q) &&
        !(r.preferredSupplierName || '').toLowerCase().includes(q)
      ) {
        return false;
      }
      return true;
    });
  }, [items, priorityFilter, locationFilter, searchQuery]);

  const metrics = useMemo(() => {
    const criticalOrHigh = filteredItems.filter(
      (r) => r.priority === 'CRITICAL' || r.priority === 'HIGH'
    ).length;
    const totalSuggestedUnits = filteredItems.reduce((acc, r) => acc + r.recommendedQuantity, 0);
    const linkedOrders = filteredItems.filter((r) => Boolean(r.purchaseOrderId)).length;
    return {
      count: filteredItems.length,
      criticalOrHigh,
      totalSuggestedUnits,
      linkedOrders,
    };
  }, [filteredItems]);

  const handleGenerate = async () => {
    setRunning(true);
    try {
      const { data } = await api.post<ReplenishmentRecommendation[]>('/api/v1/replenishment/generate', {});
      showSuccess(`Evaluated inventory: ${data.length} active replenishment recommendations.`);
      load();
    } catch (err) {
      showError(extractErrorMessage(err, 'Failed to generate replenishment recommendations.'));
    } finally {
      setRunning(false);
    }
  };

  const handleApprove = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!approveTarget) return;
    try {
      await api.put(`/api/v1/replenishment/${approveTarget.id}/approve`, {
        supplierId: supplierId ? Number(supplierId) : null,
        notes: notes.trim() || null,
      });
      showSuccess(supplierId ? 'Recommendation approved and Purchase Order created.' : 'Recommendation approved.');
      setApproveTarget(null);
      setSupplierId('');
      setNotes('');
      load();
    } catch (err) {
      showError(extractErrorMessage(err, 'Approval failed.'));
    }
  };

  const handleDismiss = async (id: number) => {
    try {
      await api.put(`/api/v1/replenishment/${id}/dismiss`, { notes: 'Dismissed via dashboard' });
      showSuccess('Recommendation dismissed.');
      load();
    } catch (err) {
      showError(extractErrorMessage(err, 'Dismiss failed.'));
    }
  };

  return (
    <div>
      <WalkthroughStepper />

      <PageHeader
        title="Replenishment Engine"
        subtitle="Forecast-driven reorder points, safety stock buffers, incoming PO & transfer offsets, and preferred supplier recommendations."
        actions={
          isAdmin ? (
            <button
              type="button"
              disabled={running}
              onClick={handleGenerate}
              className="inline-flex items-center gap-2 rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500 disabled:opacity-60"
            >
              <RefreshCw className={`h-4 w-4 ${running ? 'animate-spin' : ''}`} />
              {running ? 'Calculating...' : 'Run Replenishment'}
            </button>
          ) : isDemo ? (
            <DemoReadOnlyBadge />
          ) : undefined
        }
      />

      {/* How Forecast Drives Replenishment */}
      <div className="mb-6 rounded-xl border border-indigo-200 bg-indigo-50/60 px-4 py-3 text-xs text-indigo-950">
        <div className="flex items-start gap-2.5">
          <Info className="mt-0.5 h-4 w-4 shrink-0 text-indigo-600" />
          <div>
            <span className="font-semibold">Decision Logic:</span>{' '}
            <code className="rounded bg-white/80 px-1.5 py-0.5 font-mono text-[11px]">
              Effective Stock = Available + Incoming PO + Incoming Transfer
            </code>{' '}
            vs{' '}
            <code className="rounded bg-white/80 px-1.5 py-0.5 font-mono text-[11px]">
              Reorder Threshold = ceil(ML Daily Demand × Lead Time) + Safety Stock
            </code>
            . Purchase orders are created only when an authorized operator approves and links a supplier.
          </div>
        </div>
      </div>

      {/* Summary KPIs */}
      <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard
          label="Matching Recommendations"
          value={metrics.count}
          helper={statusFilter ? `Filtered by ${statusFilter}` : 'All recommendation states'}
          icon={<RefreshCw className="h-5 w-5" />}
          tone="info"
        />
        <StatCard
          label="Critical & High Urgency"
          value={metrics.criticalOrHigh}
          helper="At or below safety stock / half-ROP"
          icon={<AlertTriangle className="h-5 w-5" />}
          tone={metrics.criticalOrHigh > 0 ? 'danger' : 'default'}
        />
        <StatCard
          label="Total Suggested Order Qty"
          value={`${metrics.totalSuggestedUnits.toLocaleString()} units`}
          helper="Recommended replenishment quantity"
          icon={<PackagePlus className="h-5 w-5" />}
        />
        <StatCard
          label="Linked Purchase Orders"
          value={metrics.linkedOrders}
          helper="Recommendations with real persisted POs"
          icon={<CheckCircle2 className="h-5 w-5" />}
          tone="success"
        />
      </div>

      {/* Filters */}
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-3.5 shadow-xs">
        <div className="flex flex-wrap gap-1.5">
          {['PENDING', 'APPROVED', 'ORDERED', 'DISMISSED', ''].map((st) => (
            <button
              key={st || 'ALL'}
              type="button"
              onClick={() => setStatusFilter(st)}
              className={`rounded-lg border px-3 py-1.5 text-xs font-semibold ${
                statusFilter === st ? 'border-indigo-600 bg-indigo-600 text-white' : 'border-slate-300 bg-white text-slate-700'
              }`}
            >
              {st || 'ALL'}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <Search className="pointer-events-none absolute left-2.5 top-2.5 h-3.5 w-3.5 text-slate-400" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Filter SKU, product, supplier..."
              className="rounded-lg border border-slate-300 py-1.5 pl-8 pr-3 text-xs text-slate-800"
            />
          </div>
          <select
            aria-label="Filter priority"
            value={priorityFilter}
            onChange={(e) => setPriorityFilter(e.target.value)}
            className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-700"
          >
            <option value="">All Priorities</option>
            <option value="CRITICAL">CRITICAL</option>
            <option value="HIGH">HIGH</option>
            <option value="MEDIUM">MEDIUM</option>
            <option value="LOW">LOW</option>
          </select>
          <select
            aria-label="Filter location"
            value={locationFilter}
            onChange={(e) => setLocationFilter(e.target.value)}
            className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs text-slate-700"
          >
            <option value="">All Locations</option>
            {locations.map((l) => (
              <option key={l.id} value={l.id}>
                {l.code} — {l.name}
              </option>
            ))}
          </select>
        </div>
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}
      {loading ? (
        <LoadingSkeleton />
      ) : filteredItems.length === 0 ? (
        <EmptyState title="No recommendations" description="Adjust filters or run the replenishment engine to evaluate stock thresholds." />
      ) : (
        <div className="space-y-6">
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-xs">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-[11px] uppercase text-slate-500">
                <tr>
                  <th className="px-4 py-3">Product &amp; SKU</th>
                  <th className="px-3 py-3">Location</th>
                  <th className="px-3 py-3 text-right">On-Hand / Res / Avail</th>
                  <th className="px-3 py-3 text-right">In PO</th>
                  <th className="px-3 py-3 text-right">In Trf</th>
                  <th className="px-3 py-3 text-right">Predicted Demand</th>
                  <th className="px-3 py-3 text-right">Reorder Threshold</th>
                  <th className="px-3 py-3 text-right">Suggested Qty</th>
                  <th className="px-3 py-3">Preferred Supplier</th>
                  <th className="px-3 py-3">Status</th>
                  {isAdmin && <th className="px-3 py-3 text-right">Actions</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {filteredItems.map((r) => {
                  const poQty = r.incomingPoQuantity ?? r.incomingStock ?? 0;
                  const trfQty = r.incomingTransferQuantity ?? 0;
                  return (
                    <tr
                      key={r.id}
                      onClick={() => setSelected(r)}
                      className={`cursor-pointer hover:bg-indigo-50/40 ${selected?.id === r.id ? 'bg-indigo-50/60' : ''}`}
                    >
                      <td className="px-4 py-3">
                        <div className="font-mono text-xs font-semibold text-slate-900">{r.sku}</div>
                        <div className="max-w-[180px] truncate text-xs text-slate-500">{r.productName}</div>
                      </td>
                      <td className="px-3 py-3">
                        <div className="text-xs font-medium text-slate-800">{r.locationCode}</div>
                        <div className="max-w-[140px] truncate text-[11px] text-slate-500">{r.locationName}</div>
                      </td>
                      <td className="px-3 py-3 text-right text-xs">
                        <span className="text-slate-600">{r.currentOnHand}</span>
                        <span className="text-slate-400"> / {r.reservedStock} / </span>
                        <span className={`font-semibold ${r.availableStock <= 5 ? 'text-rose-600' : 'text-slate-900'}`}>
                          {r.availableStock}
                        </span>
                      </td>
                      <td className="px-3 py-3 text-right text-xs text-slate-700">{poQty}</td>
                      <td className="px-3 py-3 text-right text-xs text-slate-700">{trfQty}</td>
                      <td className="px-3 py-3 text-right text-xs">
                        <div className="font-medium text-slate-900">{Number(r.avgDailyDemand).toFixed(2)}/d</div>
                        {r.forecastId && (
                          <Link
                            to={`/forecasting?productId=${r.productId}&locationId=${r.locationId}`}
                            onClick={(e) => e.stopPropagation()}
                            className="text-[11px] text-indigo-600 hover:underline"
                          >
                            {r.forecastModelVersion || 'Inspect forecast'}
                          </Link>
                        )}
                      </td>
                      <td className="px-3 py-3 text-right text-xs">
                        <div className="font-semibold text-slate-900">{r.reorderPoint}</div>
                        <div className="text-[11px] text-slate-500">Safety {r.safetyStock}</div>
                      </td>
                      <td className="px-3 py-3 text-right font-bold text-indigo-700">{r.recommendedQuantity}</td>
                      <td className="px-3 py-3 text-xs">
                        {r.preferredSupplierName ? (
                          <div>
                            <div className="font-medium text-slate-800">{r.preferredSupplierName}</div>
                            <div className="text-[11px] text-slate-500">{r.preferredSupplierLeadTimeDays ?? r.leadTimeDays}d lead</div>
                          </div>
                        ) : (
                          <span className="text-slate-400">—</span>
                        )}
                      </td>
                      <td className="px-3 py-3">
                        <div className="flex flex-col gap-1">
                          <div className="flex items-center gap-1">
                            <StatusBadge status={r.priority} />
                            <StatusBadge status={r.status} />
                          </div>
                          {r.purchaseOrderId && (
                            <span className="font-mono text-[11px] text-indigo-700">
                              PO: {r.purchaseOrderNumber || `#${r.purchaseOrderId}`}
                            </span>
                          )}
                        </div>
                      </td>
                      {isAdmin && (
                        <td className="px-3 py-3 text-right" onClick={(e) => e.stopPropagation()}>
                          {r.status === 'PENDING' && (
                            <div className="inline-flex gap-1.5">
                              <button
                                type="button"
                                onClick={() => setApproveTarget(r)}
                                className="rounded bg-emerald-600 px-2.5 py-1 text-xs font-semibold text-white"
                              >
                                Approve
                              </button>
                              <button
                                type="button"
                                onClick={() => handleDismiss(r.id)}
                                className="rounded border border-slate-300 px-2.5 py-1 text-xs"
                              >
                                Dismiss
                              </button>
                            </div>
                          )}
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {/* Selected Recommendation Decision Trace */}
          {selected && (
            <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h3 className="text-sm font-semibold text-slate-900">
                    Replenishment Decision Breakdown: {selected.sku} @ {selected.locationCode}
                  </h3>
                  <p className="text-xs text-slate-500">{selected.notes || 'Forecast-backed threshold evaluation'}</p>
                </div>
                <Link
                  to={`/forecasting?productId=${selected.productId}&locationId=${selected.locationId}`}
                  className="text-xs font-semibold text-indigo-600 hover:underline"
                >
                  Open SKU ML Forecast →
                </Link>
              </div>
              <div className="grid grid-cols-2 gap-3 text-xs sm:grid-cols-4 lg:grid-cols-6">
                <div className="rounded-lg bg-slate-50 p-3">
                  <div className="text-slate-500">Available Stock</div>
                  <div className="mt-1 text-base font-bold text-slate-900">{selected.availableStock}</div>
                  <div className="text-[11px] text-slate-500">
                    {selected.currentOnHand} on-hand − {selected.reservedStock} res
                  </div>
                </div>
                <div className="rounded-lg bg-slate-50 p-3">
                  <div className="text-slate-500">Incoming Supply</div>
                  <div className="mt-1 text-base font-bold text-slate-900">{selected.incomingStock}</div>
                  <div className="text-[11px] text-slate-500">
                    PO: {selected.incomingPoQuantity ?? selected.incomingStock} · Trf: {selected.incomingTransferQuantity ?? 0}
                  </div>
                </div>
                <div className="rounded-lg bg-slate-50 p-3">
                  <div className="text-slate-500">ML Daily Demand</div>
                  <div className="mt-1 text-base font-bold text-indigo-700">
                    {Number(selected.avgDailyDemand).toFixed(2)}/d
                  </div>
                  <div className="text-[11px] text-slate-500">
                    {selected.forecastHorizonDays ? `${selected.forecastHorizonDays}d horizon` : 'Demand signal'}
                  </div>
                </div>
                <div className="rounded-lg bg-slate-50 p-3">
                  <div className="text-slate-500">Reorder Point (ROP)</div>
                  <div className="mt-1 text-base font-bold text-slate-900">{selected.reorderPoint}</div>
                  <div className="text-[11px] text-slate-500">
                    {selected.leadTimeDays}d lead + {selected.safetyStock} safety
                  </div>
                </div>
                <div className="rounded-lg bg-slate-50 p-3">
                  <div className="text-slate-500">Target Stock</div>
                  <div className="mt-1 text-base font-bold text-slate-900">{selected.targetStock}</div>
                  <div className="text-[11px] text-slate-500">Lead + 14d coverage</div>
                </div>
                <div className="rounded-lg bg-indigo-50 p-3">
                  <div className="text-indigo-700">Suggested Order</div>
                  <div className="mt-1 text-base font-bold text-indigo-900">{selected.recommendedQuantity} units</div>
                  <div className="text-[11px] text-indigo-700">
                    {selected.preferredSupplierName || 'Assign supplier on approval'}
                  </div>
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      <Modal open={!!approveTarget} title="Approve Replenishment Recommendation" onClose={() => setApproveTarget(null)}>
        <form onSubmit={handleApprove} className="space-y-4">
          <div className="rounded-lg bg-slate-50 p-3 text-xs text-slate-600">
            SKU <strong>{approveTarget?.sku}</strong> at <strong>{approveTarget?.locationCode}</strong> · Recommended order: <strong>{approveTarget?.recommendedQuantity}</strong> units
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-700">Auto-Create Purchase Order with Supplier (Optional)</label>
            <select value={supplierId} onChange={(e) => setSupplierId(e.target.value)} className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm">
              <option value="">Approve only (no auto-PO)</option>
              {suppliers.map((s) => <option key={s.id} value={s.id}>{s.code} — {s.name} ({s.leadTimeDays}d lead)</option>)}
            </select>
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-700">Review Notes</label>
            <input value={notes} onChange={(e) => setNotes(e.target.value)} className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setApproveTarget(null)} className="rounded-lg border px-4 py-2 text-sm">Cancel</button>
            <button type="submit" className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white">Confirm Approval</button>
          </div>
        </form>
      </Modal>
    </div>
  );
};

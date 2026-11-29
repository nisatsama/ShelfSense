import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import { AUTH_MODE_KEY, DEMO_TOKEN_KEY, api } from '../api/client';
import { DashboardPage } from '../pages/DashboardPage';
import { HistoricalDemandPage } from '../pages/HistoricalDemandPage';
import { ForecastingPage } from '../pages/ForecastingPage';
import { ReplenishmentPage } from '../pages/ReplenishmentPage';

function wrapDemo(ui: React.ReactElement, initialEntries = ['/']) {
  localStorage.setItem(DEMO_TOKEN_KEY, 'demo-jwt');
  localStorage.setItem(AUTH_MODE_KEY, 'demo');
  return (
    <AuthProvider>
      <ToastProvider>
        <MemoryRouter initialEntries={initialEntries}>{ui}</MemoryRouter>
      </ToastProvider>
    </AuthProvider>
  );
}

describe('Phase 2 Enterprise 4-Stage Recruiter Walkthrough', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('renders Executive Dashboard KPIs, inventory valuation, forecast coverage, and analytics cards', async () => {
    vi.spyOn(api, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/auth/me') {
        return { data: { id: 99, loginIdentifier: 'demo@shelfsense.local', role: 'USER', enabled: true, demo: true } } as never;
      }
      if (url === '/api/v1/dashboard/summary') {
        return {
          data: {
            totalProducts: 120,
            totalLocations: 7,
            totalInventoryUnits: 42500,
            totalReservedUnits: 120,
            totalAvailableUnits: 42380,
            totalInventoryValue: 389420.5,
            lowStockItems: 34,
            criticalStockItems: 12,
            outOfStockItems: 6,
            activeReservations: 14,
            pendingTransfers: 15,
            pendingPurchaseOrders: 18,
            pendingReplenishments: 26,
            totalForecasts: 68,
            forecastedSeriesCount: 60,
            forecastCoveragePct: 26.8,
          },
        } as never;
      }
      if (url === '/api/v1/dashboard/analytics') {
        return {
          data: {
            inventoryByCategory: [
              { category: 'GROCERY', productCount: 20, totalUnits: 9000, availableUnits: 8950, inventoryValue: 55000 },
              { category: 'ELECTRONICS', productCount: 20, totalUnits: 4500, availableUnits: 4480, inventoryValue: 110000 },
            ],
            stockHealthDistribution: [
              { status: 'HEALTHY', label: 'Healthy', count: 470 },
              { status: 'LOW_STOCK', label: 'Low Stock', count: 22 },
              { status: 'CRITICAL', label: 'Critical', count: 12 },
              { status: 'OUT_OF_STOCK', label: 'Out of Stock', count: 6 },
            ],
            inventoryByLocation: [
              { locationId: 1, locationCode: 'WH_WEST_01', locationName: 'West Warehouse', locationType: 'WAREHOUSE', totalUnits: 25000, availableUnits: 25000, reservedUnits: 0, inventoryValue: 200000 },
            ],
            recentDemandTrends: [{ date: '2026-11-28', unitsSold: 610, revenue: 5400 }],
            forecastByCategory: [
              { category: 'GROCERY', forecastCount: 12, mlForecastCount: 10, baselineForecastCount: 2, avgDailyDemand: 4.9, totalPredictedDemand: 1646.4 },
            ],
            mlForecastCount: 60,
            baselineForecastCount: 8,
            latestMlModelVersion: 'shelfsense-m5-hgbr-1.0.0',
            replenishmentByStatus: [{ name: 'PENDING', count: 26 }],
            replenishmentByPriority: [{ name: 'CRITICAL', count: 10 }],
          },
        } as never;
      }
      return { data: [] } as never;
    });

    render(wrapDemo(<DashboardPage />));

    await waitFor(() => {
      expect(screen.getByText('Operations Overview')).toBeInTheDocument();
      expect(screen.getByText('120')).toBeInTheDocument();
      expect(screen.getByText('26.8%')).toBeInTheDocument();
      expect(screen.getByText('Inventory Valuation by Category')).toBeInTheDocument();
      expect(screen.getByText('Stock Health Distribution')).toBeInTheDocument();
      expect(screen.getByText('ML Forecast Overview by Category')).toBeInTheDocument();
    });
  });

  it('renders Historical Demand explorer with product/location/granularity filters and category breakdown', async () => {
    const getSpy = vi.spyOn(api, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/auth/me') {
        return { data: { id: 99, loginIdentifier: 'demo@shelfsense.local', role: 'USER', enabled: true, demo: true } } as never;
      }
      if (url === '/api/v1/products') {
        return {
          data: [
            { id: 1, sku: 'FOODS_3_090', name: 'Organic Rolled Oats 1kg', category: 'GROCERY', unitPrice: 4.5, active: true },
          ],
        } as never;
      }
      if (url === '/api/v1/locations') {
        return {
          data: [{ id: 4, code: 'CA_1', name: 'San Francisco Flagship Store', type: 'STORE' }],
        } as never;
      }
      if (url === '/api/v1/demand-history/coverage') {
        return {
          data: {
            earliestDate: '2026-05-03',
            latestDate: '2026-11-28',
            totalObservations: 29400,
            distinctProducts: 72,
            distinctLocations: 4,
            totalSeries: 140,
            availableSeries: [{ productId: 1, locationId: 4 }],
          },
        } as never;
      }
      if (url === '/api/v1/demand-history/series') {
        return {
          data: {
            granularity: 'DAILY',
            fromDate: '2026-09-01',
            toDate: '2026-11-28',
            totalUnits: 1450,
            totalRevenue: 12450.5,
            avgDailyUnits: 16.11,
            observationDays: 90,
            series: [
              { date: '2026-11-27', unitsSold: 18, revenue: 81.0, movingAverage7: 16.5 },
              { date: '2026-11-28', unitsSold: 21, revenue: 94.5, movingAverage7: 17.2 },
            ],
          },
        } as never;
      }
      if (url === '/api/v1/demand-history/category-summary') {
        return {
          data: [{ category: 'GROCERY', totalUnits: 1450, totalRevenue: 12450.5, seriesCount: 35, sharePct: 100.0 }],
        } as never;
      }
      return { data: [] } as never;
    });

    render(wrapDemo(<HistoricalDemandPage />));

    await waitFor(() => {
      expect(screen.getByText('Historical Demand Intelligence')).toBeInTheDocument();
      expect(screen.getByText('1,450')).toBeInTheDocument();
      expect(screen.getByText('29,400 pts')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Weekly' }));
    await waitFor(() => {
      expect(getSpy).toHaveBeenCalledWith(
        '/api/v1/demand-history/series',
        expect.objectContaining({ params: expect.objectContaining({ granularity: 'WEEKLY' }) })
      );
    });
  });

  it('displays ML unavailable status cleanly while preserving persisted forecasts and horizon filtering', async () => {
    vi.spyOn(api, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/auth/me') {
        return { data: { id: 99, loginIdentifier: 'demo@shelfsense.local', role: 'USER', enabled: true, demo: true } } as never;
      }
      if (url === '/api/v1/forecasts') {
        return {
          data: [
            {
              id: 50,
              productId: 1,
              sku: 'FOODS_3_090',
              productName: 'Organic Rolled Oats 1kg',
              locationId: 4,
              locationCode: 'CA_1',
              locationName: 'San Francisco Flagship Store',
              horizonDays: 28,
              predictedDailyDemand: 6.8,
              predictedTotalDemand: 190.4,
              modelVersion: 'shelfsense-m5-hgbr-1.0.0',
              source: 'ML_SERVICE',
              dailyPredictions: [
                { dayOffset: 1, date: '2026-11-29', predictedDemand: 6.5 },
                { dayOffset: 2, date: '2026-11-30', predictedDemand: 7.1 },
              ],
              generatedAt: '2026-11-28T12:00:00Z',
            },
          ],
        } as never;
      }
      if (url === '/api/v1/forecasts/model-info') {
        return { data: { status: 'UNAVAILABLE', error: 'ML forecasting service is unreachable.' } } as never;
      }
      if (url === '/api/v1/forecasts/provisioning-status') {
        return {
          data: {
            status: 'UNAVAILABLE',
            mlForecastCount: 60,
            baselineForecastCount: 8,
            totalForecastCount: 68,
            requestedSeries: 60,
            succeededSeries: 0,
            failedSeries: 60,
            errorMessage: 'Connection refused',
          },
        } as never;
      }
      if (url === '/api/v1/products') {
        return { data: [{ id: 1, sku: 'FOODS_3_090', name: 'Organic Rolled Oats 1kg', category: 'GROCERY', unitPrice: 4.5, active: true }] } as never;
      }
      if (url === '/api/v1/locations') {
        return { data: [{ id: 4, code: 'CA_1', name: 'San Francisco Flagship Store', type: 'STORE' }] } as never;
      }
      return { data: { series: [] } } as never;
    });

    render(wrapDemo(<ForecastingPage />));

    await waitFor(() => {
      expect(screen.getByText(/Live ML Inference Service Status: UNAVAILABLE/i)).toBeInTheDocument();
      expect(screen.getByText(/Historical Actuals vs Predicted Demand: FOODS_3_090 @ CA_1/i)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Generate Forecast/i })).toBeDisabled();
    });
  });

  it('clears stale forecast chart when filters produce zero matches and shows honest recursive vs baseline metrics', async () => {
    vi.spyOn(api, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/auth/me') {
        return { data: { id: 99, loginIdentifier: 'demo@shelfsense.local', role: 'USER', enabled: true, demo: true } } as never;
      }
      if (url === '/api/v1/forecasts') {
        return {
          data: [
            {
              id: 50,
              productId: 1,
              sku: 'FOODS_3_090',
              productName: 'Organic Rolled Oats 1kg',
              locationId: 4,
              locationCode: 'CA_1',
              locationName: 'San Francisco Flagship Store',
              horizonDays: 28,
              predictedDailyDemand: 6.8,
              predictedTotalDemand: 190.4,
              modelVersion: 'shelfsense-m5-hgbr-1.0.0',
              source: 'ML_SERVICE',
              dailyPredictions: [
                { dayOffset: 1, date: '2026-11-29', predictedDemand: 6.5 },
              ],
              generatedAt: '2026-11-28T12:00:00Z',
            },
          ],
        } as never;
      }
      if (url === '/api/v1/forecasts/model-info') {
        return {
          data: {
            status: 'READY',
            model_version: 'shelfsense-m5-hgbr-1.0.0',
            metadata: {
              selected_model: 'hist_gradient_boosting',
              dataset: 'Walmart M5',
              target_variable: 'daily_unit_sales',
              forecast_horizon_days: 28,
              trained_at: '2026-11-18T16:44:22Z',
              test_metrics: { mae: 0.8561, rmse: 1.6315, wape: 0.7882, bias: 0.0281 },
              test_baselines: {
                baseline_ma28: { mae: 0.8573, rmse: 1.6597, wape: 0.7893, bias: -0.0019 },
                baseline_ma7: { mae: 0.8695, rmse: 1.7134, wape: 0.8005, bias: 0.0037 },
                baseline_seasonal_naive7: { mae: 1.021, rmse: 2.2177, wape: 0.9399, bias: -0.0021 },
              },
            },
            evaluation: {
              evaluation_protocol: 'Recursive multi-step autoregressive rollout matching production inference',
              one_step_ahead_teacher_forced_reference: { mae: 0.8561, rmse: 1.6315, wape: 0.7882, bias: 0.0281 },
              horizon_14_day: {
                recursive_hgbr: { mae: 0.9228, rmse: 1.7151, wape: 0.8212, bias: 0.1008 },
                baseline_ma28: { mae: 0.8753, rmse: 1.6947, wape: 0.7789, bias: -0.0486 },
                baseline_ma7: { mae: 0.9476, rmse: 1.9998, wape: 0.8432, bias: -0.0686 },
                baseline_seasonal_naive7: { mae: 1.071, rmse: 2.3862, wape: 0.953, bias: -0.0686 },
              },
              horizon_28_day: {
                recursive_hgbr: { mae: 0.93, rmse: 1.7515, wape: 0.8562, bias: 0.1004 },
                baseline_ma28: { mae: 0.8768, rmse: 1.6988, wape: 0.8073, bias: -0.011 },
                baseline_ma7: { mae: 0.9428, rmse: 1.9622, wape: 0.868, bias: -0.031 },
                baseline_seasonal_naive7: { mae: 1.0969, rmse: 2.4054, wape: 1.0099, bias: -0.031 },
              },
              compounding_error_analysis: {
                one_step_wape: 0.7882,
                recursive_14d_wape: 0.8212,
                recursive_28d_wape: 0.8562,
                insight: 'MA28 leads on 14d/28d aggregate volume while HGBR captures weekday dynamics.',
              },
              daily_actual_vs_predicted: [
                { day_offset: 1, actual: 281, predicted: 283.6 },
                { day_offset: 7, actual: 463, predicted: 457.21 },
                { day_offset: 14, actual: 378, predicted: 424.09 },
                { day_offset: 28, actual: 379, predicted: 391.89 },
              ],
            },
          },
        } as never;
      }
      if (url === '/api/v1/forecasts/provisioning-status') {
        return {
          data: { status: 'SUCCESS', mlForecastCount: 60, baselineForecastCount: 8, totalForecastCount: 68, requestedSeries: 60, succeededSeries: 60, failedSeries: 0 },
        } as never;
      }
      if (url === '/api/v1/products') {
        return { data: [{ id: 1, sku: 'FOODS_3_090', name: 'Organic Rolled Oats 1kg', category: 'GROCERY', unitPrice: 4.5, active: true }] } as never;
      }
      if (url === '/api/v1/locations') {
        return { data: [{ id: 4, code: 'CA_1', name: 'San Francisco Flagship Store', type: 'STORE' }] } as never;
      }
      return { data: { series: [] } } as never;
    });

    render(wrapDemo(<ForecastingPage />, ['/forecasting?productId=999&locationId=4']));

    await waitFor(() => {
      expect(screen.getByText('1-Step WAPE (Teacher-Forced)')).toBeInTheDocument();
      expect(screen.getByText('78.8%')).toBeInTheDocument();
      expect(screen.getByText('82.1%')).toBeInTheDocument();
      expect(screen.getByText('85.6%')).toBeInTheDocument();
      expect(screen.getByText('77.89%')).toBeInTheDocument();
      expect(screen.getByText('80.73%')).toBeInTheDocument();
      expect(screen.getByText(/No persisted forecasts match the selected filters/i)).toBeInTheDocument();
      expect(screen.queryByText(/Historical Actuals vs Predicted Demand: FOODS_3_090/i)).not.toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Reset Forecast Filters/i }));

    await waitFor(() => {
      expect(screen.getByText(/Historical Actuals vs Predicted Demand: FOODS_3_090 @ CA_1/i)).toBeInTheDocument();
    });
  });

  it('displays enriched replenishment table columns including incoming PO, transfers, and preferred supplier', async () => {
    vi.spyOn(api, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/auth/me') {
        return { data: { id: 99, loginIdentifier: 'demo@shelfsense.local', role: 'USER', enabled: true, demo: true } } as never;
      }
      if (url === '/api/v1/replenishment') {
        return {
          data: [
            {
              id: 77,
              productId: 1,
              sku: 'FOODS_3_090',
              productName: 'Organic Rolled Oats 1kg',
              locationId: 4,
              locationCode: 'CA_1',
              locationName: 'San Francisco Flagship Store',
              currentOnHand: 20,
              reservedStock: 4,
              availableStock: 16,
              incomingStock: 42,
              incomingPoQuantity: 30,
              incomingTransferQuantity: 12,
              avgDailyDemand: 6.8,
              leadTimeDays: 5,
              safetyStock: 8,
              reorderPoint: 42,
              targetStock: 138,
              recommendedQuantity: 80,
              priority: 'HIGH',
              status: 'PENDING',
              forecastId: 50,
              forecastModelVersion: 'shelfsense-m5-hgbr-1.0.0',
              preferredSupplierId: 1,
              preferredSupplierName: 'Pacific Natural Foods Co.',
              preferredSupplierLeadTimeDays: 5,
              notes: 'Forecast-driven reorder alert',
              createdAt: '2026-11-28T00:00:00Z',
              updatedAt: '2026-11-28T00:00:00Z',
            },
          ],
        } as never;
      }
      return { data: [] } as never;
    });

    render(wrapDemo(<ReplenishmentPage />));

    await waitFor(() => {
      expect(screen.getByText('FOODS_3_090')).toBeInTheDocument();
      expect(screen.getAllByText('Pacific Natural Foods Co.').length).toBeGreaterThanOrEqual(1);
      expect(screen.getByText('Replenishment Decision Breakdown: FOODS_3_090 @ CA_1')).toBeInTheDocument();
      expect(screen.getByText('Disabled in recruiter demo mode.')).toBeInTheDocument();
    });
  });
});

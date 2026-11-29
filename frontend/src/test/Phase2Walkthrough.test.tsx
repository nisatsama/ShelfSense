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

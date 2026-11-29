import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import { AppRoutes } from '../App';
import { ReservationsPage } from '../pages/ReservationsPage';
import { ForecastingPage } from '../pages/ForecastingPage';
import { ProductsPage } from '../pages/ProductsPage';
import { InventoryPage } from '../pages/InventoryPage';
import { TransfersPage } from '../pages/TransfersPage';
import { ProcurementPage } from '../pages/ProcurementPage';
import { ReplenishmentPage } from '../pages/ReplenishmentPage';
import { LocationsPage } from '../pages/LocationsPage';
import {
  api,
  AUTH_MODE_KEY,
  DEMO_TOKEN_KEY,
  NORMAL_TOKEN_KEY,
} from '../api/client';

function renderApp(initialEntries: string[] = ['/login']) {
  return render(
    <AuthProvider>
      <ToastProvider>
        <MemoryRouter initialEntries={initialEntries}>
          <AppRoutes />
        </MemoryRouter>
      </ToastProvider>
    </AuthProvider>
  );
}

function mockDemoAccountGet(extraHandler?: (url: string) => unknown) {
  return vi.spyOn(api, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/v1/auth/me') {
      return {
        data: {
          id: 99,
          loginIdentifier: 'demo@shelfsense.local',
          role: 'USER',
          enabled: true,
          demo: true,
          createdAt: '2026-11-28T00:00:00Z',
          updatedAt: '2026-11-28T00:00:00Z',
        },
      } as never;
    }
    if (url === '/api/v1/dashboard/summary') {
      return {
        data: {
          totalProducts: 8,
          totalLocations: 4,
          totalInventoryUnits: 1200,
          totalReservedUnits: 7,
          totalAvailableUnits: 1193,
          lowStockItems: 4,
          criticalStockItems: 2,
          activeReservations: 2,
          pendingTransfers: 3,
          pendingPurchaseOrders: 3,
          pendingReplenishments: 3,
          totalForecasts: 6,
        },
      } as never;
    }
    if (extraHandler) {
      const custom = extraHandler(url);
      if (custom !== undefined) return { data: custom } as never;
    }
    return { data: [] } as never;
  });
}

describe('Recruiter Live Demo Frontend Experience', () => {
  const originalAdapter = api.defaults.adapter;

  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
    vi.unstubAllEnvs();
    api.defaults.adapter = originalAdapter;
  });

  afterEach(() => {
    vi.unstubAllEnvs();
    api.defaults.adapter = originalAdapter;
  });

  it('renders Explore Live Demo button in both login and register modes with supporting copy', async () => {
    renderApp(['/login']);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Explore Live Demo/i })).toBeInTheDocument();
    });
    expect(screen.getByText(/Explore ShelfSense instantly\. No registration required\./i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Create Account/i }));
    expect(screen.getByRole('button', { name: /Explore Live Demo/i })).toBeInTheDocument();
  });

  it('prevents duplicate clicks, shows loading state, stores token, and lands on dashboard in DEMO MODE', async () => {
    let resolveDemo!: (val: unknown) => void;
    const postSpy = vi.spyOn(api, 'post').mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveDemo = resolve;
        }) as never
    );
    mockDemoAccountGet();

    renderApp(['/login']);

    const demoBtn = await screen.findByRole('button', { name: /Explore Live Demo/i });
    fireEvent.click(demoBtn);
    fireEvent.click(demoBtn);

    expect(postSpy).toHaveBeenCalledTimes(1);
    expect(postSpy).toHaveBeenCalledWith('/api/v1/auth/demo');
    expect(screen.getByRole('button', { name: /Launching Live Demo/i })).toBeDisabled();

    resolveDemo({
      data: {
        accessToken: 'demo-jwt-token',
        tokenType: 'Bearer',
        expiresAt: '2026-11-28T23:00:00Z',
      },
    });

    await waitFor(() => {
      expect(screen.getByText('Operations Overview')).toBeInTheDocument();
    });

    expect(localStorage.getItem(DEMO_TOKEN_KEY)).toBe('demo-jwt-token');
    expect(localStorage.getItem(NORMAL_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(AUTH_MODE_KEY)).toBe('demo');
    expect(screen.getAllByText('DEMO MODE').length).toBeGreaterThanOrEqual(1);
    expect(
      screen.getByText(/You are exploring a read-only demonstration environment\. Changes are disabled\./i)
    ).toBeInTheDocument();
    expect(screen.queryByText('Administration')).not.toBeInTheDocument();
  });

  it('displays useful error message when demo endpoint is unavailable or disabled', async () => {
    vi.spyOn(api, 'post').mockRejectedValue({
      isAxiosError: true,
      response: { status: 403, data: { message: 'Live demo mode is currently disabled.' } },
      message: 'Request failed with status code 403',
    });

    renderApp(['/login']);

    const demoBtn = await screen.findByRole('button', { name: /Explore Live Demo/i });
    fireEvent.click(demoBtn);

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent(/Live demo mode is currently disabled/i);
    });
    expect(localStorage.getItem(DEMO_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(AUTH_MODE_KEY)).toBeNull();
  });

  it('blocks /admin route and supports Exit Demo logout and expired-token redirect on refresh', async () => {
    localStorage.setItem(DEMO_TOKEN_KEY, 'demo-jwt-token');
    localStorage.setItem(AUTH_MODE_KEY, 'demo');
    mockDemoAccountGet();

    renderApp(['/admin']);

    await waitFor(() => {
      expect(screen.getByText('Operations Overview')).toBeInTheDocument();
    });
    expect(screen.queryByText('Administration & Access Control')).not.toBeInTheDocument();

    // Exit Demo clears token and navigates back to /login
    const exitBtns = screen.getAllByRole('button', { name: /Exit Demo/i });
    fireEvent.click(exitBtns[0]);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Explore Live Demo/i })).toBeInTheDocument();
    });
    expect(localStorage.getItem(DEMO_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(NORMAL_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(AUTH_MODE_KEY)).toBeNull();
  });

  it('clears expired demo token on refresh and redirects to login', async () => {
    localStorage.setItem(DEMO_TOKEN_KEY, 'expired-demo-jwt');
    localStorage.setItem(AUTH_MODE_KEY, 'demo');
    vi.spyOn(api, 'get').mockRejectedValue({
      isAxiosError: true,
      response: { status: 401 },
    });

    renderApp(['/']);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Explore Live Demo/i })).toBeInTheDocument();
    });
    expect(localStorage.getItem(DEMO_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(AUTH_MODE_KEY)).toBeNull();
  });

  it('does not leak demo mode when signing in as a regular user', async () => {
    vi.spyOn(api, 'post').mockResolvedValue({
      data: { accessToken: 'regular-jwt', tokenType: 'Bearer', expiresAt: '2026-11-28T23:00:00Z' },
    } as never);
    vi.spyOn(api, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/v1/auth/me') {
        return {
          data: {
            id: 5,
            loginIdentifier: 'operator@shelfsense.local',
            role: 'USER',
            enabled: true,
            demo: false,
            createdAt: '',
            updatedAt: '',
          },
        } as never;
      }
      if (url === '/api/v1/dashboard/summary') {
        return {
          data: {
            totalProducts: 1,
            totalLocations: 1,
            totalInventoryUnits: 10,
            totalReservedUnits: 0,
            totalAvailableUnits: 10,
            lowStockItems: 0,
            criticalStockItems: 0,
            activeReservations: 0,
            pendingTransfers: 0,
            pendingPurchaseOrders: 0,
            pendingReplenishments: 0,
            totalForecasts: 0,
          },
        } as never;
      }
      return { data: [] } as never;
    });

    renderApp(['/login']);

    fireEvent.change(await screen.findByLabelText(/Email or Username/i), {
      target: { value: 'operator@shelfsense.local' },
    });
    fireEvent.change(screen.getByLabelText(/Password/i), {
      target: { value: 'StrongPass123!' },
    });
    const signInButtons = screen.getAllByRole('button', { name: /Sign In/i });
    fireEvent.click(signInButtons[signInButtons.length - 1]);

    await waitFor(() => {
      expect(screen.getByText('Operations Overview')).toBeInTheDocument();
    });
    expect(screen.queryByText('DEMO MODE')).not.toBeInTheDocument();
  });

  it('disables or hides mutation controls while keeping tables visible in demo mode', async () => {
    localStorage.setItem(DEMO_TOKEN_KEY, 'demo-jwt');
    localStorage.setItem(AUTH_MODE_KEY, 'demo');
    mockDemoAccountGet((url) => {
      if (url === '/api/v1/reservations') {
        return [
          {
            id: 10,
            productId: 1,
            sku: 'FOODS_3_090',
            locationId: 3,
            locationCode: 'CA_1',
            quantity: 4,
            status: 'ACTIVE',
            accountId: 99,
            createdAt: '2026-11-28T00:00:00Z',
            expiresAt: '2026-12-05T00:00:00Z',
          },
        ];
      }
      if (url === '/api/v1/products') {
        return [
          { id: 1, sku: 'FOODS_3_090', name: 'Organic Rolled Oats 1kg', category: 'FOODS', unitPrice: 4.5, active: true },
        ];
      }
      if (url === '/api/v1/locations') {
        return [{ id: 3, code: 'CA_1', name: 'San Francisco Flagship Store', type: 'STORE' }];
      }
      if (url === '/api/v1/forecasts/model-info') {
        return { status: 'READY', model_version: 'v1.0.0' };
      }
      return undefined;
    });

    const wrap = (ui: React.ReactElement) => (
      <AuthProvider>
        <ToastProvider>
          <MemoryRouter>{ui}</MemoryRouter>
        </ToastProvider>
      </AuthProvider>
    );

    const { unmount } = render(wrap(<ReservationsPage />));
    await waitFor(() => {
      expect(screen.getByText('FOODS_3_090')).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: /Reserve Stock/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Confirm$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Release$/i })).not.toBeInTheDocument();
    expect(screen.getAllByText('Disabled in recruiter demo mode.').length).toBeGreaterThanOrEqual(2);
    unmount();

    const fc = render(wrap(<ForecastingPage />));
    await waitFor(() => {
      expect(screen.getByText('Demand Forecasting Intelligence')).toBeInTheDocument();
    });
    expect(screen.getByRole('button', { name: /Generate Forecast/i })).toBeDisabled();
    expect(screen.getByText('Disabled in recruiter demo mode.')).toBeInTheDocument();
    fc.unmount();

    for (const page of [
      <ProductsPage key="p" />,
      <LocationsPage key="l" />,
      <InventoryPage key="i" />,
      <TransfersPage key="t" />,
      <ProcurementPage key="pr" />,
      <ReplenishmentPage key="r" />,
    ]) {
      const rendered = render(wrap(page));
      await waitFor(() => {
        expect(screen.getByText('Disabled in recruiter demo mode.')).toBeInTheDocument();
      });
      rendered.unmount();
    }
  });

  it('routes demo traffic to VITE_DEMO_API_BASE_URL, persists selection across refresh, and routes normal login to VITE_API_BASE_URL', async () => {
    vi.stubEnv('VITE_API_BASE_URL', 'https://app.shelfsense.test');
    vi.stubEnv('VITE_DEMO_API_BASE_URL', 'https://demo.shelfsense.test');

    const requests: Array<{ url?: string; baseURL?: string; auth?: string }> = [];
    api.defaults.adapter = async (config) => {
      requests.push({
        url: config.url,
        baseURL: config.baseURL,
        auth: config.headers?.Authorization as string | undefined,
      });
      if (config.url === '/api/v1/auth/demo') {
        return {
          data: { accessToken: 'isolated-demo-jwt', tokenType: 'Bearer', expiresAt: '2026-11-29T02:00:00Z' },
          status: 200,
          statusText: 'OK',
          headers: {},
          config,
        };
      }
      if (config.url === '/api/v1/auth/login') {
        return {
          data: { accessToken: 'normal-op-jwt', tokenType: 'Bearer', expiresAt: '2026-11-29T02:00:00Z' },
          status: 200,
          statusText: 'OK',
          headers: {},
          config,
        };
      }
      if (config.url === '/api/v1/auth/me') {
        const isDemoCall = config.baseURL === 'https://demo.shelfsense.test';
        return {
          data: {
            id: isDemoCall ? 99 : 5,
            loginIdentifier: isDemoCall ? 'demo@shelfsense.local' : 'operator@shelfsense.local',
            role: 'USER',
            enabled: true,
            demo: isDemoCall,
            createdAt: '',
            updatedAt: '',
          },
          status: 200,
          statusText: 'OK',
          headers: {},
          config,
        };
      }
      if (config.url === '/api/v1/dashboard/summary') {
        return {
          data: {
            totalProducts: 8,
            totalLocations: 4,
            totalInventoryUnits: 1200,
            totalReservedUnits: 7,
            totalAvailableUnits: 1193,
            lowStockItems: 4,
            criticalStockItems: 2,
            activeReservations: 2,
            pendingTransfers: 3,
            pendingPurchaseOrders: 3,
            pendingReplenishments: 3,
            totalForecasts: 6,
          },
          status: 200,
          statusText: 'OK',
          headers: {},
          config,
        };
      }
      return { data: [], status: 200, statusText: 'OK', headers: {}, config };
    };

    const firstRender = renderApp(['/login']);
    fireEvent.click(await screen.findByRole('button', { name: /Explore Live Demo/i }));
    await waitFor(() => {
      expect(screen.getByText('Operations Overview')).toBeInTheDocument();
    });
    expect(requests.filter((r) => r.url === '/api/v1/auth/demo')[0]).toEqual({
      url: '/api/v1/auth/demo',
      baseURL: 'https://demo.shelfsense.test',
      auth: undefined,
    });
    expect(requests.filter((r) => r.url === '/api/v1/auth/me')[0]).toEqual({
      url: '/api/v1/auth/me',
      baseURL: 'https://demo.shelfsense.test',
      auth: 'Bearer isolated-demo-jwt',
    });

    // Simulate full page refresh while demo session is active
    firstRender.unmount();
    requests.length = 0;

    const refreshRender = renderApp(['/']);
    await waitFor(() => {
      expect(screen.getByText('Operations Overview')).toBeInTheDocument();
    });
    expect(requests[0]).toEqual({
      url: '/api/v1/auth/me',
      baseURL: 'https://demo.shelfsense.test',
      auth: 'Bearer isolated-demo-jwt',
    });
    expect(requests.some((r) => r.baseURL === 'https://app.shelfsense.test')).toBe(false);

    // Exit Demo clears demo state and switches back cleanly to normal backend on login
    fireEvent.click(screen.getAllByRole('button', { name: /Exit Demo/i })[0]);
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Explore Live Demo/i })).toBeInTheDocument();
    });
    expect(localStorage.getItem(DEMO_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(AUTH_MODE_KEY)).toBeNull();

    requests.length = 0;
    fireEvent.change(screen.getByLabelText(/Email or Username/i), {
      target: { value: 'operator@shelfsense.local' },
    });
    fireEvent.change(screen.getByLabelText(/Password/i), {
      target: { value: 'StrongPass123!' },
    });
    const signInButtons = screen.getAllByRole('button', { name: /Sign In/i });
    fireEvent.click(signInButtons[signInButtons.length - 1]);

    await waitFor(() => {
      expect(screen.getByText('Operations Overview')).toBeInTheDocument();
    });
    expect(localStorage.getItem(NORMAL_TOKEN_KEY)).toBe('normal-op-jwt');
    expect(localStorage.getItem(DEMO_TOKEN_KEY)).toBeNull();
    expect(localStorage.getItem(AUTH_MODE_KEY)).toBe('normal');
    expect(requests.some((r) => r.url === '/api/v1/auth/login' && r.baseURL === 'https://app.shelfsense.test')).toBe(true);
    expect(requests.some((r) => r.url === '/api/v1/auth/me' && r.baseURL === 'https://app.shelfsense.test' && r.auth === 'Bearer normal-op-jwt')).toBe(true);
    expect(requests.some((r) => r.baseURL === 'https://demo.shelfsense.test')).toBe(false);
    refreshRender.unmount();
  });

  it('fails clearly without calling operational backend when VITE_API_BASE_URL is set but VITE_DEMO_API_BASE_URL is missing', async () => {
    vi.stubEnv('VITE_API_BASE_URL', 'https://app.shelfsense.test');
    vi.stubEnv('VITE_DEMO_API_BASE_URL', '');

    const adapterSpy = vi.fn();
    api.defaults.adapter = adapterSpy as never;

    renderApp(['/login']);
    fireEvent.click(await screen.findByRole('button', { name: /Explore Live Demo/i }));

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent(/Live demo backend is not configured\./i);
    });
    expect(adapterSpy).not.toHaveBeenCalled();
    expect(localStorage.getItem(DEMO_TOKEN_KEY)).toBeNull();
  });
});

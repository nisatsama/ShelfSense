import axios, { AxiosError } from 'axios';

export type AuthMode = 'normal' | 'demo';

export const NORMAL_TOKEN_KEY = 'shelfsense_token';
export const DEMO_TOKEN_KEY = 'shelfsense_demo_token';
export const AUTH_MODE_KEY = 'shelfsense_auth_mode';

export function getNormalApiBaseUrl(): string {
  return (import.meta.env.VITE_API_BASE_URL || '').trim();
}

export function getDemoApiBaseUrl(): string | null {
  const demoBaseUrl = (import.meta.env.VITE_DEMO_API_BASE_URL || '').trim();
  if (demoBaseUrl) {
    return demoBaseUrl;
  }
  // Never fall back to the configured operational backend when demo URL is unset.
  if (getNormalApiBaseUrl()) {
    return null;
  }
  return '';
}

export function getActiveAuthMode(): AuthMode {
  if (localStorage.getItem(AUTH_MODE_KEY) === 'demo' && localStorage.getItem(DEMO_TOKEN_KEY)) {
    return 'demo';
  }
  if (localStorage.getItem(NORMAL_TOKEN_KEY)) {
    return 'normal';
  }
  if (localStorage.getItem(AUTH_MODE_KEY) === 'demo') {
    return 'demo';
  }
  return 'normal';
}

export function getStoredToken(mode: AuthMode = getActiveAuthMode()): string | null {
  return localStorage.getItem(mode === 'demo' ? DEMO_TOKEN_KEY : NORMAL_TOKEN_KEY);
}

export function clearAuthStorage(): void {
  localStorage.removeItem(NORMAL_TOKEN_KEY);
  localStorage.removeItem(DEMO_TOKEN_KEY);
  localStorage.removeItem(AUTH_MODE_KEY);
}

export const api = axios.create({
  baseURL: getNormalApiBaseUrl(),
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 15000,
});

api.interceptors.request.use((config) => {
  const url = config.url || '';
  let mode: AuthMode = getActiveAuthMode();
  if (url.includes('/auth/demo')) {
    mode = 'demo';
  } else if (url.includes('/auth/login') || url.includes('/auth/register')) {
    mode = 'normal';
  }

  if (mode === 'demo') {
    const demoBaseUrl = getDemoApiBaseUrl();
    if (demoBaseUrl === null) {
      return Promise.reject(new Error('Live demo backend is not configured.'));
    }
    config.baseURL = demoBaseUrl;
    const demoToken = localStorage.getItem(DEMO_TOKEN_KEY);
    if (demoToken && !url.includes('/auth/demo')) {
      config.headers.Authorization = `Bearer ${demoToken}`;
    }
  } else {
    config.baseURL = getNormalApiBaseUrl();
    const normalToken = localStorage.getItem(NORMAL_TOKEN_KEY);
    if (normalToken && !url.includes('/auth/login') && !url.includes('/auth/register')) {
      config.headers.Authorization = `Bearer ${normalToken}`;
    }
  }
  return config;
});

api.interceptors.response.use(
  (response) => response,
  (error: AxiosError<{ message?: string; error?: string }>) => {
    if (
      error.response?.status === 401 &&
      !error.config?.url?.includes('/auth/login') &&
      !error.config?.url?.includes('/auth/demo')
    ) {
      clearAuthStorage();
      window.dispatchEvent(new Event('shelfsense:unauthorized'));
    }
    return Promise.reject(error);
  }
);

export function extractErrorMessage(err: unknown, fallback = 'An unexpected error occurred.'): string {
  if (axios.isAxiosError(err)) {
    const data = err.response?.data as { message?: string; detail?: string } | undefined;
    if (data?.message) return data.message;
    if (data?.detail) return data.detail;
    if (err.message) return err.message;
  } else if (err instanceof Error) {
    return err.message;
  }
  return fallback;
}

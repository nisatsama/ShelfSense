import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import axios from 'axios';
import {
  api,
  AuthMode,
  AUTH_MODE_KEY,
  DEMO_TOKEN_KEY,
  NORMAL_TOKEN_KEY,
  clearAuthStorage,
  getDemoApiBaseUrl,
  getStoredToken,
} from '../api/client';
import type { Account, LoginResponse } from '../api/types';

interface AuthContextValue {
  user: Account | null;
  token: string | null;
  loading: boolean;
  isAdmin: boolean;
  isDemo: boolean;
  login: (loginIdentifier: string, password: string) => Promise<void>;
  register: (loginIdentifier: string, password: string) => Promise<void>;
  startDemo: () => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [token, setToken] = useState<string | null>(() => getStoredToken());
  const [user, setUser] = useState<Account | null>(null);
  const [loading, setLoading] = useState<boolean>(true);

  const logout = useCallback(() => {
    clearAuthStorage();
    setToken(null);
    setUser(null);
  }, []);

  const fetchMe = useCallback(async () => {
    if (!getStoredToken()) {
      setUser(null);
      setLoading(false);
      return;
    }
    try {
      const { data } = await api.get<Account>('/api/v1/auth/me');
      setUser(data);
    } catch {
      logout();
    } finally {
      setLoading(false);
    }
  }, [logout]);

  useEffect(() => {
    fetchMe();
  }, [fetchMe]);

  useEffect(() => {
    const onUnauth = () => logout();
    window.addEventListener('shelfsense:unauthorized', onUnauth);
    return () => window.removeEventListener('shelfsense:unauthorized', onUnauth);
  }, [logout]);

  const establishSession = async (accessToken: string, mode: AuthMode) => {
    clearAuthStorage();
    localStorage.setItem(AUTH_MODE_KEY, mode);
    localStorage.setItem(mode === 'demo' ? DEMO_TOKEN_KEY : NORMAL_TOKEN_KEY, accessToken);
    setToken(accessToken);
    try {
      const me = await api.get<Account>('/api/v1/auth/me');
      setUser(me.data);
    } catch (err) {
      logout();
      throw err;
    }
  };

  const login = async (loginIdentifier: string, password: string) => {
    logout();
    const { data } = await api.post<LoginResponse>('/api/v1/auth/login', { loginIdentifier, password });
    await establishSession(data.accessToken, 'normal');
  };

  const register = async (loginIdentifier: string, password: string) => {
    logout();
    await api.post<Account>('/api/v1/auth/register', { loginIdentifier, password });
    await login(loginIdentifier, password);
  };

  const startDemo = async () => {
    logout();
    if (getDemoApiBaseUrl() === null) {
      throw new Error('Live demo backend is not configured.');
    }
    try {
      const { data } = await api.post<LoginResponse>('/api/v1/auth/demo');
      await establishSession(data.accessToken, 'demo');
    } catch (err) {
      if (axios.isAxiosError(err) && !err.response) {
        throw new Error('Live demo backend is currently unavailable. Please try again shortly.');
      }
      throw err;
    }
  };

  const isDemo = Boolean(user?.demo);

  return (
    <AuthContext.Provider
      value={{
        user,
        token,
        loading,
        isAdmin: user?.role === 'ADMIN' && !isDemo,
        isDemo,
        login,
        register,
        startDemo,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}

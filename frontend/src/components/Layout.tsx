import React, { useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import {
  LayoutDashboard,
  Package,
  MapPin,
  Boxes,
  BookmarkCheck,
  Truck,
  ShoppingCart,
  TrendingUp,
  RefreshCw,
  ShieldCheck,
  LogOut,
  Menu,
  X,
  History,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { StatusBadge } from './UiPrimitives';

interface NavItem {
  to: string;
  label: string;
  icon: React.ReactNode;
  adminOnly?: boolean;
}

const navItems: NavItem[] = [
  { to: '/', label: 'Dashboard', icon: <LayoutDashboard className="h-4 w-4" /> },
  { to: '/demand-history', label: 'Historical Demand', icon: <History className="h-4 w-4" /> },
  { to: '/forecasting', label: 'ML Forecasting', icon: <TrendingUp className="h-4 w-4" /> },
  { to: '/replenishment', label: 'Replenishment', icon: <RefreshCw className="h-4 w-4" /> },
  { to: '/products', label: 'Products', icon: <Package className="h-4 w-4" /> },
  { to: '/locations', label: 'Locations', icon: <MapPin className="h-4 w-4" /> },
  { to: '/inventory', label: 'Inventory & Ledger', icon: <Boxes className="h-4 w-4" /> },
  { to: '/reservations', label: 'Reservations', icon: <BookmarkCheck className="h-4 w-4" /> },
  { to: '/transfers', label: 'Transfers', icon: <Truck className="h-4 w-4" /> },
  { to: '/procurement', label: 'Procurement', icon: <ShoppingCart className="h-4 w-4" /> },
  { to: '/admin', label: 'Administration', icon: <ShieldCheck className="h-4 w-4" />, adminOnly: true },
];

export const Layout: React.FC = () => {
  const { user, isAdmin, isDemo, logout } = useAuth();
  const [mobileOpen, setMobileOpen] = useState(false);

  const visibleItems = navItems.filter((item) => !item.adminOnly || (isAdmin && !isDemo));

  const renderLinks = () => (
    <nav className="flex-1 space-y-1 px-3 py-4">
      {visibleItems.map((item) => (
        <NavLink
          key={item.to}
          to={item.to}
          end={item.to === '/'}
          onClick={() => setMobileOpen(false)}
          className={({ isActive }) =>
            `flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors ${
              isActive
                ? 'bg-indigo-600 text-white shadow-xs'
                : 'text-slate-300 hover:bg-slate-800 hover:text-white'
            }`
          }
        >
          {item.icon}
          <span>{item.label}</span>
        </NavLink>
      ))}
    </nav>
  );

  return (
    <div className="flex min-h-screen bg-slate-50">
      {/* Desktop Sidebar */}
      <aside className="hidden w-64 shrink-0 flex-col bg-slate-900 text-white lg:flex">
        <div className="flex h-16 items-center gap-2.5 border-b border-slate-800 px-6">
          <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-500 font-bold text-white">
            S
          </div>
          <div>
            <div className="text-sm font-bold tracking-tight">ShelfSense</div>
            <div className="text-[11px] text-slate-400">Inventory Intelligence</div>
          </div>
        </div>
        {renderLinks()}
        <div className="border-t border-slate-800 p-4">
          <div className="mb-2 flex items-center justify-between gap-2">
            <span className="truncate text-xs text-slate-300">{user?.loginIdentifier}</span>
            {isDemo ? (
              <span className="inline-flex shrink-0 items-center rounded-full border border-amber-400/40 bg-amber-500/20 px-2 py-0.5 text-[10px] font-semibold tracking-wide text-amber-200">
                DEMO MODE
              </span>
            ) : (
              user && <StatusBadge status={user.role} />
            )}
          </div>
          <button
            type="button"
            onClick={logout}
            className="flex w-full items-center justify-center gap-2 rounded-lg border border-slate-700 px-3 py-1.5 text-xs font-medium text-slate-300 hover:bg-slate-800 hover:text-white"
          >
            <LogOut className="h-3.5 w-3.5" />
            {isDemo ? 'Exit Demo' : 'Sign out'}
          </button>
        </div>
      </aside>

      {/* Mobile Drawer */}
      {mobileOpen && (
        <div className="fixed inset-0 z-40 flex lg:hidden">
          <div className="fixed inset-0 bg-slate-900/60" onClick={() => setMobileOpen(false)} />
          <aside className="relative z-50 flex w-64 flex-col bg-slate-900 text-white">
            <div className="flex h-16 items-center justify-between border-b border-slate-800 px-5">
              <span className="font-bold">ShelfSense</span>
              <button type="button" onClick={() => setMobileOpen(false)} className="text-slate-400">
                <X className="h-5 w-5" />
              </button>
            </div>
            {renderLinks()}
          </aside>
        </div>
      )}

      {/* Main content */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-16 items-center justify-between border-b border-slate-200 bg-white px-4 lg:hidden">
          <button
            type="button"
            onClick={() => setMobileOpen(true)}
            className="rounded-lg p-2 text-slate-600 hover:bg-slate-100"
            aria-label="Open navigation"
          >
            <Menu className="h-5 w-5" />
          </button>
          <span className="font-semibold text-slate-900">ShelfSense</span>
          <button type="button" onClick={logout} className="text-xs font-medium text-slate-600">
            {isDemo ? 'Exit Demo' : 'Logout'}
          </button>
        </header>
        {isDemo && (
          <div
            role="status"
            className="flex flex-wrap items-center justify-between gap-3 border-b border-amber-200 bg-amber-50 px-6 py-2.5 text-xs text-amber-900"
          >
            <div className="flex flex-wrap items-center gap-2.5">
              <span className="inline-flex items-center rounded-full border border-amber-300 bg-amber-100 px-2.5 py-0.5 text-[11px] font-bold tracking-wide text-amber-900">
                DEMO MODE
              </span>
              <span>You are exploring a read-only demonstration environment. Changes are disabled.</span>
            </div>
            <button
              type="button"
              onClick={logout}
              className="rounded-md border border-amber-300 bg-white px-2.5 py-1 text-xs font-semibold text-amber-900 hover:bg-amber-100"
            >
              Exit Demo
            </button>
          </div>
        )}
        <main className="mx-auto w-full max-w-7xl flex-1 p-6">
          <Outlet />
        </main>
      </div>
    </div>
  );
};

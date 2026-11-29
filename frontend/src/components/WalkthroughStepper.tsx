import React from 'react';
import { NavLink } from 'react-router-dom';
import { BarChart3, ChevronRight, History, RefreshCw, TrendingUp } from 'lucide-react';

const stages = [
  {
    step: '01',
    to: '/',
    label: 'Executive Overview',
    caption: 'Stock health & KPIs',
    icon: <BarChart3 className="h-3.5 w-3.5" />,
  },
  {
    step: '02',
    to: '/demand-history',
    label: 'Historical Demand',
    caption: '7-month store sales',
    icon: <History className="h-3.5 w-3.5" />,
  },
  {
    step: '03',
    to: '/forecasting',
    label: 'ML Forecasting',
    caption: 'M5 gradient boosting',
    icon: <TrendingUp className="h-3.5 w-3.5" />,
  },
  {
    step: '04',
    to: '/replenishment',
    label: 'Replenishment',
    caption: 'Reorder decisions',
    icon: <RefreshCw className="h-3.5 w-3.5" />,
  },
];

export const WalkthroughStepper: React.FC = () => (
  <nav
    aria-label="Retail intelligence workflow"
    className="mb-6 rounded-xl border border-slate-200 bg-white p-2 shadow-xs"
  >
    <div className="grid grid-cols-1 gap-1.5 sm:grid-cols-2 xl:grid-cols-4">
      {stages.map((stage, idx) => (
        <NavLink
          key={stage.to}
          to={stage.to}
          end={stage.to === '/'}
          className={({ isActive }) =>
            `flex items-center justify-between rounded-lg border px-3 py-2 transition-colors ${
              isActive
                ? 'border-indigo-200 bg-indigo-50/80 text-indigo-950'
                : 'border-transparent text-slate-600 hover:bg-slate-50 hover:text-slate-900'
            }`
          }
        >
          {({ isActive }) => (
            <>
              <div className="flex items-center gap-2.5">
                <span
                  className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-md text-[11px] font-bold ${
                    isActive ? 'bg-indigo-600 text-white' : 'bg-slate-100 text-slate-600'
                  }`}
                >
                  {stage.step}
                </span>
                <div className="min-w-0">
                  <div className="flex items-center gap-1.5 text-xs font-semibold">
                    {stage.icon}
                    <span className="truncate">{stage.label}</span>
                  </div>
                  <p className="truncate text-[11px] text-slate-500">{stage.caption}</p>
                </div>
              </div>
              {idx < stages.length - 1 && (
                <ChevronRight className="hidden h-4 w-4 shrink-0 text-slate-300 xl:block" />
              )}
            </>
          )}
        </NavLink>
      ))}
    </div>
  </nav>
);

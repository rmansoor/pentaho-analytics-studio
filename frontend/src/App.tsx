import { lazy, Suspense } from 'react';
import { KIND_META } from './components/AppHeader';
import { Spinner, Toaster } from './components/ui';
import { parseRoute, studioUrl } from './lib/route';
import type { FileKind } from './lib/types';

const AnalyzerApp = lazy(() => import('./analyzer/AnalyzerApp').then((m) => ({ default: m.AnalyzerApp })));
const ReportApp = lazy(() => import('./report/ReportApp').then((m) => ({ default: m.ReportApp })));
const DashboardApp = lazy(() => import('./dashboard/DashboardApp').then((m) => ({ default: m.DashboardApp })));

export function App() {
  const route = parseRoute();
  return (
    <div className="flex h-full flex-col bg-canvas text-ink">
      <Suspense fallback={<div className="flex h-full items-center justify-center"><Spinner label="Loading…" /></div>}>
        {route.kind === 'analysis' && <AnalyzerApp path={route.path} mode={route.mode} />}
        {route.kind === 'report' && <ReportApp path={route.path} mode={route.mode} />}
        {route.kind === 'dashboard' && <DashboardApp path={route.path} mode={route.mode} />}
        {route.kind === 'home' && <Launcher />}
      </Suspense>
      <Toaster />
    </div>
  );
}

const BLURB: Record<FileKind, string> = {
  analysis: 'Slice OLAP cubes with drag-and-drop pivots and 20+ chart types. Replaces Analyzer.',
  report: 'Build tabular reports from metadata models with grouping, totals and prompts. Replaces Interactive Reporting.',
  dashboard: 'Lay out analyses, reports, KPIs and filters on a grid with click-to-filter links. Replaces Dashboard Designer.',
};

function Launcher() {
  return (
    <div className="mx-auto max-w-4xl px-6 py-12">
      <h1 className="text-3xl font-semibold tracking-tight text-ink">Analytics Studio</h1>
      <p className="mt-2 max-w-2xl text-ink-soft">Self-service analysis, reporting and dashboards for Pentaho Server. Files are saved in the repository and open from Browse Files like any other content.</p>
      <div className="mt-8 grid gap-3 sm:grid-cols-3">
        {(Object.keys(KIND_META) as FileKind[]).map((k) => (
          <a key={k} href={studioUrl(k)} className="flex flex-col gap-2 rounded-[14px] border border-line bg-surface p-5 shadow-sm transition hover:border-accent hover:shadow-md">
            <span className="flex items-center gap-2 text-base font-semibold text-ink">{KIND_META[k].icon} New {KIND_META[k].label.toLowerCase()}</span>
            <span className="text-sm text-ink-soft">{BLURB[k]}</span>
          </a>
        ))}
      </div>
    </div>
  );
}

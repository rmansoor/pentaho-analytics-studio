/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { lazy, Suspense } from 'react';
import { KIND_META } from '@studio/common/components/AppHeader';
import { HelixBar } from '@studio/common/components/HelixBar';
import { Spinner, Toaster } from '@studio/common/components/ui';
import { useTextChange } from '@studio/common/lib/i18n';
import { parseRoute, studioUrl } from '@studio/common/lib/route';
import type { FileKind } from '@studio/common/lib/types';
import { analyticsTexts as t } from './i18n/analytics';

const AnalyzerApp = lazy(() => import('./analyzer/AnalyzerApp').then((m) => ({ default: m.AnalyzerApp })));

export function App() {
  const route = parseRoute();
  return (
    <div className="flex h-full flex-col bg-canvas text-ink">
      <HelixBar />
      <Suspense fallback={<div className="flex h-full items-center justify-center"><Spinner label={t('app.loading')} /></div>}>
        {route.kind === 'analysis' && <AnalyzerApp path={route.path} mode={route.mode} />}
        {route.kind !== 'analysis' && <Launcher />}
      </Suspense>
      <Toaster />
    </div>
  );
}

function Launcher() {
  // CWBA-1491: the intro names {product}, the brand, which may arrive after the first paint
  useTextChange();
  return (
    <div className="mx-auto max-w-4xl px-6 py-12">
      <h1 className="text-3xl font-semibold tracking-tight text-ink">Analytics Studio</h1>
      <p className="mt-2 max-w-2xl text-ink-soft">{t('launcher.intro')}</p>
      <div className="mt-8 grid gap-3 sm:grid-cols-3">
        {(Object.keys(KIND_META) as FileKind[]).map((k) => (
          <a key={k} href={studioUrl(k)} className="flex flex-col gap-2 rounded-[14px] border border-line bg-surface p-5 shadow-sm transition hover:border-accent hover:shadow-md">
            <span className="flex items-center gap-2 text-base font-semibold text-ink">{KIND_META[k].icon} {t(`launcher.new.${k}`)}</span>
            <span className="text-sm text-ink-soft">{t(`launcher.blurb.${k}`)}</span>
          </a>
        ))}
      </div>
    </div>
  );
}

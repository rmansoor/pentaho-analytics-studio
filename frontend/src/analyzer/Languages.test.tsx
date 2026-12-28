/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { loadLanguage, resetLanguage } from '@studio/common/lib/i18n';
import { App } from '../App';

/* CWBA-54: the Analytics Studio start page and the new-analysis page in German and in Simplified Chinese. */

const api = vi.hoisted(() => ({ cubes: vi.fn() }));
vi.mock('@studio/common/lib/api', async (load) => ({ ...(await load<object>()), olapApi: api }));
(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

let host: HTMLDivElement;
let root: Root;
let locale = 'en_US';

beforeEach(() => {
  api.cubes.mockReset().mockResolvedValue([]);
  // the server says the user's locale; nothing else is there
  vi.stubGlobal('fetch', vi.fn(async (url: string) => (String(url).endsWith('/api/system/locale') ? new Response(locale) : new Response('{}', { status: 404 }))));
  host = document.body.appendChild(document.createElement('div'));
  root = createRoot(host);
});
afterEach(() => {
  act(() => root.unmount());
  host.remove();
  vi.unstubAllGlobals();
  resetLanguage('en');
});

async function show(userLocale: string, address: string) {
  locale = userLocale;
  resetLanguage('en');
  await loadLanguage();
  window.history.replaceState(null, '', address);
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  await act(async () => root.render(<QueryClientProvider client={qc}><App /></QueryClientProvider>));
  // the analysis page is loaded lazily: wait until it shows the data picker (CWBA-830)
  if (address === NEW) await vi.waitFor(() => expect(host.querySelector('section input')).not.toBeNull(), { timeout: 5000 });
  for (let i = 0; i < 5; i++) await act(async () => void (await new Promise((r) => setTimeout(r, 5))));
  return host.textContent ?? '';
}

const HOME = '/pentaho/api/repos/analytics-studio/studio.new';
const NEW = '/pentaho/api/repos/analytics-studio/studio.new?type=analysis';

describe('in German', () => {
  it('shows the start page', async () => {
    const text = await show('de_DE', HOME);
    expect(document.documentElement.lang).toBe('de');
    expect(text).toContain('Neue Analyse');
    expect(text).toContain('Neuer Bericht');
    expect(text).toContain('Ersetzt Analyzer.');
    expect(text).not.toContain('Replaces');
  });

  it('shows the new-analysis page', async () => {
    const text = await show('de-DE', NEW);
    expect(text).toContain('Wählen Sie die Daten für die Analyse.');
    expect(text).toContain('Analyse starten');
    expect(text).not.toContain('Cube');
    expect(text).not.toContain('Choose the data');
  });
});

describe('in Simplified Chinese', () => {
  it('shows the start page', async () => {
    const text = await show('zh_CN', HOME);
    expect(document.documentElement.lang).toBe('zh-CN');
    expect(text).toContain('新建分析');
    expect(text).toContain('新建仪表板');
    expect(text).not.toContain('New report');
  });

  it('shows the new-analysis page', async () => {
    const text = await show('zh-Hans', NEW);
    expect(text).toContain('请选择要分析的数据。');
    expect(text).toContain('开始分析');
    expect(text).not.toContain('多维数据集');
  });
});

it('stays in English when the user’s locale is English', async () => {
  const text = await show('en_GB', HOME);
  expect(text).toContain('New analysis');
  expect(text).toContain('Replaces Analyzer.');
});

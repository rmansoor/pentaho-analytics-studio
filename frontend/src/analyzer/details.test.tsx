/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { MAX_DETAIL_MEMBERS, type DetailsPlan } from '@studio/common/lib/details';
import type { CellSetJson } from '@studio/common/lib/types';
import { DrillThroughDialog, type Drill } from './dialogs';

/* CWBA-408: what the dialog says, and when it asks for rows. */

const api = vi.hoisted(() => ({ query: vi.fn(), drillThrough: vi.fn() }));
// the pop-up's own library brings a second React into tests
vi.mock('@studio/common/components/ui', async (load) => ({ ...(await load<object>()), Modal: ({ children }: { children: React.ReactNode }) => <div>{children}</div> }));
vi.mock('@studio/common/lib/api', async (load) => ({ ...(await load<object>()), olapApi: api }));
(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

const member = (u: string) => ({ u, c: u, l: '[Customers].[Customer]', h: '[Customers]', d: 1 });
const top = { id: 'f', kind: 'topN' as const, mode: 'top' as const, count: 2000, measure: '[Measures].[Sales]', level: '[Customers].[Customer]', hierarchy: '[Customers]', caption: 'Customer' };
const plain: DetailsPlan = { cube: 'Sales', measure: '[Measures].[Sales]', parts: [{ set: '{[Markets].[EMEA]}', lookup: null, filters: [], without: null }] };
const ranked: DetailsPlan = { ...plain, parts: [...plain.parts, { set: null, lookup: 'LOOKUP', filters: [top], without: null }] };
const drill = (plan: DetailsPlan, value: number): Drill => ({ plan, value, title: 'Sales for EMEA' });

let unmount = () => {};
beforeEach(() => {
  api.query.mockReset().mockImplementation(async (_: string, mdx: string): Promise<CellSetJson> =>
    mdx === 'LOOKUP' ? { columns: [], rows: Array.from({ length: MAX_DETAIL_MEMBERS + 1 }, (_x, i) => [member(`[Customers].[${i}]`)]), cells: [] } : { columns: [], rows: [], cells: [[[700, '700']]] });
  api.drillThrough.mockReset().mockResolvedValue({ columns: ['Sales'], rows: [[700]], truncated: false });
});
afterEach(() => act(() => unmount()));

async function show(d: Drill) {
  const root = createRoot(document.body.appendChild(document.createElement('div')));
  unmount = () => root.unmount();
  const client = new QueryClient();
  await act(async () => root.render(<QueryClientProvider client={client}><DrillThroughDialog open onClose={() => {}} catalog="c" drill={d} measureCaption={() => 'Sales'} /></QueryClientProvider>));
  for (let i = 0; i < 5; i++) await act(async () => void (await new Promise((r) => setTimeout(r, 5))));
  return () => document.body.textContent ?? '';
}
const alert = () => document.querySelector('[role=alert]')?.textContent;

it('lists the rows without a message when they make the clicked number', async () => {
  const text = await show(drill(plain, 700));
  expect(text()).toContain('1 rows');
  expect(alert()).toBeUndefined();
});

it('says first when the rows make another number', async () => {
  await show(drill(plain, 740));
  expect(alert()).toContain('These rows make 700, not the 740 you clicked');
});

it('names a filter it can’t apply, and asks for no rows until the viewer agrees', async () => {
  const text = await show(drill(ranked, 700));
  expect(alert()).toContain('Top 2000 Customer by Sales');
  expect(api.drillThrough).not.toHaveBeenCalled();
  await act(async () => [...document.querySelectorAll('button')].find((b) => b.textContent === 'Show rows without this filter')!.click());
  for (let i = 0; i < 5; i++) await act(async () => void (await new Promise((r) => setTimeout(r, 5))));
  expect(api.drillThrough).toHaveBeenCalledOnce();
  expect(text()).toContain('1 rows');
  expect(alert()).toContain('Top 2000 Customer by Sales');
});

const WHY = "Only the rows your role may see are listed, so they don't add up to the number.";
const alerts = () => [...document.querySelectorAll('[role=alert]')].map((x) => x.textContent);

it('shows the server’s reason above the rows', async () => {
  api.drillThrough.mockResolvedValue({ columns: ['Sales'], rows: [[700]], truncated: false, note: WHY });
  const text = await show(drill(plain, 700));
  expect(alerts()).toEqual([WHY]);
  expect(text()).toContain('1 rows');
});

it('says only once that the rows don’t add up', async () => {
  api.drillThrough.mockResolvedValue({ columns: ['Sales'], rows: [[700]], truncated: false, note: WHY });
  const text = await show({ ...drill(plain, 740), note: "this number isn't a sum, so the rows don't add up to it" });
  expect(alerts()).toEqual([WHY]);
  expect(text()).not.toContain("isn't a sum");
});

it('says when the number isn’t a sum', async () => {
  const text = await show({ ...drill(plain, 700), note: "this number isn't a sum, so the rows don't add up to it" });
  expect(alerts()).toEqual([]);
  expect(text()).toContain("isn't a sum");
});

it('keeps naming a filter it couldn’t apply beside the server’s reason', async () => {
  api.drillThrough.mockResolvedValue({ columns: ['Sales'], rows: [[700]], truncated: false, note: WHY });
  await show(drill(ranked, 700));
  await act(async () => [...document.querySelectorAll('button')].find((b) => b.textContent === 'Show rows without this filter')!.click());
  for (let i = 0; i < 5; i++) await act(async () => void (await new Promise((r) => setTimeout(r, 5))));
  expect(alerts()).toHaveLength(2);
  expect(alerts()[0]).toContain('Top 2000 Customer by Sales');
  expect(alerts()[1]).toBe(WHY);
});

it('asks for nothing when the filters leave no rows', async () => {
  api.query.mockResolvedValue({ columns: [], rows: [], cells: [] });
  const text = await show(drill(ranked, 0));
  expect(text()).toContain('leave no rows');
  expect(api.drillThrough).not.toHaveBeenCalled();
});

it('says that a total worked out on screen isn’t what the rows make, without asking for a refresh (CWBA-501)', async () => {
  await show({ ...drill(plain, 350), shown: 'average of the rows shown' });
  expect(alert()).toContain('This number is the average of the rows shown, worked out on the screen');
  expect(alert()).toContain('they make 700, not 350');
  expect(alert()).not.toContain('Refresh');
  expect(document.body.textContent).toContain('1 rows');
});

it('says nothing when a total worked out on screen is what the rows make', async () => {
  await show({ ...drill(plain, 700), shown: 'sum of the rows shown' });
  expect(alert()).toBeUndefined();
});

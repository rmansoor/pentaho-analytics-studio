/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, it, vi } from 'vitest';
import { newSpec } from '@studio/common/analyzer/fields';
import { regionMapCountries } from '@studio/common/lib/geo';
import type { AnalysisSpec } from '@studio/common/lib/types';
import { OptionsDialog } from './dialogs';
import { mapCountries } from './MapCountrySelect';

// Radix (inside Modal) comes from @studio/common's own node_modules with its own React in this setup: a plain stand-in.
vi.mock('@studio/common/components/ui', async (orig) => ({
  ...(await orig<typeof import('@studio/common/components/ui')>()),
  Modal: ({ open, children, footer }: { open: boolean; children: React.ReactNode; footer?: React.ReactNode }) =>
    open ? <div role="dialog">{children}{footer}</div> : null,
}));

afterEach(() => {
  document.body.innerHTML = '';
});

async function show(spec: AnalysisSpec, onSave = vi.fn()) {
  const box = document.createElement('div');
  document.body.appendChild(box);
  await act(async () => createRoot(box).render(<OptionsDialog open onClose={() => {}} spec={spec} onSave={onSave} />));
  return onSave;
}

const countrySelect = () =>
  [...document.querySelectorAll('select')].find((s) => [...s.options].some((o) => o.value === 'DE'));

// CWBA-857: a region map's country is chosen in Report options.
it('offers every country there are regions for, named and sorted', () => {
  const list = mapCountries('en');
  expect(list.map((c) => c.cc).sort()).toEqual(regionMapCountries());
  expect(list.find((c) => c.cc === 'DE')?.name).toBe('Germany');
  const names = list.map((c) => c.name);
  expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b, 'en')));
});

it('asks for the country in Report options when the chart is a region map, and saves it', async () => {
  const onSave = await show({ ...newSpec('c', 'Sales'), view: 'regionmap' });
  const select = countrySelect()!;
  expect(select.value).toBe('');
  await act(async () => {
    select.value = 'DE';
    select.dispatchEvent(new Event('change', { bubbles: true }));
  });
  const apply = [...document.querySelectorAll('button')].find((b) => b.textContent === 'Apply')!;
  await act(async () => apply.click());
  expect(onSave).toHaveBeenCalledWith(expect.objectContaining({ mapCountry: 'DE' }));
});

it('shows the chosen country, and nothing about countries for other charts', async () => {
  const spec = newSpec('c', 'Sales');
  await show({ ...spec, view: 'regionmap', options: { ...spec.options, mapCountry: 'FR' } });
  expect(countrySelect()!.value).toBe('FR');
  document.body.innerHTML = '';
  await show({ ...spec, view: 'column' });
  expect(countrySelect()).toBeUndefined();
});

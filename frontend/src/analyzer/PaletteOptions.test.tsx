/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, it, vi } from 'vitest';
import { newSpec } from '@studio/common/analyzer/fields';
import { PALETTES } from '@studio/common/lib/chart';
import { OptionsDialog } from './dialogs';

// Radix (inside Modal) comes from @studio/common's own node_modules with its own React in this setup: a plain stand-in.
vi.mock('@studio/common/components/ui', async (orig) => ({
  ...(await orig<typeof import('@studio/common/components/ui')>()),
  Modal: ({ open, children, footer }: { open: boolean; children: React.ReactNode; footer?: React.ReactNode }) =>
    open ? <div role="dialog">{children}{footer}</div> : null,
}));

afterEach(() => {
  document.body.innerHTML = '';
});

// CWBA-861: Report options offer the colour-blind-safe palette, as dashboards do.
it('offers every palette the charts know, the colour-blind one included, and saves the choice', async () => {
  const onSave = vi.fn();
  const box = document.createElement('div');
  document.body.appendChild(box);
  await act(async () => createRoot(box).render(<OptionsDialog open onClose={() => {}} spec={newSpec('c', 'Sales')} onSave={onSave} />));

  const select = [...document.querySelectorAll('select')].find((s) => [...s.options].some((o) => o.value === 'ocean'))!;
  expect([...select.options].map((o) => o.value).sort()).toEqual(Object.keys(PALETTES).sort());
  expect([...select.options].find((o) => o.value === 'colorblind')?.textContent).toBe('Colour-blind safe');

  await act(async () => {
    select.value = 'colorblind';
    select.dispatchEvent(new Event('change', { bubbles: true }));
  });
  await act(async () => [...document.querySelectorAll('button')].find((b) => b.textContent === 'Apply')!.click());
  expect(onSave).toHaveBeenCalledWith(expect.objectContaining({ palette: 'colorblind' }));
});

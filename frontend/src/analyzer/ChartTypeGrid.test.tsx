/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, it, vi } from 'vitest';
import { CHART_TYPES } from '@studio/common/lib/chart';
import { CHART_ICONS, ChartTypeGrid } from './ChartTypeGrid';

// Radix (inside Pop) comes from @studio/common's own node_modules with its own React in this setup: a plain stand-in.
vi.mock('@studio/common/components/ui', async (orig) => ({
  ...(await orig<typeof import('@studio/common/components/ui')>()),
  Pop: ({ trigger, children, open, onOpenChange }: { trigger: React.ReactElement; children: React.ReactNode; open?: boolean; onOpenChange?: (o: boolean) => void }) => (
    <>
      <span onClick={() => onOpenChange?.(!open)}>{trigger}</span>
      {open && <div role="dialog">{children}</div>}
    </>
  ),
}));

afterEach(() => {
  document.body.innerHTML = '';
});

// CWBA-785 AN3: every chart type in one grid of pictures.
it('has a picture for every chart type', () => {
  for (const c of CHART_TYPES) expect(CHART_ICONS[c.id], c.id).toBeTruthy();
});

it('shows every type but the table at once, picks one with one click and closes', async () => {
  const box = document.createElement('div');
  document.body.appendChild(box);
  const onChoose = vi.fn();
  const choices = CHART_TYPES.map((c) => ({ ...c, blocked: c.id === 'pctColumn' }));
  await act(async () => createRoot(box).render(
    <ChartTypeGrid label="Chart" choices={choices} value="column" onChoose={onChoose} trigger={<button type="button">Chart</button>} />,
  ));
  await act(async () => box.querySelector('button')!.dispatchEvent(new MouseEvent('click', { bubbles: true })));
  const radios = [...document.querySelectorAll<HTMLButtonElement>('[role=radio]')];
  expect(radios).toHaveLength(CHART_TYPES.length - 1);
  expect(radios.find((r) => r.getAttribute('aria-checked') === 'true')?.textContent).toBe(CHART_TYPES.find((c) => c.id === 'column')!.label);
  const blocked = radios.find((r) => r.textContent === CHART_TYPES.find((c) => c.id === 'pctColumn')!.label)!;
  expect(blocked.disabled).toBe(true);
  const pie = radios.find((r) => r.textContent === CHART_TYPES.find((c) => c.id === 'pie')!.label)!;
  await act(async () => pie.click());
  expect(onChoose).toHaveBeenCalledWith('pie');
  expect(document.querySelectorAll('[role=radio]')).toHaveLength(0);
});

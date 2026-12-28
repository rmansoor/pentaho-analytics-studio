/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, it, vi } from 'vitest';
import { newSpec } from '@studio/common/analyzer/fields';
import type { CubeMeta, MeasureField } from '@studio/common/lib/types';
import { CalcMeasureDialog } from './dialogs';

// Radix (inside Modal) comes from @studio/common's own node_modules with its own React in this setup: a plain stand-in.
vi.mock('@studio/common/components/ui', async (orig) => ({
  ...(await orig<typeof import('@studio/common/components/ui')>()),
  Modal: ({ open, children, footer }: { open: boolean; children: React.ReactNode; footer?: React.ReactNode }) =>
    open ? <div role="dialog">{children}{footer}</div> : null,
}));

afterEach(() => {
  document.body.innerHTML = '';
});

/** The control inside the field labelled `name`. */
function field<T extends HTMLElement>(name: string): T {
  const label = [...document.querySelectorAll('label')].find((l) => l.querySelector('span')?.textContent === name);
  if (!label) throw new Error(`no field ${name}`);
  return label.querySelector('select, input, textarea') as T;
}

async function change(el: HTMLSelectElement | HTMLInputElement, value: string) {
  await act(async () => {
    const setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')!.set!;
    setter.call(el, value);
    el.dispatchEvent(new Event(el instanceof HTMLSelectElement ? 'change' : 'input', { bubbles: true }));
  });
}

// CWBA-863: a calculated measure gets the same format choices as Name and format….
it('sets the currency symbol and the scale when the measure is made', async () => {
  const meta = { measures: [{ uniqueName: '[Measures].[Sales]', caption: 'Sales' }] } as unknown as CubeMeta;
  const existing: MeasureField = { id: 'c1', kind: 'calc', caption: 'Sales in euros', expression: '[Measures].[Sales] * 0.9', format: { category: 'number', decimals: 2 } };
  const onSave = vi.fn();
  const box = document.createElement('div');
  document.body.appendChild(box);
  await act(async () =>
    createRoot(box).render(
      <CalcMeasureDialog open onClose={() => {}} meta={meta} spec={newSpec('c', 'Sales')} existing={existing} onSave={onSave} validate={async () => null} />,
    ),
  );

  expect(document.body.textContent).not.toContain('Currency symbol');
  await change(field<HTMLSelectElement>('Format'), 'currency');
  await change(field<HTMLInputElement>('Currency symbol'), '€');
  await change(field<HTMLSelectElement>('Scale'), 'M');
  await act(async () => [...document.querySelectorAll('button')].find((b) => b.textContent === 'Update')!.click());

  expect(onSave).toHaveBeenCalledWith(expect.objectContaining({ format: { category: 'currency', decimals: 2, currencySymbol: '€', scale: 'M' } }));
});

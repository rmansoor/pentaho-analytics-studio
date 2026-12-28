import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, it } from 'vitest';
import { ApiError } from '@studio/common/lib/api';
import { resetLanguage } from '@studio/common/lib/i18n';
import type { LevelField } from '@studio/common/lib/types';
import { TooManyValues, isTooManyValues } from './TooManyValues';

afterEach(() => {
  document.body.innerHTML = '';
  resetLanguage('en');
});

const field = (caption: string): LevelField => ({ level: `[${caption}].[${caption}]`, hierarchy: `[${caption}]`, caption });
const rows = ['Phone Primary', 'Country', 'Account Manager', 'Department'].map(field);

async function show(el: React.ReactElement) {
  const box = document.createElement('div');
  document.body.appendChild(box);
  await act(async () => createRoot(box).render(el));
  return box;
}

// CWBA-1226: Mondrian's result limit reaches the page as a code, not the engine's text.
it('knows the server’s answer for a view with too many values', () => {
  expect(isTooManyValues(new ApiError(422, 'This view combines too many values.', 'too-many-values', 24129900000))).toBe(true);
  expect(isTooManyValues(new ApiError(500, 'Mondrian Error: Size of CrossJoin result (24,129,900,000) exceeded limit'))).toBe(false);
  expect(isTooManyValues(null)).toBe(false);
});

it('says what to do and names the fields, in the user’s language', async () => {
  let box = await show(<TooManyValues size={24129900000} rows={rows} columns={[field('Years')]} />);
  expect(box.textContent).toContain('This view combines too many values (about 24,129,900,000). Add a filter or move a field to Filters.');
  expect(box.textContent).toContain('On rows: Phone Primary, Country, Account Manager, and Department');
  expect(box.textContent).toContain('On columns: Years');
  expect(box.textContent).not.toMatch(/Mondrian|CrossJoin|went wrong/);

  document.body.innerHTML = '';
  resetLanguage('de');
  box = await show(<TooManyValues size={24129900000} rows={rows} columns={[]} />);
  expect(box.textContent).toContain('Diese Ansicht kombiniert zu viele Werte (etwa 24.129.900.000).');
  expect(box.textContent).toContain('In den Zeilen: Phone Primary, Country, Account Manager und Department');
  expect(box.textContent).not.toContain('In den Spalten');
});

it('leaves the number out when the server has none', async () => {
  const box = await show(<TooManyValues rows={rows.slice(0, 1)} columns={[]} />);
  expect(box.textContent).toContain('This view combines too many values. Add a filter or move a field to Filters.');
});

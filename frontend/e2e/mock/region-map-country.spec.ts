/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { expect, test } from '@playwright/test';
import { ORIGIN, json, mockServer, on, repoId } from './harness';
import { cubeHandlers } from './cube';

/* CWBA-857: picking the region map asks for its country in Report options. */
const PATH = '/public/Steel Wheels/Sales by territory.xview';
const FILE = {
  version: 1, kind: 'analysis', title: 'Sales by territory', catalog: 'SteelWheels', cube: 'SteelWheelsSales',
  rows: [{ level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory' }], columns: [],
  measures: [{ id: 'm1', kind: 'base', base: '[Measures].[Sales]', caption: 'Sales' }], filters: [], view: 'table',
  options: { showEmpty: false, grandTotalRows: true, grandTotalCols: false, legend: 'top', dataLabels: false, palette: 'studio', emptyCellText: '-', autoRefresh: true },
};

test('choosing the region map opens Report options at the country, and the choice is saved', async ({ page }) => {
  const server = await mockServer(page);
  const saves: { options?: { mapCountry?: string } }[] = [];
  server.handlers.push(
    ...cubeHandlers(),
    on('GET', '/pentaho/plugin/analytics-studio/api/file', (route) => json(route, FILE)),
    on('PUT', '/pentaho/plugin/analytics-studio/api/file', (route) => {
      saves.push(JSON.parse(route.request().postData() ?? '{}'));
      return route.fulfill({ status: 200, body: '{}', contentType: 'application/json' });
    }),
  );
  await page.goto(`${ORIGIN}/pentaho/api/repos/${repoId(PATH)}/xview.edit`);
  await expect(page.locator('table.pivot').first()).toContainText('EMEA');

  await page.getByRole('button', { name: 'Chart' }).click();
  await page.getByRole('radio', { name: 'Geo map (regions of a country)' }).click();
  const dialog = page.getByRole('dialog');
  const country = dialog.getByLabel('Region map: country');
  await expect(country).toBeVisible();
  await country.selectOption('DE');
  await dialog.getByRole('button', { name: 'Apply' }).click();
  await expect(dialog).toBeHidden();

  // picking it again with a country set doesn't ask again
  await page.getByRole('button', { name: 'Geo map (regions of a country)' }).click();
  await page.getByRole('radio', { name: 'Geo map (regions of a country)' }).click();
  await expect(page.getByRole('dialog')).toBeHidden();

  await page.keyboard.press('ControlOrMeta+s');
  await expect.poll(() => saves.length).toBe(1);
  expect(saves[0].options?.mapCountry).toBe('DE');
});

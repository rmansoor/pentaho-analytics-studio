/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { expect, test } from '@playwright/test';
import { ORIGIN, json, mockServer, on, repoId } from './harness';
import { cubeHandlers } from './cube';

/* CWBA-860: View mode explores without changing the saved file. */
const PATH = '/public/Steel Wheels/Sales by territory.xview';
const FILE = {
  version: 1, kind: 'analysis', title: 'Sales by territory', catalog: 'SteelWheels', cube: 'SteelWheelsSales',
  rows: [{ level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory' }], columns: [],
  measures: [{ id: 'm1', kind: 'base', base: '[Measures].[Sales]', caption: 'Sales' }], filters: [], view: 'table',
  options: { showEmpty: false, grandTotalRows: true, grandTotalCols: false, legend: 'top', dataLabels: false, palette: 'studio', emptyCellText: '-', autoRefresh: true },
};

test('exploring in View mode and pressing Ctrl+S saves nothing; Edit saves again', async ({ page }) => {
  const server = await mockServer(page);
  const saves: string[] = [];
  server.handlers.push(
    ...cubeHandlers(),
    on('GET', '/pentaho/plugin/analytics-studio/api/file', (route) => json(route, FILE)),
    on('PUT', '/pentaho/plugin/analytics-studio/api/file', (route) => {
      saves.push(route.request().postData() ?? '');
      return route.fulfill({ status: 200, body: '{}', contentType: 'application/json' });
    }),
  );
  await page.goto(`${ORIGIN}/pentaho/api/repos/${repoId(PATH)}/xview.view`);
  const table = page.locator('table.pivot').first();
  await table.getByRole('rowheader', { name: 'EMEA' }).click({ button: 'right' });
  await page.getByRole('menuitem', { name: 'Keep only EMEA', exact: true }).click();
  await expect(table).not.toContainText('APAC');

  await page.keyboard.press('ControlOrMeta+s');
  await page.waitForTimeout(500);
  expect(saves).toEqual([]);

  // switching to Edit keeps what was explored, and saving works again
  await page.getByRole('button', { name: 'Edit' }).click();
  await page.keyboard.press('ControlOrMeta+s');
  await expect.poll(() => saves.length).toBe(1);
});

test('scheduling still works in View mode', async ({ page }) => {
  const server = await mockServer(page);
  const jobs: { jobParameters?: { name: string; stringValue: string[] }[] }[] = [];
  server.handlers.push(
    ...cubeHandlers(),
    on('GET', '/pentaho/plugin/analytics-studio/api/file', (route) => json(route, FILE)),
    on('POST', '/pentaho/plugin/scheduler-plugin/api/scheduler/job', (route) => {
      jobs.push(route.request().postDataJSON());
      return route.fulfill({ status: 200, body: 'job-1', contentType: 'text/plain' });
    }),
  );
  await page.goto(`${ORIGIN}/pentaho/api/repos/${repoId(PATH)}/xview.view`);
  await page.getByRole('button', { name: 'Schedule…' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Format').selectOption('csv');
  await expect(dialog).not.toContainText('Save the file first');
  await dialog.getByRole('button', { name: 'Create schedule' }).click();
  await expect.poll(() => jobs.length).toBe(1);
  expect(jobs[0].jobParameters?.find((p) => p.name === 'outputFormat')?.stringValue).toEqual(['csv']);
});

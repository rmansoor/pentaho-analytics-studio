/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { expect, test } from '@playwright/test';
import { ORIGIN, json, mockServer, on, repoId } from './harness';
import { cubeHandlers } from './cube';

/* CWBA-858: the format chosen in the Schedule dialog belongs to the schedule, not to the analysis. */
const PATH = '/public/Steel Wheels/Sales by territory.xview';
const FILE = {
  version: 1, kind: 'analysis', title: 'Sales by territory', catalog: 'SteelWheels', cube: 'SteelWheelsSales',
  rows: [{ level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory' }], columns: [],
  measures: [{ id: 'm1', kind: 'base', base: '[Measures].[Sales]', caption: 'Sales' }], filters: [], view: 'table',
  options: { showEmpty: false, grandTotalRows: true, grandTotalCols: false, legend: 'top', dataLabels: false, palette: 'studio', emptyCellText: '-' },
};

test('choosing CSV schedules a CSV and leaves the analysis saved', async ({ page }) => {
  const server = await mockServer(page);
  const jobs: Record<string, unknown>[] = [];
  server.handlers.push(
    ...cubeHandlers(),
    on('GET', '/pentaho/plugin/analytics-studio/api/file', (route) => json(route, FILE)),
    on('POST', '/pentaho/plugin/scheduler-plugin/api/scheduler/job', (route) => {
      jobs.push(route.request().postDataJSON());
      return route.fulfill({ status: 200, body: 'job-1', contentType: 'text/plain' });
    }),
  );
  await page.goto(`${ORIGIN}/pentaho/api/repos/${repoId(PATH)}/xview.edit`);
  await page.getByRole('button', { name: 'Schedule…' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('Save output to folder');

  await dialog.getByLabel('Format').selectOption('csv');

  await expect(dialog).not.toContainText('Save the file first');
  await expect(dialog.getByRole('button', { name: 'Create schedule' })).toBeEnabled();
  await dialog.getByRole('button', { name: 'Create schedule' }).click();

  await expect.poll(() => jobs.length).toBe(1);
  const job = jobs[0] as { outputFile?: string; jobParameters?: { name: string; stringValue: string[] }[] };
  expect(job.jobParameters?.find((p) => p.name === 'outputFormat')?.stringValue).toEqual(['csv']);
  // the file wasn't changed, so nothing asks to save it
  expect(await page.title()).not.toMatch(/^•/);
});

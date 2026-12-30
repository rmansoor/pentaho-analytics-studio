/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { expect, test } from '@playwright/test';
import { NEW_ANALYSIS, json, mockServer, on } from './harness';

/*
 * CWBA-830 in the browser with a pretend server: a new analysis starts from the data picker every Studio tool shares.
 * It lists the user's cubes and the datasets that publish one, grouped by catalog, says "Data" rather than "Cube", and
 * picking one from the keyboard opens the analysis on it. A published dataset with nothing to analyse is listed apart,
 * with why, and links to Datasets only for someone who may change it (CWBA-1039). Datasets and data sources are one
 * list, without a Datasets / All data switch, and a dataset kept out by row security says so (CWBA-1271).
 */
const OLAP = '/pentaho/plugin/analytics-studio/api/olap';
const META = {
  catalog: 'Lake', cube: 'Sales', caption: 'Sales',
  measures: [{ uniqueName: '[Measures].[Amount]', name: 'Amount', caption: 'Amount', aggregator: 'sum', calculated: false }],
  dimensions: [{ uniqueName: '[Region]', name: 'Region', caption: 'Region', type: 'OTHER', hierarchies: [{ uniqueName: '[Region]', name: 'Region', caption: 'Region', hasAll: true, levels: [
    { uniqueName: '[Region].[(All)]', name: '(All)', caption: '(All)', depth: 0, levelType: 'Regular', cardinality: 1 },
    { uniqueName: '[Region].[Region]', name: 'Region', caption: 'Region', depth: 1, levelType: 'Regular', cardinality: 3 },
  ] }] }],
};

test('a new analysis starts from the shared data picker', async ({ page }) => {
  const server = await mockServer(page);
  server.handlers.push(
    on('GET', `${OLAP}/cubes`, (route) => json(route, [{ catalog: 'SteelWheels', cube: 'SteelWheelsSales' }, { catalog: 'SampleData', cube: 'Sales' }, { catalog: 'Lake', cube: 'Sales' }])),
    on('GET', `${OLAP}/cube`, (route) => json(route, META)),
    on('GET', '/pentaho/plugin/data-access/api/v2/datasets', (route) =>
      json(route, { datasets: [
        { id: 'd1', name: 'Regional sales', published: { domainId: 'lake.xmi', catalogName: 'Lake' }, certification: { by: 'pat', at: '2026-12-01' } },
        // a table-only dataset (no measures, so nothing to analyse) can't be picked: it is listed apart, with why
        { id: 'd2', name: 'Staff list', published: { domainId: 'staff.xmi', analysis: { available: false, reason: 'NO_MEASURES' } } },
        // row security keeps a dataset out of analysis (an analysis would show every row): said so, without a link
        { id: 'd3', name: 'Retail by region', published: { domainId: 'retail.xmi', catalogName: 'Retail by region', analysis: { available: false, reason: 'ROW_SECURITY' } } },
      ] })),
    on('GET', '/pentaho/plugin/data-access/api/v2/datasets/d2/access', (route) => json(route, { canEdit: true })),
  );
  await page.goto(NEW_ANALYSIS);
  await expect(page.getByRole('heading', { name: 'New analysis' })).toBeVisible();
  const picker = page.getByRole('region', { name: 'New analysis' });
  // the certified dataset first, then all data by catalog
  await expect(picker.getByRole('option', { name: /Regional sales/ })).toHaveAttribute('aria-selected', /true|false/);
  await expect(picker.getByRole('option', { name: /Staff list/ })).toHaveCount(0);
  const apart = picker.getByTestId('unusable-dataset');
  const staff = apart.filter({ hasText: 'Staff list' });
  await expect(staff).toContainText('Nothing to analyse: its model has no measures.');
  await expect(staff.getByRole('link', { name: 'Open in Datasets' })).toHaveAttribute('href', '/pentaho/console/datasets/d2');
  expect(server.requests).toContain('GET /pentaho/plugin/data-access/api/v2/datasets/d2/access');
  const retail = apart.filter({ hasText: 'Retail by region' });
  await expect(retail).toContainText('Row security: an analysis would show every row. Use it in a report.');
  await expect(retail.getByRole('link')).toHaveCount(0);
  expect(server.requests).not.toContain('GET /pentaho/plugin/data-access/api/v2/datasets/d3/access');
  // one list: no switch; the certified dataset, then the data sources by catalog
  await expect(picker.getByRole('tab')).toHaveCount(0);
  const list = picker.getByRole('listbox');
  // the Lake cube is offered once, as the dataset that publishes it
  await expect(list.getByRole('group')).toHaveText([/^Certified datasets/, /Data sources\s*SampleData/, /^SteelWheels/]);
  await expect(page.locator('body')).not.toContainText(/\bcube\b/i);

  await picker.getByLabel('Search data').fill('steel');
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'New analysis' })).toHaveCount(0);
  expect(server.requests).toContain(`GET ${OLAP}/cube?catalog=SteelWheels&cube=SteelWheelsSales`);
});

/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { expect, test, type Locator, type Page } from '@playwright/test';
import { ORIGIN, NEW_ANALYSIS, json, mockServer, on, repoId } from './harness';
import { cubeHandlers } from './cube';

/*
 * The screenshots of the user guide (docs/user-guide.md), taken from the real app with a pretend server and cube
 * (cube.ts). Each test opens one screen, checks it shows what the guide says, and saves docs/images/analysis-*.png.
 * They rewrite docs/images, so they run only when asked: build first (npm run build), then
 * DOCS_SCREENSHOTS=1 npx playwright test -c playwright.mock.config.ts docs-screenshots
 */
test.skip(process.env.DOCS_SCREENSHOTS !== '1', 'Refreshes the user guide screenshots; set DOCS_SCREENSHOTS=1 to run.');
const IMAGES = new URL('../../../docs/images/', import.meta.url).pathname;
const PATH = '/public/Steel Wheels/Sales by territory.xview';
const OPTIONS = { showEmpty: false, grandTotalRows: true, grandTotalCols: false, legend: 'top', dataLabels: false, palette: 'studio', emptyCellText: '-', autoRefresh: true };
const SALES = { id: 'm1', kind: 'base', base: '[Measures].[Sales]', caption: 'Sales', format: { category: 'currency', decimals: 0, currencySymbol: '$' } };
const QTY = { id: 'm2', kind: 'base', base: '[Measures].[Quantity]', caption: 'Quantity' };
const TERRITORY = { level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory' };
const COUNTRY = { level: '[Markets].[Country]', hierarchy: '[Markets]', caption: 'Country' };
const YEARS = { level: '[Time].[Years]', hierarchy: '[Time]', caption: 'Years' };
const QUARTERS = { level: '[Time].[Quarters]', hierarchy: '[Time]', caption: 'Quarters' };
const BASE = {
  version: 1, kind: 'analysis', title: 'Sales by territory', catalog: 'SteelWheels', cube: 'SteelWheelsSales',
  rows: [TERRITORY], columns: [YEARS], measures: [SALES, QTY], filters: [] as unknown[], view: 'table', options: OPTIONS,
};

async function open(page: Page, file: Record<string, unknown> = {}, mode: 'edit' | 'view' = 'edit', hash = '') {
  const server = await mockServer(page);
  server.handlers.push(
    ...cubeHandlers(),
    on('GET', '/pentaho/plugin/analytics-studio/api/file', (route) => json(route, { ...BASE, ...file })),
    on('GET', '/pentaho/api/repo/files/:home:admin/tree', (route) => json(route, { file: { name: 'admin', path: '/home/admin', folder: true }, children: [
      { file: { name: 'Drafts', path: '/home/admin/Drafts', folder: true } },
      { file: { name: 'Margin by line.xview', path: '/home/admin/Margin by line.xview', folder: false } },
      { file: { name: 'Sales by territory.xview', path: '/home/admin/Sales by territory.xview', folder: false } },
    ] })),
  );
  await page.goto(`${ORIGIN}/pentaho/api/repos/${repoId(PATH)}/xview.${mode}${hash}`);
  return server;
}

/** A picture of the page; around `around` (with some of the page beside it) when given. */
async function shot(page: Page, name: string, around?: Locator[], pad = 16) {
  await page.waitForTimeout(400); // menus and dialogs fade in
  let clip: { x: number; y: number; width: number; height: number } | undefined;
  if (around?.length) {
    const boxes = (await Promise.all(around.map((l) => l.boundingBox()))).filter((b) => !!b);
    const x = Math.max(0, Math.min(...boxes.map((b) => b.x)) - pad);
    const y = Math.max(0, Math.min(...boxes.map((b) => b.y)) - pad);
    const right = Math.max(...boxes.map((b) => b.x + b.width)) + pad;
    const bottom = Math.max(...boxes.map((b) => b.y + b.height)) + pad;
    clip = { x, y, width: Math.min(1440, right) - x, height: Math.min(1000, bottom) - y };
  }
  await page.screenshot({ path: `${IMAGES}${name}.png`, clip });
}

const table = (page: Page) => page.locator('table.pivot').first();
const dialog = (page: Page) => page.getByRole('dialog');
const menu = (page: Page) => page.getByRole('menu');

test('a new analysis starts by choosing its data', async ({ page }) => {
  const server = await mockServer(page);
  server.handlers.push(...cubeHandlers(), on('GET', '/pentaho/plugin/data-access/api/v2/datasets', (route) => json(route, { datasets: [] })));
  await page.goto(NEW_ANALYSIS);
  await expect(page.getByRole('heading', { name: 'New analysis' })).toBeVisible();
  await expect(page.getByRole('option', { name: /SteelWheelsSales/ })).toBeVisible();
  await page.getByRole('option', { name: /SteelWheelsSales/ }).click();
  await shot(page, 'analysis-new');
});

test('the editor with a table', async ({ page }) => {
  await open(page);
  await expect(table(page)).toContainText('Grand total');
  await expect(page.getByText('4 rows × 6 columns')).toBeVisible();
  await shot(page, 'analysis-table');
});

test('an empty analysis says how to start', async ({ page }) => {
  await open(page, { rows: [], columns: [], measures: [] });
  await expect(page.getByText('Build your analysis')).toBeVisible();
  await shot(page, 'analysis-empty');
});

test('a level’s menu', async ({ page }) => {
  await open(page, { rows: [TERRITORY, COUNTRY] });
  await table(page).getByRole('columnheader', { name: 'Territory' }).click();
  await expect(menu(page)).toContainText('Show subtotals');
  await shot(page, 'analysis-level-menu', [table(page).getByRole('columnheader', { name: 'Territory' }), menu(page)]);
});

test('a measure’s menu', async ({ page }) => {
  await open(page, { columns: [] });
  await table(page).getByRole('columnheader', { name: 'Sales' }).click();
  await menu(page).getByRole('menuitem', { name: 'Add derived measure' }).hover();
  await expect(page.getByRole('menuitem', { name: '% of, rank, running sum…' })).toBeVisible();
  await shot(page, 'analysis-measure-menu', [table(page).getByRole('columnheader', { name: 'Sales' }), ...(await page.getByRole('menu').all())]);
});

test('a member’s menu: keep, exclude and drill down', async ({ page }) => {
  await open(page, { columns: [] });
  const emea = table(page).getByRole('rowheader', { name: 'EMEA' });
  await emea.click({ button: 'right' });
  await expect(menu(page)).toContainText('Drill down to Country');
  await shot(page, 'analysis-member-menu', [emea, menu(page)]);
});

test('subtotals', async ({ page }) => {
  await open(page, { rows: [{ ...TERRITORY, showSubtotals: true }, COUNTRY], columns: [] });
  await expect(table(page)).toContainText('EMEA total');
  await shot(page, 'analysis-subtotals', [table(page)]);
});

test('show details of a number', async ({ page }) => {
  await open(page, { columns: [] });
  const cell = table(page).getByRole('row', { name: /EMEA/ }).getByRole('cell').first();
  await cell.click({ button: 'right' });
  await expect(menu(page)).toContainText('Show details (drill-through)');
  await shot(page, 'analysis-cell-menu', [cell, menu(page)], 24);
  await menu(page).getByRole('menuitem', { name: 'Show details (drill-through)' }).click();
  await expect(dialog(page)).toContainText('24 rows');
  await shot(page, 'analysis-details', [dialog(page)]);
});

test('the filter dialog', async ({ page }) => {
  await open(page, { columns: [] });
  await table(page).getByRole('columnheader', { name: 'Territory' }).click();
  await menu(page).getByRole('menuitem', { name: 'Filter…' }).click();
  await dialog(page).getByText('EMEA').click();
  await dialog(page).getByText('NA', { exact: true }).click();
  await expect(dialog(page)).toContainText('2 selected');
  await shot(page, 'analysis-filter-values', [dialog(page)]);
  await dialog(page).getByRole('tab', { name: 'Top / bottom N' }).click();
  await shot(page, 'analysis-filter-top', [dialog(page)]);
  await dialog(page).getByRole('tab', { name: 'Measure condition' }).click();
  await dialog(page).getByLabel('Value').fill('1000000');
  await shot(page, 'analysis-filter-measure', [dialog(page)]);
  await dialog(page).getByRole('tab', { name: 'First / last N' }).click();
  await shot(page, 'analysis-filter-last', [dialog(page)]);
});

test('a date filter relative to today', async ({ page }) => {
  await open(page, { rows: [YEARS, QUARTERS], columns: [] });
  await table(page).getByRole('columnheader', { name: 'Quarters' }).click();
  await menu(page).getByRole('menuitem', { name: 'Filter…' }).click();
  await dialog(page).getByRole('tab', { name: 'Relative to today' }).click();
  await expect(dialog(page)).toContainText('Uses the cube’s date format');
  await shot(page, 'analysis-filter-relative', [dialog(page)]);
});

test('filters in the layout and above the result', async ({ page }) => {
  await open(page, {
    filters: [
      { id: 'f1', kind: 'members', mode: 'include', level: '[Time].[Years]', hierarchy: '[Time]', caption: 'Years', members: [{ u: '[Time].[2004]', c: '2004' }] },
      { id: 'f2', kind: 'topN', mode: 'top', count: 3, measure: '[Measures].[Sales]', level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory' },
    ],
    columns: [],
  });
  await expect(page.getByText('Top 3 Territory by Sales').first()).toBeVisible();
  await shot(page, 'analysis-filters');
});

test('report options', async ({ page }) => {
  await open(page, { rows: [TERRITORY, COUNTRY] });
  await page.getByRole('button', { name: 'More actions' }).click();
  await menu(page).getByRole('menuitem', { name: 'Report options…' }).click();
  await expect(dialog(page)).toContainText('Charts: small multiples by');
  await shot(page, 'analysis-options', [dialog(page)]);
});

test('a calculated measure', async ({ page }) => {
  await open(page, { columns: [] });
  await page.getByRole('button', { name: 'More actions' }).click();
  await menu(page).getByRole('menuitem', { name: 'New calculated measure…' }).click();
  await dialog(page).getByLabel('Name').fill('Price per unit');
  await dialog(page).locator('textarea').fill('[Measures].[Sales] / [Measures].[Quantity]');
  await shot(page, 'analysis-calc', [dialog(page)]);
  await dialog(page).getByRole('button', { name: 'Add measure' }).click();
  await expect(table(page).getByRole('columnheader', { name: 'Price per unit' })).toBeVisible();
});

test('derived and trend measures', async ({ page }) => {
  await open(page, { rows: [YEARS, QUARTERS], columns: [], measures: [SALES] });
  const sales = table(page).getByRole('columnheader', { name: 'Sales' });
  await sales.click();
  await menu(page).getByRole('menuitem', { name: 'Add derived measure' }).hover();
  await page.getByRole('menuitem', { name: '% of, rank, running sum…' }).click();
  await expect(dialog(page)).toContainText('Rank by Sales');
  await shot(page, 'analysis-derived', [dialog(page)]);
  await dialog(page).getByRole('button', { name: 'Cancel' }).click();
  await sales.click();
  await menu(page).getByRole('menuitem', { name: 'Add derived measure' }).hover();
  await page.getByRole('menuitem', { name: 'Trend measure…' }).click();
  await expect(dialog(page)).toContainText('Period level');
  await shot(page, 'analysis-trend-measure', [dialog(page)]);
});

test('name and format', async ({ page }) => {
  await open(page, { columns: [] });
  await table(page).getByRole('columnheader', { name: 'Sales' }).click();
  await menu(page).getByRole('menuitem', { name: 'Name and format…' }).click();
  await expect(dialog(page)).toContainText('Totals to show');
  await shot(page, 'analysis-format', [dialog(page)]);
});

test('chart types and a chart', async ({ page }) => {
  await open(page, { columns: [], measures: [SALES] });
  await page.getByRole('button', { name: 'Chart' }).click();
  await expect(page.getByRole('radio', { name: 'Waterfall' })).toBeVisible();
  await shot(page, 'analysis-chart-types', [page.getByRole('dialog').or(page.locator('[data-radix-popper-content-wrapper]')).first()]);
  await page.getByRole('radio', { name: 'Column', exact: true }).click();
  await expect(page.getByText('X-axis (rows)')).toBeVisible();
  await page.waitForTimeout(800);
  await shot(page, 'analysis-chart');
});

test('a chart that needs sums', async ({ page }) => {
  await open(page, { columns: [], measures: [{ id: 'm3', kind: 'base', base: '[Measures].[Average price]', caption: 'Average price' }] });
  await page.getByRole('button', { name: 'Chart' }).click();
  await expect(page.getByRole('radio', { name: '100% stacked column' })).toBeDisabled();
  await shot(page, 'analysis-chart-needs-sums', [page.locator('[data-radix-popper-content-wrapper]').first()]);
});

test('the export menu', async ({ page }) => {
  await open(page, { columns: [] });
  await page.getByRole('button', { name: 'Export' }).click();
  await expect(menu(page)).toContainText('CSV, plain rows only');
  await shot(page, 'analysis-export', [page.getByRole('button', { name: 'Export' }), menu(page)]);
});

test('asking viewers to choose a filter', async ({ page }) => {
  await open(page, { columns: [], filters: [{ id: 'territory', kind: 'members', mode: 'include', level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory', members: [{ u: '[Markets].[EMEA]', c: 'EMEA' }, { u: '[Markets].[NA]', c: 'NA' }] }] });
  await page.getByRole('button', { name: 'Territory is EMEA, NA options' }).click();
  await menu(page).getByRole('menuitem', { name: 'Ask viewers…' }).click();
  await expect(dialog(page)).toContainText('Viewers can choose several');
  await shot(page, 'analysis-ask-viewers', [dialog(page)]);
});

test('conditional formatting', async ({ page }) => {
  await open(page, { columns: [], rows: [TERRITORY, COUNTRY], measures: [{ ...SALES, conditional: 'bar-blue' }, { ...QTY, conditional: 'scale-gyr' }] });
  await expect(table(page)).toContainText('Grand total');
  await shot(page, 'analysis-conditional', [table(page)]);
});

test('view mode with a prompt', async ({ page }) => {
  await open(page, { columns: [], filters: [{ id: 'territory', kind: 'members', mode: 'include', level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory', members: [{ u: '[Markets].[EMEA]', c: 'EMEA' }, { u: '[Markets].[NA]', c: 'NA' }], prompt: { label: 'Territory', multi: true } }] }, 'view');
  const region = page.getByRole('region', { name: 'Prompts' });
  await region.getByRole('button', { name: 'Territory' }).click();
  await expect(page.getByRole('listbox', { name: 'Territory members' })).toBeVisible();
  await expect(table(page)).toContainText('EMEA');
  await page.waitForTimeout(400);
  await page.screenshot({ path: `${IMAGES}analysis-view-prompt.png`, clip: { x: 0, y: 0, width: 720, height: 330 } });
});

test('scheduling', async ({ page }) => {
  await open(page, { columns: [] });
  await page.getByRole('button', { name: 'Schedule…' }).click();
  await expect(dialog(page)).toContainText('Save output to folder');
  await shot(page, 'analysis-schedule', [dialog(page)]);
});

test('save as', async ({ page }) => {
  await open(page, { columns: [] });
  await page.getByRole('button', { name: 'Save as…' }).click();
  await expect(dialog(page)).toContainText('File name');
  await page.getByRole('button', { name: 'Home' }).click().catch(() => {});
  await page.waitForTimeout(500);
  await shot(page, 'analysis-save-as', [dialog(page)]);
});

test('without Create Content: explore only', async ({ page }) => {
  const server = await mockServer(page);
  server.handlers.push(
    on('GET', '/pentaho/api/authorization/action/isauthorized', (route) => route.fulfill({ body: 'false', contentType: 'text/plain' })),
    ...cubeHandlers(),
    on('GET', '/pentaho/plugin/analytics-studio/api/file', (route) => json(route, { ...BASE, columns: [] })),
  );
  await page.goto(`${ORIGIN}/pentaho/api/repos/${repoId(PATH)}/xview.edit`);
  await expect(page.getByText('Explore only')).toBeVisible();
  await shot(page, 'analysis-explore-only', [page.locator('header').first()], 0);
});

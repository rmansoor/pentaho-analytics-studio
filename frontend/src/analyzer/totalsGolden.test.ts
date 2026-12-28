/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { expect, it } from 'vitest';
import { buildMdx } from '@studio/common/lib/mdx';
import { buildPivot } from '@studio/common/lib/pivot';
import { pivotLayout } from '@studio/common/lib/pivotLayout';
import { totalsQueries } from '@studio/common/lib/totals';
import { levelIndex } from '@studio/common/analyzer/fields';
import type { AnalysisSpec, CellSetJson, CubeMeta } from '@studio/common/lib/types';

/*
 * CWBA-406: the totals on screen are the cube's own. TotalsGoldenTest.java runs the queries below on a real Mondrian
 * and records its answers, and the truth read from the cube separately. Here: the browser builds those same queries,
 * and the pivot it lays out from the answers shows the truth. UPDATE_GOLDEN=1 writes the queries instead.
 */
const node = (globalThis as unknown as { process: { env: Record<string, string | undefined>; cwd(): string } }).process;
const GOLDEN = `${node.cwd()}/../backend/src/test/resources/totals-golden.json`;
type Fs = { readFileSync(path: string, encoding: string): string; writeFileSync(path: string, text: string): void };
interface Case {
  name: string;
  spec: AnalysisSpec;
  queries?: string[];
  results: CellSetJson[];
  rows: Record<string, string>;
  cols: Record<string, string>;
  truth: Record<string, number | null>;
  /** The measures the truth applies to (all four unless said). */
  measures?: string[];
  /** The table on screen, which the server's PDF and CSV show too (CWBA-449): SavedAnalysisRunTest.java. */
  layout?: unknown;
}

const { readFileSync, writeFileSync } = (await import(/* @vite-ignore */ 'node:fs' as string)) as Fs;
const golden = JSON.parse(readFileSync(GOLDEN, 'utf8')) as { meta: Record<string, CubeMeta>; cases: Case[] };

const plan = (c: Case) => {
  const meta = golden.meta[c.spec.cube];
  const index = levelIndex(meta);
  const depthOf = (l: string) => index.get(l)?.level.depth ?? 0;
  const totals = totalsQueries(c.spec, meta, depthOf);
  return { meta, depthOf, totals, queries: [buildMdx(c.spec, meta.cube, depthOf, meta).mdx, ...totals.map((q) => q.mdx ?? '')] };
};

const pivotOf = (c: Case) => {
  const { meta, depthOf, totals } = plan(c);
  return buildPivot(c.spec, c.results[0], depthOf, { meta, queries: totals, results: c.results.slice(1) });
};
const layoutOf = (c: Case) => JSON.parse(JSON.stringify(pivotLayout(pivotOf(c), c.spec.options.emptyCellText))) as unknown;

if (node.env.UPDATE_GOLDEN) {
  for (const c of golden.cases) Object.assign(c, { queries: plan(c).queries }, c.results ? { layout: layoutOf(c) } : {});
  writeFileSync(GOLDEN, JSON.stringify(golden, null, 2) + '\n');
}

/** The pivot's cell for "row|column|measure". */
const cell = (p: ReturnType<typeof pivotOf>, row: string, col: string, measure: string) => {
  const r = p.rows.find((x) => x.kind !== 'data' && x.headers.some((h) => h.caption === row));
  const c = p.columns.findIndex((x) => x.measure.caption === measure && (x.path[0]?.caption ?? '') === col);
  expect(r, `row ${row}`).toBeDefined();
  expect(c, `column ${col} ${measure}`).toBeGreaterThanOrEqual(0);
  return r!.values[c];
};

for (const c of golden.cases) {
  it(c.name, () => {
    expect(plan(c).queries).toEqual(c.queries);
    expect(layoutOf(c)).toEqual(c.layout);
    const p = pivotOf(c);
    const totalRows = p.rows.filter((r) => r.kind !== 'data').map((r) => r.headers.find((h) => / total$/.test(h.caption))?.caption);
    expect([...totalRows].sort()).toEqual(Object.keys(c.rows).sort());
    expect(Object.keys(c.truth)).toHaveLength(Object.keys(c.rows).length * Object.keys(c.cols).length * 4);
    for (const [key, value] of Object.entries(c.truth)) {
      const [row, col, measure] = key.split('|');
      if (c.measures && !c.measures.includes(measure)) continue;
      const check = (shown: number | null, what: string) => (value === null ? expect(shown, what).toBeNull() : expect(shown, what).toBeCloseTo(value, 9));
      check(cell(p, row, col, measure), key);
      if (measure === 'Margin') check(cell(p, row, col, 'Calc'), `${key} as a calculated measure of the report`);
    }
  });
}

it('total columns of data rows, shares, trends and ranks', () => {
  const p = pivotOf(golden.cases[0]);
  const at = (row: number, col: string, m: string) => p.rows[row].values[p.columns.findIndex((x) => x.measure.caption === m && x.path[0].caption === col)];
  // France: buyers 1 and 2 in 2003, 1 again in 2004
  expect([at(0, '2003', 'Buyers'), at(0, '2004', 'Buyers'), at(0, 'Total', 'Buyers')]).toEqual([2, 1, 2]);
  expect(at(0, 'Total', 'Average')).toBeCloseTo(150, 9);
  // shares of a subtotal are its amount over the whole report's, and the grand total's is 1
  expect(cell(p, 'EMEA total', 'Total', 'Share')).toBeCloseTo(1050 / 1950, 9);
  expect(cell(p, 'Grand total', 'Total', 'Share')).toBeCloseTo(1, 9);
  // EMEA sold 230 the year before 2004; there is no year before both years
  expect(cell(p, 'EMEA total', '2004', 'Previous')).toBeCloseTo(230, 9);
  expect(cell(p, 'EMEA total', 'Total', 'Previous')).toBeNull();
  for (const row of ['EMEA total', 'Grand total']) for (const col of ['2003', 'Total']) expect(cell(p, row, col, 'Rank')).toBeNull();
});

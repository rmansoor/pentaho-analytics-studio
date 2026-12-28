/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { expect, it } from 'vitest';
import { analysisExec } from '@studio/common/analyzer/exec';
import { levelIndex } from '@studio/common/analyzer/fields';
import { detailsPlan, detailsQuery } from '@studio/common/lib/details';
import type { AnalysisSpec, CellSetJson, CubeMeta, OlapMember } from '@studio/common/lib/types';
import { exportRequest, type PromptValues } from './prompts';

/*
 * CWBA-408: Show details and the server's PDF follow what the viewer sees. details-golden.json holds reports, the cell
 * clicked or the choices made, and the rows worked out by hand. Here: the browser builds the queries and requests in
 * it. DetailsGoldenTest.java runs them on a real Mondrian and checks the rows. UPDATE_GOLDEN=1 writes them instead
 * (twice, with the Java test's -Dupdate.golden=true in between: a query needs the members looked up before it).
 */
const node = (globalThis as unknown as { process: { env: Record<string, string | undefined>; cwd(): string } }).process;
const RESOURCES = `${node.cwd()}/../backend/src/test/resources`;
type Fs = { readFileSync(path: string, encoding: string): string; writeFileSync(path: string, text: string): void };
interface Golden {
  cases: { name: string; spec: AnalysisSpec; at: OlapMember[]; rows: number[]; lookups?: string[]; found?: CellSetJson[]; query?: string | null }[];
  exports: { name: string; spec: AnalysisSpec; choices: PromptValues; request?: unknown }[];
}

const { readFileSync, writeFileSync } = (await import(/* @vite-ignore */ 'node:fs' as string)) as Fs;
const golden = JSON.parse(readFileSync(`${RESOURCES}/details-golden.json`, 'utf8')) as Golden;
const metas = (JSON.parse(readFileSync(`${RESOURCES}/totals-golden.json`, 'utf8')) as { meta: Record<string, CubeMeta> }).meta;

const build = async (c: Golden['cases'][number]) => {
  const meta = metas[c.spec.cube];
  const index = levelIndex(meta);
  const plan = detailsPlan(c.spec, meta, (l) => index.get(l)?.level.depth ?? 0, c.spec.measures[0].base!, c.at);
  const lookups = plan.parts.flatMap((p) => (p.lookup ? [p.lookup] : []));
  const found = [...(c.found ?? [])];
  const q = found.length === lookups.length ? await detailsQuery(plan, async () => found.shift()!) : null;
  return { lookups, query: q?.mdx ?? null, leftOut: q?.leftOut };
};
// through JSON, as it travels
const request = (c: Golden['exports'][number]) => JSON.parse(JSON.stringify(exportRequest(c.spec, c.choices, (s) => analysisExec(s, metas[s.cube])))) as unknown;

if (node.env.UPDATE_GOLDEN) {
  for (const c of golden.cases) {
    const { lookups, query } = await build(c);
    Object.assign(c, { lookups, query });
  }
  for (const c of golden.exports) c.request = request(c);
  writeFileSync(`${RESOURCES}/details-golden.json`, JSON.stringify(golden, null, 2) + '\n');
}

for (const c of golden.cases) {
  it(`details: ${c.name}`, async () => {
    expect(c.query).toBeTruthy();
    expect(await build(c)).toEqual({ lookups: c.lookups, query: c.query, leftOut: [] });
  });
}
for (const c of golden.exports) it(`export: ${c.name}`, () => expect(request(c)).toEqual(c.request));

/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { analysisExec, QUERY_BUILD } from '@studio/common/analyzer/exec';
import type { AnalysisSpec, CubeMeta } from '@studio/common/lib/types';
import { useFileDocument } from '@studio/common/lib/useFile';

/*
 * CWBA-446: saved queries now say how they were built. Files from before (old-exec.json: the queries the version before
 * CWBA-409 saved) open as they are, and nothing is written until the user saves.
 */
const repo = vi.hoisted(() => ({ readJsonFile: vi.fn(), saveFile: vi.fn() }));
vi.mock('@studio/common/lib/repo', async (load) => ({ ...(await load<object>()), ...repo }));
(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

const RESOURCES = `${(globalThis as unknown as { process: { cwd(): string } }).process.cwd()}/../backend/src/test/resources`;
const { readFileSync } = (await import(/* @vite-ignore */ 'node:fs' as string)) as { readFileSync(path: string, encoding: string): string };
const read = (name: string) => JSON.parse(readFileSync(`${RESOURCES}/${name}`, 'utf8'));
const golden = read('totals-golden.json') as { meta: Record<string, CubeMeta>; cases: { name: string; spec: AnalysisSpec }[] };
const old = (read('old-exec.json') as { exec: Record<string, AnalysisSpec['exec']> }).exec;
const cases = golden.cases.filter((c) => old[c.name]);

let file: ReturnType<typeof useFileDocument<AnalysisSpec>>;
function Editor() {
  file = useFileDocument<AnalysisSpec>('analysis', '/public/old.xview');
  return null;
}
let unmount = () => {};
beforeEach(() => void repo.saveFile.mockReset().mockResolvedValue(undefined));
afterEach(() => act(() => unmount()));

it('has files to check', () => expect(cases).toHaveLength(Object.keys(old).length));

for (const c of cases) {
  it(`opens unchanged: ${c.name}`, async () => {
    const saved: AnalysisSpec = { ...c.spec, exec: old[c.name] };
    expect(saved.exec).not.toHaveProperty('build');
    repo.readJsonFile.mockResolvedValue(structuredClone(saved));
    const root = createRoot(document.createElement('div'));
    unmount = () => root.unmount();
    await act(async () => root.render(<Editor />));

    expect(file.loadError).toBeNull();
    expect(file.doc.value).toEqual(saved);
    expect(file.dirty).toBe(false);
    expect(repo.saveFile).not.toHaveBeenCalled();

    // saving keeps the definition and renews the query
    const meta = golden.meta[c.spec.cube];
    act(() => file.setPrepare((s) => ({ ...s, exec: analysisExec(s, meta) })));
    await act(async () => file.saveTo('/public/old.xview'));
    const { exec, ...definition } = JSON.parse(repo.saveFile.mock.calls[0][1]) as AnalysisSpec;
    expect(definition).toEqual(JSON.parse(JSON.stringify(c.spec)));
    expect(exec?.build).toBe(QUERY_BUILD);
  });
}

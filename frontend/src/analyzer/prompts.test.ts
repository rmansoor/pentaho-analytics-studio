/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { describe, expect, it } from 'vitest';
import { newSpec } from '@studio/common/analyzer/fields';
import type { AnalysisSpec, OlapFilter } from '@studio/common/lib/types';
import { applyPrompts, changedValues, currentMembers, exportRequest, isMemberName, labelName, promptFilters, readPromptValues, writePromptValues } from './prompts';

const EMEA = { u: '[Markets].[EMEA]', c: 'EMEA' };
const APAC = { u: '[Markets].[APAC]', c: 'APAC' };
const spec = {
  catalog: 'SteelWheels', cube: 'SteelWheelsSales', rows: [], columns: [], measures: [],
  filters: [
    { id: 'f1', kind: 'members', mode: 'include', level: '[Markets].[Territory]', hierarchy: '[Markets]', caption: 'Territory', members: [EMEA], prompt: { label: 'Territory', multi: false } },
    { id: 'f2', kind: 'members', mode: 'include', level: '[Product].[Line]', hierarchy: '[Product]', caption: 'Line', members: [{ u: '[Product].[Classic Cars]', c: 'Classic Cars' }], prompt: { label: 'Product Line', multi: true } },
    { id: 'f3', kind: 'members', mode: 'include', level: '[Time].[Years]', hierarchy: '[Time]', caption: 'Years', members: [{ u: '[Time].[2004]', c: '2004' }] },
  ],
} as unknown as AnalysisSpec;

describe('analysis prompts (CWBA-202)', () => {
  it('finds the filters viewers choose, and applies their choices', () => {
    expect(promptFilters(spec).map((f) => f.id)).toEqual(['f1', 'f2']);
    const out = applyPrompts(spec, { f1: [APAC, EMEA], f2: [] });
    expect(out.filters.map((f) => f.id)).toEqual(['f1', 'f3']); // All removes the filter
    expect((out.filters[0] as { members: unknown[] }).members).toEqual([APAC]); // single choice keeps one
    expect(applyPrompts(spec, {})).toBe(spec);
    expect(currentMembers(promptFilters(spec)[0], {})).toEqual([EMEA]);
  });

  it('reads choices from a link by id or label, checking every member name', () => {
    const { values, ignored } = readPromptValues('#f.f1=[Markets].[APAC]&f.product-line=[Product].[Planes]&f.product-line=[Product].[Ships]||Ships!&f.f3=[Time].[2005]', spec);
    expect(values).toEqual({ f1: [APAC], f2: [{ u: '[Product].[Planes]', c: 'Planes' }, { u: '[Product].[Ships]', c: 'Ships!' }] });
    expect(ignored).toBe(0); // f3 isn't a prompt: not read
    // ignored values leave the prompt at its default; an empty value means All
    const bad = readPromptValues('#f.f1=[Time].[2005]&f.f1=[Markets].[EMEA]%5D;DROP', spec);
    expect(bad.ignored).toBe(2);
    expect(bad.values).toEqual({});
    expect(readPromptValues('#f.territory=', spec).values).toEqual({ f1: [] });
    expect(readPromptValues('#f.f1=[Time].[2005]&f.f1=[Markets].[APAC]', spec)).toEqual({ values: { f1: [APAC] }, ignored: 1 });
    expect(isMemberName('[Markets].[EMEA]')).toBe(true);
    expect(isMemberName('[Time].[Years].&[2004]')).toBe(true);
    expect(isMemberName('[a]]b].[c]')).toBe(true);
    expect(isMemberName('[a] OR 1=1')).toBe(false);
    expect(labelName('Product Line')).toBe('product-line');
  });

  it('writes only the choices that differ from the saved members, keeping other hash keys', () => {
    expect(changedValues(spec, { f1: [EMEA], f2: [] })).toEqual({ f2: [] });
    expect(writePromptValues('#mode=view&f.old=x', { f1: [APAC], f2: [] })).toBe('#mode=view&f.f1=[Markets].[APAC]&f.f2=');
    expect(writePromptValues('#f.f1=x', {})).toBe('');
    expect(writePromptValues('', { f1: [{ u: '[Markets].[EMEA]', c: 'Europe' }] })).toBe('#f.f1=[Markets].[EMEA]||Europe');
  });
});

describe('exportRequest (CWBA-408)', () => {
  const ask = (id: string, level: string, multi: boolean): OlapFilter => ({ id, kind: 'members', mode: 'include', level, hierarchy: level.slice(0, level.indexOf('.')), caption: id, members: [{ u: `${level.slice(0, level.indexOf('.'))}.[Saved]`, c: 'Saved' }], prompt: { label: id, multi } });
  const s = { ...newSpec('c', 'Sales'), filters: [ask('one', '[Markets].[Territory]', false), ask('many', '[Product].[Line]', true)] };
  const v = (...u: string[]) => u.map((x) => ({ u: x, c: x }));
  const exec = (x: AnalysisSpec) => ({ mdx: x.filters.map((f) => f.id).join(), measureCaptions: {} });

  it('sends the document as saved, with the viewer’s choices beside it', () => {
    const r = exportRequest(s, { one: v('[Markets].[APAC]', '[Markets].[NA]'), many: v('[Product].[Cars]', '[Product].[Ships]') }, exec);
    expect(r.file.filters).toEqual(s.filters);
    expect(r.file.exec?.mdx).toBe('one,many');
    expect(r.choices).toEqual({ one: v('[Markets].[APAC]'), many: v('[Product].[Cars]', '[Product].[Ships]') });
  });

  it('leaves a prompt set to All out of the query, and says so', () => {
    const r = exportRequest(s, { one: [] }, exec);
    expect(r.file.exec?.mdx).toBe('many');
    expect(r.choices).toEqual({ one: [] });
  });

  it('sends no choices for values that are not a prompt’s', () => {
    expect(exportRequest(s, { other: v('[Markets].[APAC]') }, exec).choices).toEqual({});
  });
});

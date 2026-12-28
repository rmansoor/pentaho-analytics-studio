/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import type { AnalysisSpec, OlapFilter, ParamValue } from '@studio/common/lib/types';

/**
 * Prompts (CWBA-202): member filters an author marks "Ask viewers". In view mode the viewer chooses their members;
 * the saved members are the default. Choices live in the address as `f.<prompt>=<member unique name>` (repeated for
 * several, empty for All), the same form dashboards use, so a link (or a dashboard's click, CWBA-155) can open the
 * analysis filtered. A prompt is named by its filter id; a name made from its label also works ("Territory" →
 * territory), so a dashboard can pass a filter of the same name.
 */

export type MemberFilter = Extract<OlapFilter, { kind: 'members' }>;
export type PromptFilter = MemberFilter & { prompt: { label: string; multi: boolean } };

/** Viewer choices by filter id; absent means the saved members, [] means All. */
export type PromptValues = Record<string, ParamValue[]>;

export const PREFIX = 'f.';

export const isPrompt = (f: OlapFilter): f is PromptFilter => f.kind === 'members' && !!f.prompt;
export const promptFilters = (spec: AnalysisSpec): PromptFilter[] => spec.filters.filter(isPrompt);

/** "Product Line" → product-line: the name a dashboard can pass a value under. */
export const labelName = (label: string) => label.trim().toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');

/** A well-formed member unique name: [a].[b]… with ]] escapes; anything else could reach MDX. */
export const isMemberName = (u: string) => /^(\[(?:[^\]]|\]\])+\])(\.(\[(?:[^\]]|\]\])+\]|&\[(?:[^\]]|\]\])+\]))*$/.test(u);

const lastSegment = (u: string) => /\[((?:[^\]]|\]\])*)\]$/.exec(u)?.[1].replace(/]]/g, ']') ?? u;

/**
 * The analysis as the viewer sees it: each prompt with the viewer's members, or removed for All. An "exclude"
 * prompt keeps its mode: the viewer chooses what to leave out.
 */
export function applyPrompts(spec: AnalysisSpec, values: PromptValues): AnalysisSpec {
  if (!Object.keys(values).length) return spec;
  const filters = spec.filters.flatMap((f): OlapFilter[] => {
    if (!isPrompt(f) || !(f.id in values)) return [f];
    const v = values[f.id];
    return v.length ? [{ ...f, members: f.prompt.multi ? v : v.slice(0, 1) }] : [];
  });
  return { ...spec, filters };
}

/** The prompt choices a link names, checked: well-formed members of the prompt's own hierarchy only. */
export function readPromptValues(hash: string, spec: AnalysisSpec): { values: PromptValues; ignored: number } {
  const hs = new URLSearchParams(hash.replace(/^#/, ''));
  const byName = new Map<string, PromptFilter>();
  for (const f of promptFilters(spec)) {
    byName.set(f.id, f);
    const n = labelName(f.prompt.label);
    if (n && !byName.has(n)) byName.set(n, f);
  }
  const values: PromptValues = {};
  let ignored = 0;
  for (const [k, raw] of hs) {
    if (!k.startsWith(PREFIX)) continue;
    const f = byName.get(k.slice(PREFIX.length));
    if (!f) continue;
    if (raw === '') {
      values[f.id] = values[f.id] ?? []; // All
      continue;
    }
    const [u, c] = raw.split('||');
    // a value that isn't one of the prompt's members is ignored: it neither sets the prompt nor turns it to All
    if (!isMemberName(u) || !u.startsWith(`${f.hierarchy}.`)) {
      ignored++;
      continue;
    }
    const list = values[f.id] ?? (values[f.id] = []);
    if (!list.some((x) => x.u === u)) list.push({ u, c: c || lastSegment(u) });
  }
  for (const f of promptFilters(spec)) if (values[f.id] && !f.prompt.multi) values[f.id] = values[f.id].slice(0, 1);
  return { values, ignored };
}

/** The address with these choices in place of any earlier ones; other hash keys stay. */
export function writePromptValues(hash: string, values: PromptValues): string {
  const hs = new URLSearchParams(hash.replace(/^#/, ''));
  for (const k of [...hs.keys()]) if (k.startsWith(PREFIX)) hs.delete(k);
  for (const [id, vals] of Object.entries(values)) {
    if (!vals.length) hs.append(PREFIX + id, '');
    else for (const v of vals) hs.append(PREFIX + id, v.c === lastSegment(v.u) ? v.u : `${v.u}||${v.c}`);
  }
  const s = hs.toString().replace(/%5B/gi, '[').replace(/%5D/gi, ']').replace(/%7C/gi, '|');
  return s ? `#${s}` : '';
}

/**
 * What a server export of the analysis needs to match the screen (CWBA-408): the document and the viewer's choices by
 * filter id, which the server checks and puts into the query. A prompt set to All isn't in the query at all, as on
 * screen: a filter for every member isn't the same where a hierarchy has no All member.
 */
export function exportRequest(spec: AnalysisSpec, values: PromptValues, exec: (s: AnalysisSpec) => AnalysisSpec['exec']): { file: AnalysisSpec; choices: PromptValues } {
  const choices: PromptValues = {};
  for (const f of promptFilters(spec)) if (values[f.id]) choices[f.id] = f.prompt.multi ? values[f.id] : values[f.id].slice(0, 1);
  const all = Object.fromEntries(Object.entries(choices).filter(([, v]) => !v.length));
  return { file: { ...spec, exec: exec(applyPrompts(spec, all)) }, choices };
}

/** A prompt's current members: the viewer's, else the saved default. */
export const currentMembers = (f: PromptFilter, values: PromptValues): ParamValue[] => values[f.id] ?? f.members;

/** Choices that differ from the saved defaults: what goes in the address. */
export function changedValues(spec: AnalysisSpec, values: PromptValues): PromptValues {
  const out: PromptValues = {};
  for (const f of promptFilters(spec)) {
    const v = values[f.id];
    if (!v) continue;
    const same = v.length === f.members.length && v.every((m, i) => m.u === f.members[i].u);
    if (!same) out[f.id] = v;
  }
  return out;
}

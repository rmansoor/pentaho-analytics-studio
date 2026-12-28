/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import type { Route } from '@playwright/test';
import { json, on, type Handler } from './harness';

/*
 * A small pretend cube for the docs screenshots (docs-screenshots.spec.ts): sales by territory and country, and by
 * year, quarter and month. It answers the MDX the analysis sends with a tiny evaluator that knows only what Studio
 * Analysis writes for these screens (sets, CrossJoin, Order, Head/Tail, TopCount, named sets, the slicer and
 * calculated measures made of + - * /). Anything else counts as "no filter", which is enough for a picture.
 */
export const OLAP = '/pentaho/plugin/analytics-studio/api/olap';

interface Member { u: string; c: string; l: string; h: string; d: number; k?: boolean; key?: string }

const lvl = (h: string, name: string, depth: number, card: number, extra = {}) => ({ uniqueName: `${h}.[${name}]`, name, caption: name, depth, levelType: depth ? 'Regular' : 'All', cardinality: card, ...extra });

export const META = {
  catalog: 'SteelWheels',
  cube: 'SteelWheelsSales',
  caption: 'SteelWheelsSales',
  measures: [
    { uniqueName: '[Measures].[Sales]', name: 'Sales', caption: 'Sales', aggregator: 'SUM', calculated: false },
    { uniqueName: '[Measures].[Quantity]', name: 'Quantity', caption: 'Quantity', aggregator: 'SUM', calculated: false },
    { uniqueName: '[Measures].[Average price]', name: 'Average price', caption: 'Average price', aggregator: 'AVG', calculated: false },
  ],
  dimensions: [
    { uniqueName: '[Markets]', name: 'Markets', caption: 'Markets', type: 'OTHER', hierarchies: [{ uniqueName: '[Markets]', name: 'Markets', caption: 'Markets', hasAll: true, allMember: '[Markets].[All Markets]', levels: [lvl('[Markets]', 'Territory', 1, 4), lvl('[Markets]', 'Country', 2, 9)] }] },
    { uniqueName: '[Product]', name: 'Product', caption: 'Product', type: 'OTHER', hierarchies: [{ uniqueName: '[Product]', name: 'Product', caption: 'Product', hasAll: true, allMember: '[Product].[All Products]', levels: [lvl('[Product]', 'Line', 1, 4)] }] },
    { uniqueName: '[Time]', name: 'Time', caption: 'Time', type: 'TIME', hierarchies: [{ uniqueName: '[Time]', name: 'Time', caption: 'Time', hasAll: true, allMember: '[Time].[All Years]', levels: [lvl('[Time]', 'Years', 1, 3, { dateFormat: '[yyyy]' }), lvl('[Time]', 'Quarters', 2, 12, { dateFormat: "[yyyy].['QTR'q]" }), lvl('[Time]', 'Months', 3, 36, { dateFormat: "[yyyy].['QTR'q].[MMM]" })] }] },
  ],
};

// ---------- members ----------
const members: Member[] = [];
const add = (h: string, l: string, d: number, path: string[], k = false) => {
  const u = `${h}.${path.map((p) => `[${p}]`).join('.')}`;
  members.push({ u, c: path[path.length - 1], l: `${h}.[${l}]`, h, d, k, key: path[path.length - 1] });
};
const TERRITORIES: Record<string, Record<string, number>> = {
  APAC: { Australia: 630_000, Singapore: 288_000, 'New Zealand': 392_000 },
  EMEA: { France: 1_110_000, Spain: 1_215_000, Germany: 220_000, 'United Kingdom': 478_000 },
  Japan: { Japan: 188_000 },
  NA: { USA: 3_627_000, Canada: 224_000 },
};
const YEARS: Record<string, number> = { '2003': 0.36, '2004': 0.47, '2005': 0.17 };
const SEASON = [0.18, 0.2, 0.22, 0.4];
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const LINES: Record<string, number> = { 'Classic Cars': 0.39, Motorcycles: 0.12, Planes: 0.11, 'Vintage Cars': 0.38 };
add('[Markets]', '(All)', 0, ['All Markets'], true);
for (const [t, cs] of Object.entries(TERRITORIES)) {
  add('[Markets]', 'Territory', 1, ['All Markets', t], true);
  for (const c of Object.keys(cs)) add('[Markets]', 'Country', 2, ['All Markets', t, c]);
}
add('[Product]', '(All)', 0, ['All Products'], true);
for (const p of Object.keys(LINES)) add('[Product]', 'Line', 1, ['All Products', p]);
add('[Time]', '(All)', 0, ['All Years'], true);
for (const y of Object.keys(YEARS)) {
  add('[Time]', 'Years', 1, ['All Years', y], true);
  for (let q = 1; q <= 4; q++) {
    add('[Time]', 'Quarters', 2, ['All Years', y, `QTR${q}`], true);
    for (let m = 0; m < 3; m++) add('[Time]', 'Months', 3, ['All Years', y, `QTR${q}`, MONTHS[(q - 1) * 3 + m]]);
  }
}
// unique names are written without the All member: [Markets].[EMEA].[France]
for (const m of members) if (m.d > 0) m.u = m.u.replace(/\.\[All (Markets|Years|Products)\]/, '');
const byName = new Map(members.map((m) => [m.u.toLowerCase(), m]));
const allOf = (h: string) => members.find((m) => m.h === h && m.d === 0)!;
const parentOf = (m: Member) => (m.d === 0 ? null : m.d === 1 ? allOf(m.h) : byName.get(m.u.slice(0, m.u.lastIndexOf('.[')).toLowerCase()) ?? null);
const childrenOf = (m: Member) => members.filter((x) => x.h === m.h && x.d === m.d + 1 && parentOf(x) === m);
const leavesOf = (m: Member): Member[] => (m.k ? childrenOf(m).flatMap(leavesOf) : [m]);
export const levelMembers = (level: string) => members.filter((m) => m.l.toLowerCase() === level.toLowerCase());

// ---------- values ----------
const share = (m: Member | undefined, h: string): number => {
  if (!m) return 1;
  if (h === '[Markets]') return leavesOf(m).reduce((a, x) => a + (Object.values(TERRITORIES).find((cs) => x.c in cs)?.[x.c] ?? 0), 0);
  if (h === '[Product]') return m.d === 0 ? 1 : LINES[m.c] ?? 0;
  // time: year, quarter or month share
  const path = m.u.match(/\[([^\]]+)\]/g)!.slice(1).map((s) => s.slice(1, -1));
  if (m.d === 0) return 1;
  const y = YEARS[path[0]] ?? 0;
  if (m.d === 1) return y;
  const q = SEASON[Number(path[1].slice(3)) - 1] ?? 0;
  if (m.d === 2) return y * q;
  return (y * q) / 3;
};
const base = (measure: string, tuple: Member[]) => {
  const at = (h: string) => tuple.find((m) => m.h === h);
  const sales = share(at('[Markets]') ?? allOf('[Markets]'), '[Markets]') * share(at('[Time]'), '[Time]') * share(at('[Product]'), '[Product]');
  if (measure === '[measures].[sales]') return Math.round(sales);
  if (measure === '[measures].[quantity]') return Math.round(sales / 96.5);
  if (measure === '[measures].[average price]') return 96.5;
  return null;
};

// ---------- a tiny MDX reader ----------
type Tok = { t: 'name' | 'id' | 'num' | 'str' | 'p'; v: string };
function tokens(s: string): Tok[] {
  const out: Tok[] = [];
  let i = 0;
  while (i < s.length) {
    const ch = s[i];
    if (/\s/.test(ch)) i++;
    else if (s.startsWith('/*', i)) i = s.indexOf('*/', i) + 2;
    else if (ch === '[') {
      let j = i + 1;
      let v = '';
      while (j < s.length) {
        if (s[j] === ']' && s[j + 1] === ']') { v += ']'; j += 2; } else if (s[j] === ']') break; else v += s[j++];
      }
      out.push({ t: 'name', v });
      i = j + 1;
    } else if (/[0-9]/.test(ch)) {
      const m = /^[0-9.]+(e[+-]?\d+)?/i.exec(s.slice(i))!;
      out.push({ t: 'num', v: m[0] });
      i += m[0].length;
    } else if (ch === '"' || ch === "'") {
      const j = s.indexOf(ch, i + 1);
      out.push({ t: 'str', v: s.slice(i + 1, j) });
      i = j + 1;
    } else if (/[A-Za-z_&]/.test(ch)) {
      const m = /^[A-Za-z_&][\w]*/.exec(s.slice(i))!;
      out.push({ t: 'id', v: m[0] });
      i += m[0].length;
    } else if (s.startsWith('<>', i) || s.startsWith('>=', i) || s.startsWith('<=', i)) {
      out.push({ t: 'p', v: s.slice(i, i + 2) });
      i += 2;
    } else {
      out.push({ t: 'p', v: ch });
      i++;
    }
  }
  return out;
}

type Node =
  | { k: 'path'; parts: string[] }
  | { k: 'fn'; name: string; args: Node[] }
  | { k: 'prop'; of: Node; name: string; args?: Node[] }
  | { k: 'set'; items: Node[] }
  | { k: 'tuple'; items: Node[] }
  | { k: 'num'; v: number }
  | { k: 'str'; v: string }
  | { k: 'bin'; op: string; a: Node; b: Node }
  | { k: 'neg'; a: Node }
  | { k: 'id'; v: string };

function parse(toks: Tok[]) {
  let i = 0;
  const peek = (v?: string) => (v === undefined ? toks[i] : toks[i]?.v.toUpperCase() === v.toUpperCase() ? toks[i] : undefined);
  const take = () => toks[i++];
  const list = (end: string): Node[] => {
    const items: Node[] = [];
    if (peek(end)) { take(); return items; }
    for (;;) {
      items.push(expr());
      const t = take();
      if (!t || t.v === end) return items;
    }
  };
  const primary = (): Node => {
    const t = take();
    let n: Node;
    if (t.t === 'p' && t.v === '{') n = { k: 'set', items: list('}') };
    else if (t.t === 'p' && t.v === '(') {
      const items = list(')');
      n = items.length === 1 ? items[0] : { k: 'tuple', items };
    } else if (t.t === 'p' && t.v === '-') n = { k: 'neg', a: primary() };
    else if (t.t === 'num') n = { k: 'num', v: Number(t.v) };
    else if (t.t === 'str') n = { k: 'str', v: t.v };
    else if (t.t === 'id' && peek('(')) { take(); n = { k: 'fn', name: t.v.toUpperCase(), args: list(')') }; }
    else if (t.t === 'id') n = { k: 'id', v: t.v };
    else if (t.t === 'name') {
      const parts = [t.v];
      while (peek('.') && toks[i + 1]?.t === 'name') { take(); parts.push(take().v); }
      while (peek('.') && toks[i + 1]?.t === 'p' && toks[i + 1].v === '&') { take(); take(); parts.push(take().v); }
      n = { k: 'path', parts };
    } else throw new Error(`unexpected ${t.v}`);
    while (peek('.') && toks[i + 1]?.t === 'id') {
      take();
      const name = take().v.toUpperCase();
      n = peek('(') ? (take(), { k: 'prop', of: n, name, args: list(')') }) : { k: 'prop', of: n, name };
    }
    return n;
  };
  const term = (): Node => {
    let a = primary();
    while (peek('*') || peek('/')) { const op = take().v; a = { k: 'bin', op, a, b: primary() }; }
    return a;
  };
  const arith = (): Node => {
    let a = term();
    while (peek('+') || peek('-')) { const op = take().v; a = { k: 'bin', op, a, b: term() }; }
    return a;
  };
  const cmp = (): Node => {
    let a = arith();
    while (peek('>') || peek('<') || peek('=') || peek('>=') || peek('<=') || peek('<>') || peek('IS')) { const op = take().v.toUpperCase(); a = { k: 'bin', op, a, b: arith() }; }
    return a;
  };
  const expr = (): Node => {
    if (peek('NOT')) { take(); return { k: 'fn', name: 'NOT', args: [expr()] }; }
    let a = cmp();
    while (peek('AND') || peek('OR')) { const op = take().v.toUpperCase(); a = { k: 'bin', op, a, b: cmp() }; }
    return a;
  };
  return { expr, peek, take, at: () => i, end: () => i >= toks.length };
}

type Tuple = Member[];
interface Ctx { sets: Map<string, Node>; calcs: Map<string, Node>; slicer: Tuple[]; aggs: Map<string, Node> }

const pathName = (n: Node) => (n.k === 'path' ? n.parts.map((p) => `[${p.replace(/]/g, ']]')}]`).join('.') : '');

function evalSet(n: Node, ctx: Ctx): Tuple[] {
  switch (n.k) {
    case 'set':
      return n.items.flatMap((x) => evalSet(x, ctx));
    case 'tuple':
      return [n.items.flatMap((x) => evalSet(x, ctx)[0] ?? [])];
    case 'path': {
      const name = pathName(n).toLowerCase();
      if (ctx.sets.has(name)) return evalSet(ctx.sets.get(name)!, ctx);
      const m = byName.get(name) ?? (name.startsWith('[measures]') ? { u: pathName(n), c: n.parts[1], l: '[Measures].[MeasuresLevel]', h: '[Measures]', d: 0 } : undefined);
      if (m) return [[m]];
      if (ctx.aggs.has(name)) {
        const h = `[${n.parts[0]}]`;
        return [[{ u: pathName(n), c: 'Total', l: `${h}.[(All)]`, h, d: 0, agg: ctx.aggs.get(name) } as Member]];
      }
      return [];
    }
    case 'prop': {
      if (n.name === 'MEMBERS' || n.name === 'ALLMEMBERS') {
        const name = pathName(n.of);
        return levelMembers(name).map((m) => [m]);
      }
      if (n.name === 'DEFAULTMEMBER') return [[allOf(`[${(n.of as { parts: string[] }).parts[0]}]`)]];
      if (n.name === 'CHILDREN') return evalSet(n.of, ctx).flatMap((t) => childrenOf(t[0]).map((c) => [c]));
      return [];
    }
    case 'fn': {
      const a = n.args;
      switch (n.name) {
        case 'CROSSJOIN': {
          let out: Tuple[] = [[]];
          for (const x of a) { const s = evalSet(x, ctx); out = out.flatMap((t) => s.map((u) => [...t, ...u])); }
          return out;
        }
        case 'HIERARCHIZE':
        case 'NONEMPTY':
        case 'DISTINCT':
          return evalSet(a[0], ctx);
        case 'FILTER':
          return evalSet(a[0], ctx).filter((t) => truthy(evalNum(a[1], [...t], ctx)));
        case 'ORDER': {
          const s = evalSet(a[0], ctx);
          const dir = a[2]?.k === 'id' ? a[2].v.toUpperCase() : 'ASC';
          const key = (t: Tuple) => evalVal(a[1], t, ctx);
          return [...s].sort((x, y) => {
            const p = key(x);
            const q = key(y);
            const c = typeof p === 'number' && typeof q === 'number' ? p - q : String(p).localeCompare(String(q));
            return dir.includes('DESC') ? -c : c;
          });
        }
        case 'HEAD':
          return evalSet(a[0], ctx).slice(0, a[1] ? Number(evalNum(a[1], [], ctx)) : 1);
        case 'TAIL': {
          const s = evalSet(a[0], ctx);
          return s.slice(Math.max(0, s.length - (a[1] ? Number(evalNum(a[1], [], ctx)) : 1)));
        }
        case 'TOPCOUNT':
        case 'BOTTOMCOUNT': {
          const s = evalSet(a[0], ctx).map((t) => ({ t, v: evalNum(a[2], t, ctx) ?? -Infinity }));
          s.sort((x, y) => (n.name === 'TOPCOUNT' ? y.v - x.v : x.v - y.v));
          return s.slice(0, Number(evalNum(a[1], [], ctx))).map((x) => x.t);
        }
        case 'EXCEPT': {
          const out = new Set(evalSet(a[1], ctx).map((t) => t.map((m) => m.u).join()));
          return evalSet(a[0], ctx).filter((t) => !out.has(t.map((m) => m.u).join()));
        }
        case 'INTERSECT': {
          const keep = new Set(evalSet(a[1], ctx).map((t) => t.map((m) => m.u).join()));
          return evalSet(a[0], ctx).filter((t) => keep.has(t.map((m) => m.u).join()));
        }
        case 'DESCENDANTS': {
          const at = evalSet(a[0], ctx)[0]?.[0];
          const level = pathName(a[1]).toLowerCase();
          return at ? levelMembers(level).filter((m) => m.u.toLowerCase().startsWith(at.u.toLowerCase().replace(/\]$/, ''))).map((m) => [m]) : [];
        }
        case 'ANCESTOR': {
          const at = evalSet(a[0], ctx)[0]?.[0];
          return at ? [[allOf(at.h)]] : [];
        }
        case 'LASTPERIODS':
          return [];
        default:
          return [];
      }
    }
    default:
      return [];
  }
}

const truthy = (v: unknown) => v !== null && v !== undefined && v !== 0 && v !== false;

function evalVal(n: Node, t: Tuple, ctx: Ctx): number | string | boolean | null {
  if (n.k === 'prop' && n.name === 'CAPTION') {
    const h = `[${(n.of as { of?: { parts?: string[] } }).of?.parts?.[0] ?? ''}]`;
    return t.find((m) => m.h === h)?.c ?? '';
  }
  if (n.k === 'str') return n.v;
  return evalNum(n, t, ctx);
}

function evalNum(n: Node, t: Tuple, ctx: Ctx): number | null {
  switch (n.k) {
    case 'num':
      return n.v;
    case 'neg': {
      const v = evalNum(n.a, t, ctx);
      return v === null ? null : -v;
    }
    case 'path':
    case 'tuple': {
      const over = n.k === 'tuple' ? n.items.flatMap((x) => evalSet(x, ctx)[0] ?? []) : evalSet(n, ctx)[0] ?? [];
      return cell([...t.filter((m) => !over.some((o) => o.h === m.h)), ...over], ctx);
    }
    case 'bin': {
      if (n.op === 'AND') return truthy(evalNum(n.a, t, ctx)) && truthy(evalNum(n.b, t, ctx)) ? 1 : 0;
      if (n.op === 'OR') return truthy(evalNum(n.a, t, ctx)) || truthy(evalNum(n.b, t, ctx)) ? 1 : 0;
      if (n.op === '=' || n.op === '<>') {
        const a = evalVal(n.a, t, ctx);
        const b = evalVal(n.b, t, ctx);
        return (a === b) === (n.op === '=') ? 1 : 0;
      }
      const a = evalNum(n.a, t, ctx);
      const b = evalNum(n.b, t, ctx);
      if (a === null || b === null) return ['>', '<', '>=', '<='].includes(n.op) ? 0 : null;
      switch (n.op) {
        case '+': return a + b;
        case '-': return a - b;
        case '*': return a * b;
        case '/': return b === 0 ? null : a / b;
        case '>': return a > b ? 1 : 0;
        case '<': return a < b ? 1 : 0;
        case '>=': return a >= b ? 1 : 0;
        case '<=': return a <= b ? 1 : 0;
      }
      return null;
    }
    case 'fn': {
      const a = n.args;
      switch (n.name) {
        case 'IIF':
          return truthy(evalNum(a[0], t, ctx)) ? evalNum(a[1], t, ctx) : evalNum(a[2], t, ctx);
        case 'ISEMPTY':
          return evalNum(a[0], t, ctx) === null ? 1 : 0;
        case 'NOT':
          return truthy(evalNum(a[0], t, ctx)) ? 0 : 1;
        case 'INSTR': {
          const s = String(evalVal(a[0], t, ctx) ?? '');
          return s.indexOf(String(evalVal(a[1], t, ctx) ?? '')) + 1;
        }
        case 'SUM':
        case 'AGGREGATE':
        case 'AVG': {
          const s = evalSet(a[0], { ...ctx });
          const vals = s.map((u) => (a[1] ? evalNum(a[1], [...t.filter((m) => !u.some((o) => o.h === m.h)), ...u], ctx) : cell([...t.filter((m) => !u.some((o) => o.h === m.h)), ...u], ctx))).filter((v): v is number => v !== null);
          if (!vals.length) return null;
          const sum = vals.reduce((x, y) => x + y, 0);
          return n.name === 'AVG' ? sum / vals.length : sum;
        }
        case 'RANK': {
          const set = evalSet(a[1], ctx);
          const key = (u: Tuple) => u.map((m) => m.u).join();
          const mine = evalSet(a[0], ctx).map(key)[0] ?? key(t.filter((m) => set[0]?.some((o) => o.h === m.h)));
          const i = set.findIndex((u) => key(u) === mine);
          return i < 0 ? 0 : i + 1;
        }
        case 'COUNT':
          return evalSet(a[0], ctx).length;
        default:
          return null;
      }
    }
    default:
      return null;
  }
}

/** One cell: the tuple's measure for its members, every other hierarchy as the slicer has it. */
function cell(t: Tuple, ctx: Ctx): number | null {
  const measure = t.find((m) => m.h === '[Measures]')?.u.toLowerCase() ?? '[measures].[sales]';
  const calc = ctx.calcs.get(measure);
  if (calc) return evalNum(calc, t.filter((m) => m.h !== '[Measures]').concat([{ u: '[Measures].[Sales]', c: 'Sales', l: '', h: '[Measures]', d: 0 }]), ctx);
  // a calculated member that rolls members up (a totals query): the sum of what it rolls up
  const agg = t.find((m) => (m as Member & { agg?: Node }).agg) as (Member & { agg: Node }) | undefined;
  if (agg) {
    const inner = agg.agg.k === 'fn' ? agg.agg.args[0] : agg.agg;
    const parts = evalSet(inner, ctx);
    const vals = parts.map((u) => cell([...t.filter((m) => m !== agg), ...u], ctx)).filter((v): v is number => v !== null);
    return vals.length ? vals.reduce((x, y) => x + y, 0) : null;
  }
  const slices = ctx.slicer.length ? ctx.slicer : [[]];
  let total: number | null = null;
  for (const s of slices) {
    const full = [...t, ...s.filter((m) => !t.some((x) => x.h === m.h))];
    const v = base(measure, full);
    if (v !== null) total = (total ?? 0) + v;
  }
  return total;
}

/** Runs one SELECT as the server would, in the compact form the app reads. */
export function runMdx(mdx: string) {
  const p = parse(tokens(mdx));
  const ctx: Ctx = { sets: new Map(), calcs: new Map(), slicer: [], aggs: new Map() };
  if (p.peek('WITH')) {
    p.take();
    while (p.peek('MEMBER') || p.peek('SET')) {
      const kind = p.take().v.toUpperCase();
      const nameNode = p.expr();
      p.take(); // AS
      const body = p.expr();
      while (p.peek(',')) { p.take(); p.expr(); } // SOLVE_ORDER = …, FORMAT_STRING = …
      const name = pathName(nameNode).toLowerCase();
      if (kind === 'SET') ctx.sets.set(name, body);
      else if (name.startsWith('[measures]')) ctx.calcs.set(name, body);
      else ctx.aggs.set(name, body);
    }
  }
  p.take(); // SELECT
  const axes: Tuple[][] = [];
  while (!p.peek('FROM')) {
    if (p.peek('NON')) { p.take(); p.take(); }
    axes.push(evalSet(p.expr(), ctx));
    p.take(); // ON
    p.take(); // COLUMNS / ROWS
    if (p.peek(',')) p.take();
  }
  p.take();
  p.take(); // FROM [cube]
  if (p.peek('WHERE')) {
    p.take();
    ctx.slicer = evalSet(p.expr(), ctx);
  }
  const [cols = [[]], rows] = axes;
  const keepCols = cols;
  let keepRows = rows ?? [[]];
  const val = (r: Tuple, c: Tuple) => cell([...r, ...c], ctx);
  // NON EMPTY on rows: drop rows without any value
  if (rows) keepRows = keepRows.filter((r) => keepCols.some((c) => val(r, c) !== null));
  const fmt = (v: number | null) => (v === null ? null : Math.abs(v) < 10 && !Number.isInteger(v) ? v.toFixed(2) : Math.round(v).toLocaleString('en-US'));
  const strip = (m: Member) => ({ u: m.u, c: m.c, l: m.l, h: m.h, d: m.d, k: m.k, key: m.key });
  return {
    columns: keepCols.map((t) => t.map(strip)),
    rows: rows ? keepRows.map((t) => t.map(strip)) : [],
    cells: keepRows.map((r) => keepCols.map((c) => { const v = val(r, c); return [v, fmt(v)]; })),
    elapsedMs: 42,
  };
}

/** The cube's answers: its description, members, queries and the rows behind a number. */
export function cubeHandlers(): Handler[] {
  const details = (route: Route) => {
    const rows: (string | number)[][] = [];
    const customers = ['Harbour Toys', 'Alpine Collectables', 'Coastal Gifts', 'Mill Street Models', 'Riverside Hobbies', 'Summit Imports'];
    for (let i = 0; i < 24; i++) rows.push([customers[i % customers.length], `S${10 + (i % 7)}_${1000 + i * 37}`, 10100 + i * 3, 20 + (i * 7) % 30, Math.round((2400 + i * 113.7) * 100) / 100]);
    return json(route, { columns: ['Customer', 'Product code', 'Order number', 'Quantity', 'Sales'], rows, truncated: false });
  };
  return [
    on('GET', `${OLAP}/cubes`, (route) => json(route, [{ catalog: 'SteelWheels', cube: 'SteelWheelsSales' }, { catalog: 'SampleData', cube: 'Quadrant Analysis' }])),
    on('GET', `${OLAP}/cube`, (route) => json(route, META)),
    on('GET', `${OLAP}/members`, (route, url) => {
      const level = url.searchParams.get('level') ?? '';
      const search = (url.searchParams.get('search') ?? '').toLowerCase();
      const list = levelMembers(level).filter((m) => !search || m.c.toLowerCase().includes(search));
      return json(route, { members: list, total: list.length, truncated: false });
    }),
    on('POST', `${OLAP}/query`, (route) => {
      const { mdx } = JSON.parse(route.request().postData() ?? '{}') as { mdx: string };
      try {
        return json(route, runMdx(mdx));
      } catch (e) {
        return json(route, { error: `pretend cube: ${(e as Error).message}` }, 500);
      }
    }),
    on('POST', `${OLAP}/drillthrough`, details),
  ];
}

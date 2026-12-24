import { useQuery } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { currentLocale } from '@studio/common/lib/i18n';
import { Button, Field, Modal, Select, Spinner, Toggle, cx, inputCls } from '@studio/common/components/ui';
import { describeFilter } from '@studio/common/analyzer/describe';
import { olapApi } from '@studio/common/lib/api';
import { detailsQuery, sameNumber, type DetailsPlan } from '@studio/common/lib/details';
import { COND_LABELS } from '@studio/common/lib/format';
import { uid } from '@studio/common/lib/history';
import { bracket, measureName } from '@studio/common/lib/mdx';
import { analyticsTexts as t } from '../i18n/analytics';
import { withNodes } from './withNodes';
import { MapCountrySelect } from './MapCountrySelect';
import type { AnalysisSpec, CondFormat, CubeMeta, LevelField, MeasureField, NumberFormat, OlapFilter, ParamValue, TotalType, TrendType } from '@studio/common/lib/types';

// ---------------- Filter ----------------
type FilterTab = 'list' | 'contains' | 'measure' | 'topN' | 'lastN' | 'relativeDate';

export function FilterDialog({
  open,
  onClose,
  spec,
  meta,
  level,
  existing,
  initialTab = 'list',
  onSave,
}: {
  open: boolean;
  onClose: () => void;
  spec: AnalysisSpec;
  meta: CubeMeta;
  level: LevelField | null;
  existing?: OlapFilter | null;
  initialTab?: FilterTab;
  onSave: (f: OlapFilter) => void;
}) {
  const [tab, setTab] = useState<FilterTab>(initialTab);
  const [search, setSearch] = useState('');
  const [mode, setMode] = useState<'include' | 'exclude'>('include');
  const [picked, setPicked] = useState<ParamValue[]>([]);
  const [text, setText] = useState('');
  const [negate, setNegate] = useState(false);
  const firstMeasure = spec.measures.find((m) => m.kind === 'base')?.base ?? meta.measures[0]?.uniqueName ?? '';
  const [measure, setMeasure] = useState(firstMeasure);
  const [op, setOp] = useState<'GT' | 'GTE' | 'LT' | 'LTE' | 'EQ' | 'NEQ' | 'BETWEEN'>('GT');
  const [v1, setV1] = useState('');
  const [v2, setV2] = useState('');
  const [topMode, setTopMode] = useState<'top' | 'bottom'>('top');
  const [count, setCount] = useState('10');
  const [lastFrom, setLastFrom] = useState<'last' | 'first'>('last');
  const [lastCount, setLastCount] = useState('3');
  const [relCount, setRelCount] = useState('3');
  const [relCurrent, setRelCurrent] = useState(true);
  const [relAsOf, setRelAsOf] = useState('');

  useEffect(() => {
    if (!open) return;
    setSearch('');
    const f = existing;
    setTab(f ? (f.kind === 'members' || f.kind === 'captions' ? 'list' : (f.kind as FilterTab)) : initialTab);
    setMode(f && (f.kind === 'members' || f.kind === 'captions') ? f.mode : 'include');
    setPicked(f?.kind === 'members' ? f.members : f?.kind === 'captions' ? f.captions.map((c) => ({ u: '', c })) : []);
    setText(f?.kind === 'contains' ? f.text : '');
    setNegate(f?.kind === 'contains' ? !!f.negate : false);
    setMeasure(f && (f.kind === 'measure' || f.kind === 'topN' || f.kind === 'lastN') ? f.measure : firstMeasure);
    setOp(f?.kind === 'measure' ? f.op : 'GT');
    setV1(f?.kind === 'measure' ? String(f.values[0] ?? '') : '');
    setV2(f?.kind === 'measure' ? String(f.values[1] ?? '') : '');
    setTopMode(f?.kind === 'topN' ? f.mode : 'top');
    setCount(f?.kind === 'topN' ? String(f.count) : '10');
    setLastFrom(f?.kind === 'lastN' ? f.from : 'last');
    setLastCount(f?.kind === 'lastN' ? String(f.count) : '3');
    setRelCount(f?.kind === 'relativeDate' ? String(f.count) : '3');
    setRelCurrent(f?.kind === 'relativeDate' ? f.includeCurrent : true);
    setRelAsOf(f?.kind === 'relativeDate' ? f.asOf ?? '' : '');
  }, [open, existing, initialTab, firstMeasure]);

  const dateFormat = level ? meta.dimensions.flatMap((d) => d.hierarchies.flatMap((h) => h.levels)).find((l) => l.uniqueName === level.level)?.dateFormat : undefined;
  const members = useQuery({
    queryKey: ['members', meta.catalog, meta.cube, level?.level, search],
    queryFn: () => olapApi.members(meta.catalog, meta.cube, level!.level, search || undefined, 500),
    enabled: open && !!level && tab === 'list',
  });

  const measureOptions = [
    ...meta.measures.map((m) => ({ value: m.uniqueName, label: m.caption })),
    ...spec.measures.filter((m) => m.kind !== 'base').map((m) => ({ value: measureName(m), label: m.caption })),
  ];
  const isPicked = (u: string, c: string) => picked.some((p) => (p.u ? p.u === u : p.c === c));
  const toggle = (u: string, c: string) =>
    setPicked((ps) => (isPicked(u, c) ? ps.filter((p) => (p.u ? p.u !== u : p.c !== c)) : [...ps, { u, c }]));

  const valid =
    !!level &&
    (tab === 'list' ? picked.length > 0 : tab === 'contains' ? text.trim().length > 0 : tab === 'measure' ? v1 !== '' && !Number.isNaN(Number(v1)) && (op !== 'BETWEEN' || (v2 !== '' && !Number.isNaN(Number(v2)))) : tab === 'lastN' ? Number(lastCount) > 0 : tab === 'relativeDate' ? Number(relCount) > 0 && !!dateFormat : Number(count) > 0);

  const save = () => {
    if (!level || !valid) return;
    const base = { id: existing?.id ?? uid('f'), level: level.level, hierarchy: level.hierarchy, caption: level.caption };
    let f: OlapFilter;
    if (tab === 'list') {
      const withUnique = picked.filter((p) => p.u);
      f = withUnique.length === picked.length ? { ...base, kind: 'members', mode, members: picked } : { ...base, kind: 'captions', mode, captions: picked.map((p) => p.c) };
    } else if (tab === 'contains') f = { ...base, kind: 'contains', text: text.trim(), negate };
    else if (tab === 'measure') f = { ...base, kind: 'measure', measure, op, values: op === 'BETWEEN' ? [Number(v1), Number(v2)] : [Number(v1)] };
    else if (tab === 'relativeDate') f = { ...base, kind: 'relativeDate', count: Math.floor(Number(relCount)), includeCurrent: relCurrent, dateFormat: dateFormat!, asOf: relAsOf || null };
    else if (tab === 'lastN') f = { ...base, kind: 'lastN', from: lastFrom, count: Math.floor(Number(lastCount)), measure };
    else f = { ...base, kind: 'topN', mode: topMode, count: Math.floor(Number(count)), measure };
    onSave(f);
    onClose();
  };

  const tabs: { id: FilterTab; label: string }[] = [
    { id: 'list', label: t('filter.tab.list') },
    { id: 'contains', label: t('filter.tab.contains') },
    { id: 'measure', label: t('filter.tab.measure') },
    { id: 'topN', label: t('filter.tab.topN') },
    { id: 'lastN', label: t('filter.tab.lastN') },
    ...(dateFormat ? [{ id: 'relativeDate' as FilterTab, label: t('filter.tab.relativeDate') }] : []),
  ];
  return (
    <Modal
      open={open}
      onOpenChange={(o) => !o && onClose()}
      title={t('filter.title', { level: level?.caption ?? '' })}
      width={560}
      footer={
        <>
          <Button onClick={onClose}>{t('filter.cancel')}</Button>
          <Button variant="primary" disabled={!valid} onClick={save}>
            {t('filter.apply')}
          </Button>
        </>
      }
    >
      <div className="mb-3 flex gap-1 rounded-lg bg-sunken p-1" role="tablist">
        {tabs.map((x) => (
          <button key={x.id} role="tab" aria-selected={tab === x.id} className={cx('flex-1 rounded-md px-2 py-1.5 text-sm', tab === x.id ? 'bg-surface font-medium text-ink shadow-sm' : 'text-ink-soft hover:text-ink')} onClick={() => setTab(x.id)}>
            {x.label}
          </button>
        ))}
      </div>
      {tab === 'list' && (
        <>
          <div className="mb-2 flex items-center gap-3">
            <Select value={mode} onChange={setMode} options={[{ value: 'include', label: t('filter.includeOnly') }, { value: 'exclude', label: t('filter.exclude') }]} className="w-40" />
            <input className={inputCls} placeholder={t('filter.searchValues')} value={search} onChange={(e) => setSearch(e.target.value)} aria-label={t('filter.searchValues')} />
          </div>
          <div className="h-64 overflow-auto rounded-md border border-line">
            {members.isLoading && <div className="p-3"><Spinner label={t('filter.loadingValues')} /></div>}
            {members.error && <div className="p-3 text-sm text-danger">{(members.error as Error).message}</div>}
            {members.data?.members.map((m) => (
              <label key={m.u} className="flex cursor-pointer items-center gap-2 px-3 py-1 text-sm hover:bg-sunken">
                <input type="checkbox" checked={isPicked(m.u, m.c)} onChange={() => toggle(m.u, m.c)} />
                {m.c}
              </label>
            ))}
          </div>
          <div className="mt-2 flex items-center justify-between text-xs text-ink-soft">
            <span>
              {members.data ? t(members.data.truncated ? 'filter.valuesTruncated' : 'filter.values', { count: members.data.total }) : ''}
            </span>
            <span>{t('filter.selected', { count: picked.length })}{picked.length > 0 && <button className="ml-2 text-accent" onClick={() => setPicked([])}>{t('filter.clear')}</button>}</span>
          </div>
        </>
      )}
      {tab === 'contains' && (
        <>
          <Field label={t('filter.text')}>
            <input className={inputCls} value={text} onChange={(e) => setText(e.target.value)} placeholder={t('filter.textExample')} autoFocus />
          </Field>
          <Toggle checked={negate} onChange={setNegate} label={t('filter.negate')} />
        </>
      )}
      {tab === 'measure' && (
        <>
          <p className="mb-3 text-sm text-ink-soft">{t('filter.measureIntro', { level: level?.caption })}</p>
          <Field label={t('filter.measure')}><Select value={measure} onChange={setMeasure} options={measureOptions} /></Field>
          <div className="grid grid-cols-3 gap-2">
            <Field label={t('filter.condition')}>
              <Select value={op} onChange={setOp} options={(['GT', 'GTE', 'LT', 'LTE', 'EQ', 'NEQ', 'BETWEEN'] as const).map((value) => ({ value, label: t(`filter.op.${value}`) }))} />
            </Field>
            <Field label={t('filter.value')}><input className={inputCls} inputMode="decimal" value={v1} onChange={(e) => setV1(e.target.value)} /></Field>
            {op === 'BETWEEN' && <Field label={t('filter.and')}><input className={inputCls} inputMode="decimal" value={v2} onChange={(e) => setV2(e.target.value)} /></Field>}
          </div>
        </>
      )}
      {tab === 'relativeDate' && (
        <>
          <p className="mb-3 text-sm text-ink-soft">{withNodes((v) => t('filter.relativeIntro', { level: level?.caption, ...v }), { format: <span className="font-mono text-xs">{dateFormat}</span> })}</p>
          <div className="grid grid-cols-3 gap-2">
            <Field label={t('filter.last')}><input className={inputCls} inputMode="numeric" value={relCount} onChange={(e) => setRelCount(e.target.value)} /></Field>
            <Field label={level?.caption ?? t('filter.periods')}><Select value={relCurrent ? 'incl' : 'excl'} onChange={(v) => setRelCurrent(v === 'incl')} options={[{ value: 'incl', label: t('filter.including') }, { value: 'excl', label: t('filter.before') }]} /></Field>
            <Field label={t('filter.asOf')} hint={t('filter.asOfHint')}><input className={inputCls} type="date" value={relAsOf} onChange={(e) => setRelAsOf(e.target.value)} /></Field>
          </div>
        </>
      )}
      {tab === 'lastN' && (
        <>
          <p className="mb-3 text-sm text-ink-soft">{t('filter.lastIntro', { level: level?.caption })}</p>
          <div className="grid grid-cols-3 gap-2">
            <Field label={t('filter.keep')}><Select value={lastFrom} onChange={setLastFrom} options={[{ value: 'last', label: t('filter.last') }, { value: 'first', label: t('filter.first') }]} /></Field>
            <Field label={t('filter.count')}><input className={inputCls} inputMode="numeric" value={lastCount} onChange={(e) => setLastCount(e.target.value)} /></Field>
            <Field label={t('filter.withData')}><Select value={measure} onChange={setMeasure} options={measureOptions} /></Field>
          </div>
        </>
      )}
      {tab === 'topN' && (
        <div className="grid grid-cols-3 gap-2">
          <Field label={t('filter.show')}><Select value={topMode} onChange={setTopMode} options={[{ value: 'top', label: t('filter.top') }, { value: 'bottom', label: t('filter.bottom') }]} /></Field>
          <Field label={t('filter.count')}><input className={inputCls} inputMode="numeric" value={count} onChange={(e) => setCount(e.target.value)} /></Field>
          <Field label={t('filter.byMeasure')}><Select value={measure} onChange={setMeasure} options={measureOptions} /></Field>
        </div>
      )}
    </Modal>
  );
}

// describeFilter lives in @studio/common (dashboards and schedules use it too).
export { describeFilter } from '@studio/common/analyzer/describe';

// ---------------- Measure format / conditional / totals ----------------
export function MeasureFormatDialog({ open, onClose, measure, onSave }: { open: boolean; onClose: () => void; measure: MeasureField | null; onSave: (patch: Partial<MeasureField>) => void }) {
  const [caption, setCaption] = useState('');
  const [fmt, setFmt] = useState<NumberFormat>({ category: 'default', decimals: 0 });
  const [cond, setCond] = useState<CondFormat>('none');
  const [totals, setTotals] = useState<TotalType[]>([]);
  useEffect(() => {
    if (!open || !measure) return;
    setCaption(measure.caption);
    setFmt(measure.format ?? { category: 'default', decimals: 0 });
    setCond(measure.conditional ?? 'none');
    setTotals(measure.totals ?? (['rank', 'runningSum', 'pctRunningSum'].includes(measure.kind) ? [] : ['AGG']));
  }, [open, measure]);
  const tog = (tt: TotalType) => setTotals((ts) => (ts.includes(tt) ? ts.filter((x) => x !== tt) : [...ts, tt]));
  return (
    <Modal open={open} onOpenChange={(o) => !o && onClose()} title={t('measureFormat.title')} footer={<><Button onClick={onClose}>{t('measureFormat.cancel')}</Button><Button variant="primary" disabled={!caption.trim()} onClick={() => { onSave({ caption: caption.trim(), format: fmt, conditional: cond, totals }); onClose(); }}>{t('measureFormat.apply')}</Button></>}>
      <Field label={t('measureFormat.columnName')}><input className={inputCls} value={caption} onChange={(e) => setCaption(e.target.value)} /></Field>
      <div className="grid grid-cols-3 gap-2">
        <Field label={t('measureFormat.format')}>
          <Select value={fmt.category} onChange={(category) => setFmt({ ...fmt, category })} options={[{ value: 'default', label: t('measureFormat.defaultFromCube') }, { value: 'number', label: t('measureFormat.number') }, { value: 'currency', label: t('measureFormat.currency') }, { value: 'percent', label: t('measureFormat.percent') }]} />
        </Field>
        <Field label={t('measureFormat.decimals')}>
          <Select value={String(fmt.decimals)} onChange={(d) => setFmt({ ...fmt, decimals: Number(d) })} options={Array.from({ length: 7 }, (_, i) => ({ value: String(i), label: String(i) }))} />
        </Field>
        <Field label={t('measureFormat.scale')}>
          <Select value={fmt.scale ?? 'none'} onChange={(scale) => setFmt({ ...fmt, scale })} options={[{ value: 'none', label: t('measureFormat.none') }, { value: 'K', label: t('measureFormat.thousands') }, { value: 'M', label: t('measureFormat.millions') }, { value: 'B', label: t('measureFormat.billions') }]} />
        </Field>
      </div>
      {fmt.category === 'currency' && <Field label={t('measureFormat.currencySymbol')}><input className={inputCls} value={fmt.currencySymbol ?? '$'} onChange={(e) => setFmt({ ...fmt, currencySymbol: e.target.value })} /></Field>}
      <Field label={t('measureFormat.conditional')}>
        <Select value={cond} onChange={setCond} options={(Object.keys(COND_LABELS) as CondFormat[]).map((k) => ({ value: k, label: COND_LABELS[k] }))} />
      </Field>
      <span className="mb-1 block text-xs font-medium uppercase tracking-wide text-ink-soft">{t('measureFormat.totals')}</span>
      <div className="flex flex-wrap gap-x-4">
        {(['AGG', 'SUM', 'AVG', 'MIN', 'MAX'] as const).map((tt) => (
          <Toggle key={tt} checked={totals.includes(tt)} onChange={() => tog(tt)} label={t(`measureFormat.total.${tt}`)} />
        ))}
      </div>
    </Modal>
  );
}

// ---------------- Calculated measure ----------------
export function CalcMeasureDialog({ open, onClose, meta, spec, existing, onSave, validate }: { open: boolean; onClose: () => void; meta: CubeMeta; spec: AnalysisSpec; existing?: MeasureField | null; onSave: (m: MeasureField) => void; validate: (m: MeasureField) => Promise<string | null> }) {
  const [caption, setCaption] = useState('');
  const [expr, setExpr] = useState('');
  const [fmt, setFmt] = useState<NumberFormat>({ category: 'number', decimals: 2 });
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    if (!open) return;
    setCaption(existing?.caption ?? '');
    setExpr(existing?.expression ?? '');
    setFmt(existing?.format ?? { category: 'number', decimals: 2 });
    setError(null);
  }, [open, existing]);
  const insert = (s: string) => setExpr((e) => (e && !/[\s(+\-*/]$/.test(e) ? e + ' ' : e) + s);
  const fields = [...meta.measures.map((m) => ({ name: m.uniqueName, caption: m.caption })), ...spec.measures.filter((m) => m.kind !== 'base' && m.id !== existing?.id).map((m) => ({ name: measureName(m), caption: m.caption }))];
  const save = async () => {
    const m: MeasureField = { id: existing?.id ?? uid('c'), kind: 'calc', caption: caption.trim(), expression: expr.trim(), format: fmt };
    // Mondrian may silently ignore unknown members, so check measure references ourselves.
    const known = new Set(fields.map((f) => f.name.toLowerCase()));
    const unknown = (expr.match(/\[Measures\]\.\[(?:[^\]]|\]\])+\]/gi) ?? []).filter((r) => !known.has(r.toLowerCase()));
    if (unknown.length) {
      setError(t('calc.unknown', { count: unknown.length, names: unknown.join(', ') }));
      return;
    }
    setBusy(true);
    const err = await validate(m);
    setBusy(false);
    if (err) setError(err);
    else {
      onSave(m);
      onClose();
    }
  };
  return (
    <Modal open={open} onOpenChange={(o) => !o && onClose()} title={existing ? t('calc.titleEdit') : t('calc.titleNew')} description={t('calc.description')} width={620} footer={<><Button onClick={onClose}>{t('calc.cancel')}</Button><Button variant="primary" disabled={!caption.trim() || !expr.trim() || busy} onClick={save}>{busy ? t('calc.checking') : existing ? t('calc.update') : t('calc.add')}</Button></>}>
      <Field label={t('calc.name')}><input className={inputCls} value={caption} onChange={(e) => setCaption(e.target.value)} placeholder={t('calc.namePlaceholder')} autoFocus /></Field>
      <div className="grid grid-cols-[1fr_200px] gap-3">
        <Field label={t('calc.formula')}>
          <textarea className={cx(inputCls, 'h-32 py-2 font-mono text-xs')} value={expr} onChange={(e) => { setExpr(e.target.value); setError(null); }} placeholder="[Measures].[Sales] / [Measures].[Quantity]" spellCheck={false} />
        </Field>
        <div>
          <span className="mb-1 block text-xs font-medium uppercase tracking-wide text-ink-soft">{t('calc.insert')}</span>
          <div className="h-32 overflow-auto rounded-md border border-line">
            {fields.map((f) => <button key={f.name} className="block w-full truncate px-2 py-1 text-left text-sm hover:bg-sunken" onClick={() => insert(f.name)}>{f.caption}</button>)}
          </div>
        </div>
      </div>
      <div className="mb-3 flex flex-wrap gap-1">
        {['+', '-', '*', '/', '(', ')'].map((o) => <Button key={o} size="sm" onClick={() => insert(o)} className="w-9 font-mono">{o}</Button>)}
        <Button size="sm" variant="ghost" onClick={() => setExpr('')}>{t('calc.clear')}</Button>
      </div>
      <div className="grid grid-cols-2 gap-2">
        <Field label={t('measureFormat.format')}><Select value={fmt.category} onChange={(category) => setFmt({ ...fmt, category })} options={[{ value: 'default', label: t('measureFormat.default') }, { value: 'number', label: t('measureFormat.number') }, { value: 'currency', label: t('measureFormat.currency') }, { value: 'percent', label: t('measureFormat.percent') }]} /></Field>
        <Field label={t('measureFormat.decimals')}><Select value={String(fmt.decimals)} onChange={(d) => setFmt({ ...fmt, decimals: Number(d) })} options={Array.from({ length: 7 }, (_, i) => ({ value: String(i), label: String(i) }))} /></Field>
      </div>
      {error && <div className="rounded-md border border-danger/30 bg-danger/5 p-2 font-mono text-xs text-danger">{error}</div>}
    </Modal>
  );
}

// ---------------- Derived measure (% of, rank, running sum) ----------------
export function DerivedMeasureDialog({ open, onClose, base, onSave }: { open: boolean; onClose: () => void; base: MeasureField | null; onSave: (m: MeasureField) => void }) {
  const [kind, setKind] = useState<'pctOf' | 'rank' | 'runningSum' | 'pctRunningSum'>('pctOf');
  useEffect(() => { if (open) setKind('pctOf'); }, [open]);
  if (!base) return null;
  const labels = { pctOf: t('derived.label.pctOf', { measure: base.caption }), rank: t('derived.label.rank', { measure: base.caption }), runningSum: t('derived.label.runningSum', { measure: base.caption }), pctRunningSum: t('derived.label.pctRunningSum', { measure: base.caption }) };
  const help = { pctOf: t('derived.help.pctOf'), rank: t('derived.help.rank'), runningSum: t('derived.help.runningSum'), pctRunningSum: t('derived.help.pctRunningSum') };
  return (
    <Modal open={open} onOpenChange={(o) => !o && onClose()} title={t('derived.title')} footer={<><Button onClick={onClose}>{t('derived.cancel')}</Button><Button variant="primary" onClick={() => { onSave({ id: uid('d'), kind, base: base.base, caption: labels[kind], format: kind === 'rank' ? { category: 'number', decimals: 0 } : kind === 'runningSum' ? base.format : { category: 'percent', decimals: 1 } }); onClose(); }}>{t('derived.add')}</Button></>}>
      <div className="flex flex-col gap-2">
        {(Object.keys(labels) as (keyof typeof labels)[]).map((k) => (
          <label key={k} className={cx('flex cursor-pointer gap-3 rounded-lg border p-3', kind === k ? 'border-accent bg-accent-soft' : 'border-line hover:bg-sunken')}>
            <input type="radio" name="derived" checked={kind === k} onChange={() => setKind(k)} />
            <span><span className="block text-sm font-medium">{labels[k]}</span><span className="text-xs text-ink-soft">{help[k]}</span></span>
          </label>
        ))}
      </div>
    </Modal>
  );
}

// ---------------- Trend measure ----------------
export function TrendDialog({ open, onClose, base, spec, meta, onSave }: { open: boolean; onClose: () => void; base: MeasureField | null; spec: AnalysisSpec; meta: CubeMeta; onSave: (m: MeasureField) => void }) {
  const timeLevels = useMemo(() => {
    const timeHier = new Set(meta.dimensions.filter((d) => d.type.toUpperCase().includes('TIME')).flatMap((d) => d.hierarchies.map((h) => h.uniqueName)));
    const all = [...spec.rows, ...spec.columns];
    const time = all.filter((l) => timeHier.has(l.hierarchy));
    return time.length ? time : all;
  }, [spec, meta]);
  const [type, setType] = useState<TrendType>('pctChange');
  const [level, setLevel] = useState('');
  const [periods, setPeriods] = useState('1');
  const [caption, setCaption] = useState('');
  useEffect(() => {
    if (!open) return;
    setType('pctChange');
    setLevel(timeLevels[timeLevels.length - 1]?.level ?? '');
    setPeriods('1');
    setCaption('');
  }, [open, timeLevels]);
  if (!base) return null;
  const lf = timeLevels.find((l) => l.level === level);
  const names: Record<TrendType, string> = { prev: t('trend.type.prev'), delta: t('trend.type.delta'), pctChange: t('trend.type.pctChange'), avg: t('trend.type.avg'), sum: t('trend.type.sum') };
  const auto = t(`trend.auto.${type}`, { measure: base.caption });
  return (
    <Modal open={open} onOpenChange={(o) => !o && onClose()} title={t('trend.title')} description={t('trend.description')} footer={<><Button onClick={onClose}>{t('trend.cancel')}</Button><Button variant="primary" disabled={!lf} onClick={() => { onSave({ id: uid('t'), kind: 'trend', base: base.base, caption: caption.trim() || auto, trend: { type, level: lf!.level, hierarchy: lf!.hierarchy, periods: Math.max(1, Number(periods) || 1) }, format: type === 'pctChange' ? { category: 'percent', decimals: 1 } : base.format, conditional: type === 'pctChange' || type === 'delta' ? 'arrow-gr' : undefined }); onClose(); }}>{t('trend.add')}</Button></>}>
      {!timeLevels.length ? (
        <p className="text-sm text-ink-soft">{t('trend.noTime')}</p>
      ) : (
        <>
          <Field label={t('trend.showAs')}><Select value={type} onChange={setType} options={(Object.keys(names) as TrendType[]).map((k) => ({ value: k, label: names[k] }))} /></Field>
          <div className="grid grid-cols-2 gap-2">
            <Field label={t('trend.level')}><Select value={level} onChange={setLevel} options={timeLevels.map((l) => ({ value: l.level, label: l.caption }))} /></Field>
            <Field label={t('trend.periods')}><input className={inputCls} inputMode="numeric" value={periods} onChange={(e) => setPeriods(e.target.value)} /></Field>
          </div>
          <Field label={t('trend.name')}><input className={inputCls} value={caption} onChange={(e) => setCaption(e.target.value)} placeholder={auto} /></Field>
        </>
      )}
    </Modal>
  );
}

// ---------------- Report options ----------------
export function OptionsDialog({ open, onClose, spec, onSave }: { open: boolean; onClose: () => void; spec: AnalysisSpec; onSave: (o: AnalysisSpec['options']) => void }) {
  const [o, setO] = useState(spec.options);
  useEffect(() => { if (open) setO(spec.options); }, [open, spec.options]);
  return (
    <Modal open={open} onOpenChange={(x) => !x && onClose()} title={t('options.title')} footer={<><Button onClick={onClose}>{t('options.cancel')}</Button><Button variant="primary" onClick={() => { onSave(o); onClose(); }}>{t('options.apply')}</Button></>}>
      {spec.view === 'regionmap' && (
        <Field label={t('options.mapCountry')} hint={t('options.mapCountryHint')}>
          <MapCountrySelect value={o.mapCountry} onChange={(mapCountry) => setO({ ...o, mapCountry })} />
        </Field>
      )}
      <Toggle checked={o.showEmpty} onChange={(v) => setO({ ...o, showEmpty: v })} label={t('options.showEmpty')} />
      <Toggle checked={o.grandTotalRows} onChange={(v) => setO({ ...o, grandTotalRows: v })} label={t('options.totalRows')} />
      <Toggle checked={o.grandTotalCols} onChange={(v) => setO({ ...o, grandTotalCols: v })} label={t('options.totalCols')} />
      <Toggle checked={o.autoRefresh} onChange={(v) => setO({ ...o, autoRefresh: v })} label={t('options.autoRefresh')} />
      <div className="mt-3 grid grid-cols-2 gap-2">
        <Field label={t('options.emptyCells')}><input className={inputCls} value={o.emptyCellText} onChange={(e) => setO({ ...o, emptyCellText: e.target.value })} /></Field>
        <Field label={t('options.colors')}><Select value={o.palette} onChange={(palette) => setO({ ...o, palette })} options={[{ value: 'studio', label: 'Studio' }, { value: 'ocean', label: t('options.ocean') }, { value: 'warm', label: t('options.warm') }, { value: 'mono', label: t('options.mono') }, { value: 'colorblind', label: t('options.colorblind') }]} /></Field>
        <Field label={t('options.legend')}><Select value={o.legend} onChange={(legend) => setO({ ...o, legend })} options={[{ value: 'top', label: t('options.top') }, { value: 'right', label: t('options.right') }, { value: 'bottom', label: t('options.bottom') }, { value: 'none', label: t('options.hidden') }]} /></Field>
      </div>
      <Toggle checked={o.dataLabels} onChange={(v) => setO({ ...o, dataLabels: v })} label={t('options.dataLabels')} />
      <div className="mt-3 grid grid-cols-2 gap-2">
        <Field label={t('options.paper')}><Select value={o.paper ?? 'a4'} onChange={(paper) => setO({ ...o, paper })} options={[{ value: 'a4', label: 'A4' }, { value: 'letter', label: t('options.letter') }, { value: 'a3', label: 'A3' }]} /></Field>
        <Field label={t('options.orientation')}><Select value={o.orientation ?? 'auto'} onChange={(orientation) => setO({ ...o, orientation })} options={[{ value: 'auto', label: t('options.byWidth') }, { value: 'portrait', label: t('options.portrait') }, { value: 'landscape', label: t('options.landscape') }]} /></Field>
      </div>
      {spec.rows.length > 1 && (
        <Field label={t('options.multiBy')} hint={t('options.multiHint')}>
          <Select value={o.multiChartLevel ?? ''} onChange={(v) => setO({ ...o, multiChartLevel: v || null })} options={[{ value: '', label: t('options.single') }, ...spec.rows.map((l) => ({ value: l.level, label: l.caption }))]} />
        </Field>
      )}
    </Modal>
  );
}

export function MdxDialog({ open, onClose, mdx, cube }: { open: boolean; onClose: () => void; mdx: string; cube: string }) {
  return (
    <Modal open={open} onOpenChange={(o) => !o && onClose()} title={t('mdx.title')} description={t('mdx.description', { cube: bracket(cube) })} width={760} footer={<><Button onClick={() => navigator.clipboard?.writeText(mdx)}>{t('mdx.copy')}</Button><Button variant="primary" onClick={onClose}>{t('mdx.close')}</Button></>}>
      <pre className="overflow-auto rounded-md bg-sunken p-3 font-mono text-xs leading-relaxed text-ink">{mdx}</pre>
    </Modal>
  );
}

// ---------------- Drill-through ----------------
export interface Drill {
  plan: DetailsPlan;
  /** The clicked number. */
  value: number | null;
  title: string;
  note?: string;
  /** For a total worked out on screen from the rows shown (a sum, an average…), which one: the cube never made it. */
  shown?: string;
}

export function DrillThroughDialog({ open, onClose, catalog, drill, measureCaption }: { open: boolean; onClose: () => void; catalog: string; drill: Drill | null; measureCaption: (u: string) => string }) {
  const { title = '', note } = drill ?? {};
  // "show them anyway" holds for the cell it was said about
  const [agreed, setAgreed] = useState<Drill | null>(null);
  const prepared = useQuery({
    queryKey: ['details', catalog, drill?.plan],
    queryFn: async () => {
      const found = await detailsQuery(drill!.plan, (mdx) => olapApi.query(catalog, mdx));
      const cell = found.mdx ? (await olapApi.query(catalog, found.mdx)).cells[0]?.[0] : undefined;
      return { ...found, value: cell?.[0] ?? null };
    },
    enabled: open && !!drill,
    retry: false,
  });
  const p = prepared.data;
  const leftOut = p?.leftOut.map((f) => describeFilter(f, measureCaption)).join('; ');
  const number = (v: unknown) => (typeof v === 'number' ? new Intl.NumberFormat(currentLocale()).format(v) : t('drill.emptyValue'));
  const differs = !!p?.mdx && !leftOut && !sameNumber(p.value, drill?.value);
  const mdx = p?.mdx && (!leftOut || agreed === drill) ? p.mdx : null;
  const q = useQuery({ queryKey: ['drill', catalog, mdx], queryFn: () => olapApi.drillThrough(catalog, mdx!, 500), enabled: open && !!mdx, retry: false });
  // the server's reason why the rows don't add up; it replaces the messages that only say that they don't
  const why = (q.data as { note?: string } | undefined)?.note;
  const csv = () => {
    if (!q.data) return;
    const esc = (v: unknown) => (v === null || v === undefined ? '' : /[",\n]/.test(String(v)) ? `"${String(v).replace(/"/g, '""')}"` : String(v));
    const text = [q.data.columns, ...q.data.rows].map((r) => r.map(esc).join(',')).join('\r\n');
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
    a.download = 'details.csv';
    a.click();
  };
  return (
    <Modal open={open} onOpenChange={(o) => !o && onClose()} title={t('drill.title')} description={title} width={980} footer={<><Button onClick={csv} disabled={!q.data}>{t('drill.download')}</Button><Button variant="primary" onClick={onClose}>{t('drill.close')}</Button></>}>
      {(prepared.isLoading || q.isLoading) && <Spinner label={t('drill.fetching')} />}
      {(prepared.error || q.error) && <div className="rounded-md border border-danger/30 bg-danger/5 p-3 text-sm text-danger">{((prepared.error ?? q.error) as Error).message}</div>}
      {p && !p.mdx && <div className="text-sm text-ink-soft">{t('drill.noRows')}</div>}
      {leftOut && (
        <div role="alert" className="mb-2 rounded-md border border-line bg-sunken p-3 text-sm text-ink">
          <p>{t('drill.tooMany', { filters: leftOut })}</p>
          {!mdx && <Button className="mt-2" onClick={() => setAgreed(drill)}>{t('drill.showAnyway')}</Button>}
        </div>
      )}
      {why && <div role="alert" className="mb-2 rounded-md border border-line bg-sunken p-3 text-sm text-ink">{why}</div>}
      {differs && !q.isLoading && !why && drill?.shown && (
        <div role="alert" className="mb-2 rounded-md border border-line bg-sunken p-3 text-sm text-ink">
          {t('drill.shown', { total: drill.shown, made: number(p?.value), clicked: number(drill.value) })}
        </div>
      )}
      {differs && !q.isLoading && !why && !drill?.shown && (
        <div role="alert" className="mb-2 rounded-md border border-line bg-sunken p-3 text-sm text-ink">
          {t('drill.differs', { made: number(p?.value), clicked: number(drill?.value) })}
        </div>
      )}
      {q.data && (
        <>
          <div className="mb-2 text-xs text-ink-soft">{t(q.data.truncated ? 'drill.rowsTruncated' : 'drill.rows', { count: q.data.rows.length })}{note && !why ? ` · ${note}` : ''}</div>
          <div className="max-h-[55vh] overflow-auto rounded-md border border-line">
            <table className="pivot w-full text-xs">
              <thead><tr>{q.data.columns.map((c) => <th key={c}>{c}</th>)}</tr></thead>
              <tbody>{q.data.rows.map((r, i) => <tr key={i}>{r.map((v, j) => <td key={j} className={typeof v === 'number' ? 'num' : ''}>{v === null ? '' : String(v)}</td>)}</tr>)}</tbody>
            </table>
          </div>
        </>
      )}
    </Modal>
  );
}

/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { DndContext, DragOverlay, PointerSensor, useSensor, useSensors, type DragEndEvent, type DragStartEvent } from '@dnd-kit/core';
import {
  BarChart3,
  Code2,
  Download,
  Filter as FilterIcon,
  PanelLeft,
  PanelLeftClose,
  RefreshCw,
  Settings2,
  Table2,
  Undo2,
  Redo2,
  X,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { AppHeader } from '@studio/common/components/AppHeader';
import type { ChartHandle } from '@studio/common/components/Chart';
import { FileDialog } from '@studio/common/components/FileDialog';
import { DataPicker } from '@studio/common/components/DataPicker';
import { choiceName } from '@studio/common/lib/dataPicker';
import { Button, Divider, Empty, ErrorBox, IconButton, Menu, PointMenu, Spinner, toast, type MenuItem } from '@studio/common/components/ui';
import { olapApi } from '@studio/common/lib/api';
import { CHART_TYPES, chartChoices, chartMeasures } from '@studio/common/lib/chart';
import { COND_LABELS } from '@studio/common/lib/format';
import { download, downloadDataUrl, pivotToCsv, pivotToPlainCsv, printHtml, safeName } from '@studio/common/lib/export';
import { pivotToXlsx } from '@studio/common/lib/xlsx';
import { serverExport } from '@studio/common/lib/schedule';
import { ScheduleDialog } from '@studio/common/components/ScheduleDialog';
import type { ScheduleToggle } from '@studio/common/lib/schedule';
import { analysisExec } from '@studio/common/analyzer/exec';
import { cellMembers, cellTotal, detailsPlan } from '@studio/common/lib/details';
import { measureName, buildMdx } from '@studio/common/lib/mdx';
import { isAdditive } from '@studio/common/lib/totals';
import type { PivotHeaderCell } from '@studio/common/lib/pivot';
import { studioUrl } from '@studio/common/lib/route';
import type { AnalysisSpec, CondFormat, CubeMeta, CubeRef, LevelField, MeasureField, OlapFilter } from '@studio/common/lib/types';
import { AnalysisView } from '@studio/common/analyzer/AnalysisView';
import { CalcMeasureDialog, DerivedMeasureDialog, DrillThroughDialog, type Drill, FilterDialog, MdxDialog, MeasureFormatDialog, OptionsDialog, TrendDialog, describeFilter } from './dialogs';
import { FieldList, LayoutPanel } from '@studio/common/analyzer/FieldPanels';
import { PromptBar, PromptDialog } from './PromptBar';
import { ChartTypeGrid } from './ChartTypeGrid';
import { TooManyValues, isTooManyValues } from '@studio/common/components/TooManyValues';
import { applyPrompts, changedValues, exportRequest, isPrompt, promptFilters, readPromptValues, writePromptValues, type MemberFilter, type PromptValues } from './prompts';
import {
  addMeasure,
  levelIndex,
  newSpec,
  placeLevel,
  removeLevel,
  removeMeasure,
  setLevelSort,
  setMeasureSort,
  toLevelField,
  toMeasureField,
  updateLevel,
  updateMeasure,
  type DragItem,
  type Zone,
} from '@studio/common/analyzer/fields';
import { depthLookup, useAnalysisResult, useCubeMeta } from '@studio/common/analyzer/useAnalysis';
import { useFileDocument } from '@studio/common/lib/useFile';
import { uid } from '@studio/common/lib/history';
import { analyticsTexts as t } from '../i18n/analytics';
import { withNodes } from './withNodes';

/** CWBA-500: a CSV schedule can leave out subtotals and grand totals (TableBackgroundAction reads csvPlainRows). */
const PLAIN_ROWS: ScheduleToggle = {
  param: 'csvPlainRows',
  get label() { return t('plainRows.label'); },
  get hint() { return t('plainRows.hint'); },
  formats: ['csv'],
};

export function AnalyzerApp({ path, mode: initialMode }: { path: string | null; mode: 'edit' | 'view' }) {
  const file = useFileDocument<AnalysisSpec>('analysis', path);
  const spec = file.doc.value;
  const meta = useCubeMeta(spec?.catalog, spec?.cube);

  if (file.loading) return <Centered><Spinner label={t('loading.analysis')} /></Centered>;
  if (file.loadError) return <ErrorBox error={file.loadError} />;
  if (!spec) return <StartPicker onPick={(c, title) => file.doc.replace(newSpec(c.catalog, c.cube, title))} />;
  if (meta.error) return <ErrorBox error={meta.error} />;
  if (!meta.data) return <Centered><Spinner label={t('loading.cube')} /></Centered>;
  return <Workspace file={file} spec={spec} meta={meta.data} initialMode={initialMode} />;
}

function Centered({ children }: { children: React.ReactNode }) {
  return <div className="flex h-full items-center justify-center">{children}</div>;
}

/**
 * A new analysis starts with its data: the data picker every Studio tool shares (CWBA-830), shown on the page. Analysis
 * reads cubes, so it offers cubes and the datasets that publish one; the lists are the user's own.
 */
function StartPicker({ onPick }: { onPick: (c: CubeRef, title: string) => void }) {
  return (
    <div className="mx-auto flex h-full w-full max-w-4xl flex-col px-6 py-10">
      <h1 className="text-2xl font-semibold text-ink">{t('cubePicker.title')}</h1>
      <p className="mt-1 mb-6 text-ink-soft">{t('cubePicker.intro')}</p>
      <DataPicker
        inline
        open
        // CWBA-1271: datasets and data sources in one list, so the user starts from whichever they want
        oneList
        onClose={() => {}}
        kinds={['dataset', 'cube']}
        title={t('cubePicker.title')}
        confirmLabel={t('cubePicker.start')}
        onPick={(c) => {
          const cube = c.kind === 'cube' ? c.cube : c.kind === 'dataset' ? c.cube : undefined;
          if (cube) onPick(cube, choiceName(c));
        }}
      />
    </div>
  );
}

type FileDoc = ReturnType<typeof useFileDocument<AnalysisSpec>>;

function Workspace({ file, spec, meta, initialMode }: { file: FileDoc; spec: AnalysisSpec; meta: CubeMeta; initialMode: 'edit' | 'view' }) {
  const [mode, setMode] = useState(initialMode);
  const [panels, setPanels] = useState(true);
  const [committed, setCommitted] = useState(spec);
  const live = spec.options.autoRefresh ? spec : committed;
  // prompts (CWBA-202): in view mode the viewer's choices replace the saved members of "Ask viewers" filters
  const [promptValues, setPromptValues] = useState<PromptValues>(() => readPromptValues(window.location.hash, spec).values);
  useEffect(() => {
    const { ignored } = readPromptValues(window.location.hash, spec);
    if (ignored) toast(t('link.ignored', { count: ignored }), 'error');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  const prompts = promptFilters(spec);
  const viewed = useMemo(() => (mode === 'view' ? applyPrompts(live, promptValues) : live), [mode, live, promptValues]);
  useEffect(() => {
    const hash = writePromptValues(window.location.hash, changedValues(spec, promptValues));
    if (hash !== window.location.hash && !(hash === '' && window.location.hash === '#')) window.history.replaceState(window.history.state, '', `${window.location.pathname}${window.location.search}${hash}`);
  }, [spec, promptValues]);
  const [promptDlg, setPromptDlg] = useState<MemberFilter | null>(null);
  const result = useAnalysisResult(viewed, meta);
  const set = file.doc.set;
  const idx = useMemo(() => levelIndex(meta), [meta]);
  const chartRef = useRef<ChartHandle | null>(null);
  const [openDlg, setOpenDlg] = useState(false);
  const [menu, setMenu] = useState<{ at: { x: number; y: number }; items: MenuItem[] } | null>(null);
  const [dragging, setDragging] = useState<string | null>(null);

  // dialogs
  const [filterDlg, setFilterDlg] = useState<{ level: LevelField; existing?: OlapFilter | null; tab?: 'list' | 'contains' | 'measure' | 'topN' } | null>(null);
  const [fmtDlg, setFmtDlg] = useState<MeasureField | null>(null);
  const [calcDlg, setCalcDlg] = useState<{ existing?: MeasureField | null } | null>(null);
  const [derivedDlg, setDerivedDlg] = useState<MeasureField | null>(null);
  const [trendDlg, setTrendDlg] = useState<MeasureField | null>(null);
  const [optionsDlg, setOptionsDlg] = useState(false);
  const [mdxDlg, setMdxDlg] = useState(false);
  const [drill, setDrill] = useState<Drill | null>(null);
  const [scheduleOpen, setScheduleOpen] = useState(false);

  /** Execution snapshot saved with the file so the server can run it (schedules, server PDF). */
  const withExec = useCallback((s: AnalysisSpec): AnalysisSpec => ({ ...s, exec: analysisExec(s, meta) }), [meta]);
  const { setPrepare, setReadOnly } = file;
  useEffect(() => {
    setPrepare(withExec);
    return () => setPrepare(null);
  }, [setPrepare, withExec]);
  // View mode explores without saving (CWBA-860): Keep only, Exclude, drill and filter chips change the page, but
  // Ctrl+S saves nothing until the user switches to Edit.
  useEffect(() => setReadOnly(mode === 'view'), [setReadOnly, mode]);

  const levelField = useCallback((level: string): LevelField | null => {
    const inSpec = [...spec.rows, ...spec.columns].find((l) => l.level === level);
    if (inSpec) return inSpec;
    const m = idx.get(level);
    return m ? toLevelField(m.level, m.hierarchy) : null;
  }, [spec, idx]);
  const measureCaption = useCallback((u: string) => meta.measures.find((m) => m.uniqueName === u)?.caption ?? spec.measures.find((m) => measureName(m) === u)?.caption ?? u, [meta, spec]);

  const upsertFilter = (f: OlapFilter) =>
    set((s) => ({ ...s, filters: s.filters.some((x) => x.id === f.id) ? s.filters.map((x) => (x.id === f.id ? f : x)) : [...s.filters.filter((x) => !(x.level === f.level && x.kind === f.kind && (f.kind === 'members' || f.kind === 'captions'))), f] }));

  // ---------- drag & drop ----------
  const sensors = useSensors(useSensor(PointerSensor, { activationConstraint: { distance: 5 } }));
  const accept = (item: DragItem, zone: Zone, index?: number) => {
    if (item.from === 'list') {
      if (item.kind === 'level') {
        const lf = toLevelField(item.level, item.hierarchy);
        if (zone === 'filters') setFilterDlg({ level: lf });
        else if (zone === 'rows' || zone === 'columns') set((s) => placeLevel(s, lf, zone, index));
        else toast(t('drop.levels'), 'error');
      } else {
        if (zone === 'measures') set((s) => (s.measures.some((m) => m.kind === 'base' && m.base === item.measure.uniqueName) ? s : addMeasure(s, toMeasureField(item.measure), index)));
        else toast(t('drop.measures'), 'error');
      }
      return;
    }
    if (item.kind === 'level' && (item.from === 'rows' || item.from === 'columns')) {
      const lf = spec[item.from][item.index];
      if (!lf) return;
      if (zone === 'rows' || zone === 'columns') set((s) => placeLevel(s, lf, zone, index));
      else if (zone === 'filters') setFilterDlg({ level: lf });
    } else if (item.kind === 'measure' && zone === 'measures') {
      set((s) => {
        const list = [...s.measures];
        const [m] = list.splice(item.index, 1);
        list.splice(index === undefined ? list.length : index > item.index ? index - 1 : index, 0, m);
        return { ...s, measures: list };
      });
    }
  };
  const onDragEnd = (e: DragEndEvent) => {
    setDragging(null);
    const item = e.active.data.current as DragItem | undefined;
    const over = e.over?.data.current as { zone?: Zone; before?: DragItem } | undefined;
    if (!item || !over) return;
    if (over.zone) accept(item, over.zone);
    else if (over.before && 'index' in over.before) accept(item, over.before.from as Zone, over.before.index);
  };
  const onDragStart = (e: DragStartEvent) => {
    const item = e.active.data.current as DragItem;
    setDragging(item.from === 'list' ? (item.kind === 'level' ? item.level.caption : item.measure.caption) : item.kind === 'level' ? spec[item.from as 'rows' | 'columns']?.[item.index]?.caption ?? '' : spec.measures[item.index]?.caption ?? '');
  };

  // ---------- menus ----------
  const hierarchyLevels = (hier: string) => meta.dimensions.flatMap((d) => d.hierarchies).find((h) => h.uniqueName === hier)?.levels ?? [];
  const levelMenu = (level: string, axis: 'rows' | 'columns'): MenuItem[] => {
    const lf = levelField(level)!;
    const list = spec[axis];
    const i = list.findIndex((l) => l.level === level);
    const others = hierarchyLevels(lf.hierarchy).filter((l) => !list.some((x) => x.level === l.uniqueName));
    return [
      { label: t('levelMenu.sortAsc'), checked: lf.sort === 'ASC', onSelect: () => set((s) => setLevelSort(s, level, 'ASC')) },
      { label: t('levelMenu.sortDesc'), checked: lf.sort === 'DESC', onSelect: () => set((s) => setLevelSort(s, level, 'DESC')) },
      ...(lf.sort ? [{ label: t('levelMenu.clearSort'), onSelect: () => set((s) => setLevelSort(s, level, null)) }] : []),
      { separator: true },
      { label: t('levelMenu.filter'), onSelect: () => setFilterDlg({ level: lf }) },
      { label: t('levelMenu.topN'), onSelect: () => setFilterDlg({ level: lf, tab: 'topN' }) },
      ...(axis === 'rows' && i < list.length - 1 ? [{ label: t('levelMenu.subtotals'), checked: !!lf.showSubtotals, onSelect: () => set((s) => updateLevel(s, level, { showSubtotals: !lf.showSubtotals })) }] : []),
      ...(others.length ? [{ label: t('levelMenu.alsoShow'), children: others.map((o) => ({ label: o.caption, onSelect: () => set((s) => placeLevel(s, toLevelField(o, lf.hierarchy), axis, o.depth > (idx.get(level)?.level.depth ?? 0) ? i + 1 : i)) })) }] : []),
      { separator: true },
      { label: axis === 'rows' ? t('levelMenu.toColumns') : t('levelMenu.toRows'), onSelect: () => set((s) => placeLevel(s, lf, axis === 'rows' ? 'columns' : 'rows')) },
      { label: t('levelMenu.remove'), danger: true, onSelect: () => set((s) => removeLevel(s, level)) },
    ];
  };
  const measureMenu = (id: string): MenuItem[] => {
    const m = spec.measures.find((x) => x.id === id)!;
    const firstRow = spec.rows[spec.rows.length - 1] ?? spec.rows[0];
    return [
      { label: t('measureMenu.nameFormat'), onSelect: () => setFmtDlg(m) },
      { label: t('measureMenu.conditional'), children: (Object.keys(COND_LABELS) as CondFormat[]).map((k) => ({ label: COND_LABELS[k], checked: (m.conditional ?? 'none') === k, onSelect: () => set((s) => updateMeasure(s, id, { conditional: k })) })) },
      { separator: true },
      { label: t('measureMenu.sortHigh'), checked: m.sort === 'DESC', onSelect: () => set((s) => setMeasureSort(s, id, 'DESC')) },
      { label: t('measureMenu.sortLow'), checked: m.sort === 'ASC', onSelect: () => set((s) => setMeasureSort(s, id, 'ASC')) },
      ...(m.sort ? [{ label: t('measureMenu.clearSort'), onSelect: () => set((s) => setMeasureSort(s, id, null)) }] : []),
      { separator: true },
      ...(firstRow
        ? [
            { label: t('measureMenu.filterBy', { level: firstRow.caption }), onSelect: () => setFilterDlg({ level: firstRow, tab: 'measure' as const }) },
            { label: t('measureMenu.topBy', { level: firstRow.caption }), onSelect: () => setFilterDlg({ level: firstRow, tab: 'topN' as const }) },
          ]
        : []),
      {
        label: t('measureMenu.addDerived'),
        children: [
          { label: t('measureMenu.derived'), disabled: m.kind !== 'base', onSelect: () => setDerivedDlg(m) },
          { label: t('measureMenu.trend'), disabled: m.kind !== 'base', onSelect: () => setTrendDlg(m) },
          { label: t('measureMenu.calc'), onSelect: () => setCalcDlg({}) },
        ],
      },
      ...(m.kind === 'calc' ? [{ label: t('measureMenu.editFormula'), onSelect: () => setCalcDlg({ existing: m }) }] : []),
      { label: t('measureMenu.hideInChart'), checked: !!m.hideInChart, onSelect: () => set((s) => updateMeasure(s, id, { hideInChart: !m.hideInChart })) },
      { separator: true },
      { label: t('measureMenu.remove'), danger: true, onSelect: () => set((s) => removeMeasure(s, id)) },
    ];
  };
  const filterMenu = (id: string): MenuItem[] => {
    const f = spec.filters.find((x) => x.id === id)!;
    return [
      { label: t('filterMenu.edit'), onSelect: () => setFilterDlg({ level: levelField(f.level)!, existing: f }) },
      ...(f.kind === 'members' ? [{ label: f.prompt ? t('filterMenu.askOn') : t('filterMenu.ask'), checked: !!f.prompt, onSelect: () => setPromptDlg(f) }] : []),
      { label: t('filterMenu.remove'), danger: true, onSelect: () => set((s) => ({ ...s, filters: s.filters.filter((x) => x.id !== id) })) },
    ];
  };
  const memberMenu = (cell: PivotHeaderCell): MenuItem[] => {
    const m = cell.member!;
    const lf = cell.level;
    const levels = hierarchyLevels(lf.hierarchy);
    const next = levels.find((l) => l.depth === (idx.get(lf.level)?.level.depth ?? 0) + 1);
    const axis: 'rows' | 'columns' = spec.rows.some((r) => r.level === lf.level) ? 'rows' : 'columns';
    const keep = (mode: 'include' | 'exclude') => upsertFilter({ id: uid('f'), kind: 'members', mode, level: lf.level, hierarchy: lf.hierarchy, caption: lf.caption, members: [{ u: m.u, c: m.c }] });
    return [
      { label: t('memberMenu.keepOnly', { member: m.c }), onSelect: () => keep('include') },
      { label: t('memberMenu.exclude', { member: m.c }), onSelect: () => keep('exclude') },
      ...(next
        ? [
            { label: t('memberMenu.keepAndShow', { member: m.c, level: next.caption }), onSelect: () => { keep('include'); set((s) => placeLevel(s, toLevelField(next, lf.hierarchy), axis, s[axis].findIndex((x) => x.level === lf.level) + 1)); } },
            { label: t('memberMenu.drillDown', { level: next.caption }), onSelect: () => set((s) => (s[axis].some((x) => x.level === next.uniqueName) ? s : placeLevel(s, toLevelField(next, lf.hierarchy), axis, s[axis].findIndex((x) => x.level === lf.level) + 1))) },
          ]
        : []),
    ];
  };
  const openMenu = (items: MenuItem[], at: { x: number; y: number }) => setMenu({ items, at });

  /** Drill-through for one cell, total or not, with every filter as the viewer sees it (CWBA-408). */
  const cellMenu = (r: number, c: number): MenuItem[] => {
    const model = result.model;
    const row = model?.rows[r];
    const col = model?.columns[c];
    if (!model || !row || !col) return [];
    const at = cellMembers(model, r, c);
    // subtotals, grand totals and the total column too (CWBA-501); a total with no value has nothing behind it
    const total = cellTotal(model, r, c);
    if (total && row.values[c] === null) return [];
    const base = col.measure.kind === 'base' ? col.measure.base : undefined;
    return [
      {
        label: base ? t('cellMenu.details') : t('cellMenu.storedOnly'),
        disabled: !base,
        onSelect: () =>
          base &&
          setDrill({
            plan: detailsPlan(viewed, meta, depthLookup(meta), base, at),
            value: row.values[c],
            title: t(total ? 'cellMenu.titleTotal' : 'cellMenu.title', { measure: col.measure.caption, total: total?.name, members: at.map((m) => m.c).join(' · ') || t('cellMenu.all') }),
            note: isAdditive(col.measure, meta) ? undefined : t('cellMenu.notSum'),
            shown: total && total.type !== 'AGG' ? total.name : undefined,
          }),
      },
    ];
  };

  // ---------- validation for calculated measures ----------
  const validateCalc = async (m: MeasureField) => {
    try {
      const probe: AnalysisSpec = { ...spec, measures: [...spec.measures.filter((x) => x.id !== m.id), m] };
      const mdx = buildMdx({ ...probe, rows: probe.rows.slice(0, 1), columns: [], filters: [] }, meta.cube, (l) => idx.get(l)?.level.depth ?? 0).mdx;
      await olapApi.query(spec.catalog, mdx);
      return null;
    } catch (e) {
      return (e as Error).message;
    }
  };

  // ---------- export ----------
  const exportItems: MenuItem[] = [
    { label: t('export.csv'), disabled: !result.model, onSelect: () => result.model && download(`${safeName(spec.title)}.csv`, pivotToCsv(result.model), 'text/csv') },
    // CWBA-500: for loading into another program, without what the table adds up
    { label: t('export.csvPlain'), disabled: !result.model, onSelect: () => result.model && download(`${safeName(spec.title)}.csv`, pivotToPlainCsv(result.model), 'text/csv') },
    { label: t('export.excel'), disabled: !result.model, onSelect: () => result.model && pivotToXlsx(`${safeName(spec.title)}.xlsx`, result.model).catch((e) => toast(String(e), 'error')) },
    { label: t('export.png'), disabled: spec.view === 'table' || spec.view === 'kpi' || !!spec.options.multiChartLevel, onSelect: () => { const u = chartRef.current?.toDataURL(); if (u) downloadDataUrl(`${safeName(spec.title)}.png`, u); } },
    {
      label: t('export.pdf'),
      disabled: !result.model,
      onSelect: () => {
        // what is on screen: the fields last run, with this viewer's choices, which the server checks (CWBA-408)
        const { file, choices } = exportRequest({ ...live, title: spec.title, view: spec.view, options: spec.options }, mode === 'view' ? promptValues : {}, (s) => analysisExec(s, meta));
        const png = spec.view !== 'table' && spec.view !== 'kpi' && !spec.options.multiChartLevel ? chartRef.current?.toDataURL() : null;
        serverExport('pdf', file, `${safeName(spec.title)}.pdf`, png, choices).catch((e) => toast((e as Error).message, 'error'));
      },
    },
    {
      label: t('export.print'),
      disabled: !result.model,
      onSelect: () => {
        const img = spec.view !== 'table' && spec.view !== 'kpi' ? chartRef.current?.toDataURL() : null;
        const tableHtml = document.querySelector('.pivot')?.outerHTML ?? '';
        if (!printHtml(spec.title, img ? `<img src="${img}">` : tableHtml)) toast(t('export.popups'), 'error');
      },
    },
  ];

  const edit = mode === 'edit';
  const chartMode = spec.view !== 'table';
  const ready = spec.measures.length > 0;
  // a type that can't show the chosen measures says so in the menu (CWBA-417)
  const choices = chartChoices(chartMeasures(spec, meta));

  return (
    <div className="flex h-full flex-col">
      <AppHeader
        kind="analysis"
        title={spec.title}
        onTitle={(title) => set((s) => ({ ...s, title }))}
        path={file.path}
        dirty={file.dirty}
        mode={mode}
        onMode={setMode}
        onOpen={() => setOpenDlg(true)}
        onSave={file.save}
        onSaveAs={() => file.setSaveAsOpen(true)}
        onSchedule={() => setScheduleOpen(true)}
        right={
          <>
            <Menu items={exportItems} align="end" trigger={<Button size="sm" variant="ghost"><Download size={15} /> {t('export.button')}</Button>} />
          </>
        }
      >
        {edit && (
          <>
            <IconButton label={t('toolbar.undo')} disabled={!file.doc.canUndo} onClick={file.doc.undo}><Undo2 size={17} /></IconButton>
            <IconButton label={t('toolbar.redo')} disabled={!file.doc.canRedo} onClick={file.doc.redo}><Redo2 size={17} /></IconButton>
            <Divider vertical />
            <IconButton label={panels ? t('toolbar.hidePanels') : t('toolbar.showPanels')} onClick={() => setPanels(!panels)}>{panels ? <PanelLeftClose size={17} /> : <PanelLeft size={17} />}</IconButton>
          </>
        )}
        <Divider vertical />
        <Button size="sm" variant="ghost" active={spec.view === 'table'} aria-pressed={spec.view === 'table'} onClick={() => set((s) => ({ ...s, view: 'table' }))}><Table2 size={16} /> {t('toolbar.table')}</Button>
        {/* CWBA-785 AN3: every chart type in one grid of pictures, not a menu of groups */}
        <ChartTypeGrid
          label={t('toolbar.chart')}
          choices={choices}
          value={spec.view}
          onChoose={(id) => {
            set((s) => ({ ...s, view: id }));
            // CWBA-857: a region map needs its country first, so Report options opens with the country field
            if (id === 'regionmap' && !spec.options.mapCountry) setOptionsDlg(true);
          }}
          trigger={<Button size="sm" variant="ghost" active={chartMode}><BarChart3 size={16} /> {chartMode ? CHART_TYPES.find((c) => c.id === spec.view)?.label : t('toolbar.chart')}</Button>}
        />
        {edit && (
          <>
            <Divider vertical />
            {!spec.options.autoRefresh && (
              <Button size="sm" variant="primary" onClick={() => setCommitted(spec)} disabled={committed === spec}><RefreshCw size={14} /> {t('toolbar.refresh')}</Button>
            )}
            <Menu
              items={[
                { label: t('toolbar.reportOptions'), onSelect: () => setOptionsDlg(true) },
                { label: t('toolbar.autoRefresh'), checked: spec.options.autoRefresh, onSelect: () => { setCommitted(spec); set((s) => ({ ...s, options: { ...s.options, autoRefresh: !s.options.autoRefresh } })); } },
                { label: t('toolbar.newCalc'), onSelect: () => setCalcDlg({}) },
                { label: t('toolbar.viewMdx'), icon: <Code2 size={14} />, disabled: !result.mdx, onSelect: () => setMdxDlg(true) },
                { separator: true },
                { label: t('toolbar.reset'), danger: true, onSelect: () => set((s) => ({ ...s, rows: [], columns: [], measures: [], filters: [] })) },
              ]}
              trigger={<IconButton label={t('toolbar.more')}><Settings2 size={17} /></IconButton>}
            />
          </>
        )}
      </AppHeader>

      <DndContext sensors={sensors} onDragStart={onDragStart} onDragEnd={onDragEnd} onDragCancel={() => setDragging(null)}>
        <div className="flex min-h-0 flex-1">
          {edit && panels && (
            <>
              <aside className="no-print w-60 shrink-0 border-r border-line bg-surface"><FieldList meta={meta} spec={spec} onAdd={(item, zone) => accept(item, zone)} /></aside>
              <aside className="no-print w-60 shrink-0 border-r border-line bg-canvas">
                <LayoutPanel
                  spec={spec}
                  chartMode={chartMode}
                  levelMenu={levelMenu}
                  measureMenu={measureMenu}
                  filterMenu={filterMenu}
                  onRemoveLevel={(l) => set((s) => removeLevel(s, l))}
                  onRemoveMeasure={(id) => set((s) => removeMeasure(s, id))}
                  onRemoveFilter={(id) => set((s) => ({ ...s, filters: s.filters.filter((f) => f.id !== id) }))}
                  filterLabel={(id) => { const f = spec.filters.find((x) => x.id === id); return f ? describeFilter(f, measureCaption) : ''; }}
                />
              </aside>
            </>
          )}
          <main className="flex min-w-0 flex-1 flex-col bg-surface">
            {!edit && prompts.length > 0 && (
              <PromptBar
                prompts={prompts}
                values={promptValues}
                catalog={spec.catalog}
                cube={spec.cube}
                onChange={(id, v) => setPromptValues((p) => ({ ...p, [id]: v }))}
                onReset={() => setPromptValues({})}
                changed={Object.keys(changedValues(spec, promptValues)).length > 0}
              />
            )}
            {spec.filters.filter((f) => edit || !isPrompt(f)).length > 0 && (
              <div className="flex flex-wrap items-center gap-1.5 border-b border-line px-3 py-2">
                <FilterIcon size={14} className="text-ink-soft" />
                {spec.filters.filter((f) => edit || !isPrompt(f)).map((f) => (
                  <span key={f.id} className="inline-flex items-center gap-1 rounded-full border border-line bg-sunken px-2.5 py-0.5 text-xs text-ink">
                    <button className="hover:text-accent" onClick={() => setFilterDlg({ level: levelField(f.level)!, existing: f })}>{describeFilter(f, measureCaption)}</button>
                    {edit && isPrompt(f) && <button className="text-xs font-medium uppercase tracking-wide text-accent" title={t('filterBar.viewersChoose', { label: f.prompt.label })} onClick={() => setPromptDlg(f)}>{t('filterBar.asksViewers')}</button>}
                    {edit && <button aria-label={t('filterBar.remove')} className="text-ink-faint hover:text-danger" onClick={() => set((s) => ({ ...s, filters: s.filters.filter((x) => x.id !== f.id) }))}><X size={12} /></button>}
                  </span>
                ))}
              </div>
            )}
            <div className="flex items-center justify-between px-3 py-1.5 text-xs text-ink-soft">
              <span>{result.model ? t('status.size', { rows: result.model.rowCount, columns: result.model.colCount }) : ''}{result.totalsProblem && <span className="ml-2 text-danger" role="status">{result.totalsProblem}</span>}</span>
              <span className="flex items-center gap-2">
                {result.loading && <Spinner />}
                {result.elapsedMs !== undefined && !result.loading && t('status.elapsed', { ms: String(result.elapsedMs) })}
              </span>
            </div>
            <div className="relative min-h-0 flex-1 overflow-hidden px-3 pb-3">
              {!ready ? (
                <Empty icon={<BarChart3 size={40} />} title={t('empty.title')}>
                  {withNodes((v) => t('empty.body', v), { measure: <b>{meta.measures[0]?.caption ?? t('empty.sampleMeasure')}</b>, measures: <b>{t('empty.measures')}</b>, rows: <b>{t('empty.rows')}</b> })}
                </Empty>
              ) : result.buildError ? (
                <ErrorBox error={result.buildError} />
              ) : isTooManyValues(result.queryError) ? (
                <TooManyValues size={result.queryError.size} rows={spec.rows} columns={spec.columns} />
              ) : result.queryError ? (
                <ErrorBox error={result.queryError} />
              ) : result.model && result.model.rows.every((r) => r.kind !== 'data') ? (
                <Empty icon={<FilterIcon size={36} />} title={t('empty.noData')}>
                  {spec.filters.some((f) => f.kind === 'relativeDate' && !f.asOf)
                    ? t('empty.relativeDate')
                    : t('empty.widen')}
                </Empty>
              ) : result.model ? (
                <AnalysisView
                  model={result.model}
                  view={spec.view}
                  options={spec.options}
                  chartRef={chartRef}
                  handlers={{
                    onMemberMenu: (cell, e) => openMenu(memberMenu(cell), { x: e.clientX, y: e.clientY }),
                    onLevelMenu: edit ? (l, axis, e) => openMenu(levelMenu(l.level, axis), { x: e.clientX, y: e.clientY }) : undefined,
                    onMeasureMenu: edit ? (m, e) => openMenu(measureMenu(m.id), { x: e.clientX, y: e.clientY }) : undefined,
                    onCellMenu: (r, c, e) => {
                      const items = cellMenu(r, c);
                      if (items.length) openMenu(items, { x: e.clientX, y: e.clientY });
                    },
                  }}
                  onPoint={(cell, at) => cell?.member && openMenu(memberMenu(cell), at)}
                />
              ) : (
                <Centered><Spinner label={t('loading.query')} /></Centered>
              )}
            </div>
          </main>
        </div>
        <DragOverlay dropAnimation={null}>{dragging && <div className="chip chip-level shadow-lg">{dragging}</div>}</DragOverlay>
      </DndContext>

      <PointMenu at={menu?.at ?? null} items={menu?.items ?? []} onClose={() => setMenu(null)} />
      <FilterDialog open={!!filterDlg} onClose={() => setFilterDlg(null)} spec={spec} meta={meta} level={filterDlg?.level ?? null} existing={filterDlg?.existing} initialTab={filterDlg?.tab} onSave={upsertFilter} />
      <MeasureFormatDialog open={!!fmtDlg} onClose={() => setFmtDlg(null)} measure={fmtDlg} onSave={(p) => fmtDlg && set((s) => updateMeasure(s, fmtDlg.id, p))} />
      <CalcMeasureDialog open={!!calcDlg} onClose={() => setCalcDlg(null)} meta={meta} spec={spec} existing={calcDlg?.existing} validate={validateCalc} onSave={(m) => set((s) => (s.measures.some((x) => x.id === m.id) ? updateMeasure(s, m.id, m) : addMeasure(s, m)))} />
      <DerivedMeasureDialog open={!!derivedDlg} onClose={() => setDerivedDlg(null)} base={derivedDlg} onSave={(m) => set((s) => addMeasure(s, m))} />
      <TrendDialog open={!!trendDlg} onClose={() => setTrendDlg(null)} base={trendDlg} spec={spec} meta={meta} onSave={(m) => set((s) => addMeasure(s, m))} />
      <OptionsDialog open={optionsDlg} onClose={() => setOptionsDlg(false)} spec={spec} onSave={(o) => set((s) => ({ ...s, options: o }))} />
      <DrillThroughDialog open={!!drill} onClose={() => setDrill(null)} catalog={spec.catalog} drill={drill} measureCaption={measureCaption} />
      <ScheduleDialog
        open={scheduleOpen}
        onClose={() => setScheduleOpen(false)}
        path={file.dirty ? null : file.path}
        title={spec.title}
        format={spec.options.scheduleFormat ?? 'pdf'}
        params={spec.filters.flatMap((f) =>
          f.kind === 'members' ? [{ name: f.id, label: f.caption, values: f.members, mode: f.mode, source: { type: 'olap' as const, catalog: spec.catalog, cube: spec.cube, level: f.level } }] : [],
        )}
        alertFields={spec.measures.map((m) => ({ key: measureName(m), label: m.caption }))}
        toggles={[PLAIN_ROWS]}
      />
      <PromptDialog
        filter={promptDlg}
        onClose={() => setPromptDlg(null)}
        onSave={(prompt) => {
          const id = promptDlg!.id;
          set((s) => ({ ...s, filters: s.filters.map((x) => (x.id !== id || x.kind !== 'members' ? x : prompt ? { ...x, prompt } : (({ prompt: _, ...rest }) => rest)(x))) }));
          setPromptDlg(null);
        }}
      />
      <MdxDialog open={mdxDlg} onClose={() => setMdxDlg(false)} mdx={result.mdx ?? ''} cube={meta.cube} />
      <FileDialog open={openDlg} onOpenChange={setOpenDlg} mode="open" extensions={['xview', 'xtable', 'xboard']} title={t('files.open')} initialPath={file.path ?? undefined} onChoose={(p) => window.location.assign(studioUrl(null, p, 'edit'))} />
      <FileDialog open={file.saveAsOpen} onOpenChange={file.setSaveAsOpen} mode="save" extensions={['xview']} title={t('files.saveAs')} initialPath={file.path ?? undefined} defaultName={file.path ? file.path.split('/').pop() : safeName(spec.title)} onChoose={file.saveAsTo} />
    </div>
  );
}

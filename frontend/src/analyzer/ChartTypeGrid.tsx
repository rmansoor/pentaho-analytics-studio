/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import {
  ChartArea,
  ChartBar,
  ChartBarStacked,
  ChartCandlestick,
  ChartColumn,
  ChartColumnBig,
  ChartColumnIncreasing,
  ChartColumnStacked,
  ChartLine,
  ChartNoAxesCombined,
  ChartPie,
  ChartScatter,
  CircleDot,
  Donut,
  Gauge,
  Globe,
  Grid3x3,
  Hash,
  Layers,
  LayoutGrid,
  Map,
  MapPin,
  Percent,
  Radar,
  Sun,
  Table2,
  TrendingUp,
  type LucideIcon,
} from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { Pop, cx } from '@studio/common/components/ui';
import { NEEDS_SUMS_HINT, type ChartTypeInfo } from '@studio/common/lib/chart';
import type { ChartType } from '@studio/common/lib/types';

/** A small picture for each chart type, so the grid shows what each looks like (CWBA-785 AN3). */
export const CHART_ICONS: Record<ChartType, LucideIcon> = {
  table: Table2,
  column: ChartColumnBig,
  stackedColumn: ChartColumnStacked,
  pctColumn: Percent,
  bar: ChartBar,
  stackedBar: ChartBarStacked,
  pctBar: Layers,
  combo: ChartNoAxesCombined,
  waterfall: ChartColumnIncreasing,
  line: ChartLine,
  area: ChartArea,
  stackedArea: TrendingUp,
  radar: Radar,
  pie: ChartPie,
  donut: Donut,
  treemap: LayoutGrid,
  sunburst: Sun,
  funnel: ChartColumn,
  scatter: ChartScatter,
  bubble: CircleDot,
  heatmap: Grid3x3,
  boxplot: ChartCandlestick,
  geomap: Globe,
  usmap: Map,
  regionmap: Map,
  pointmap: MapPin,
  gauge: Gauge,
  kpi: Hash,
};

/**
 * Every chart type at once, in one grid of pictures grouped as before (CWBA-785 AN3), instead of a menu of groups
 * with a submenu each. A type that can't show the chosen measures stays visible, dimmed, with the reason.
 */
export function ChartTypeGrid({ trigger, choices, value, onChoose, label }: {
  trigger: ReactNode;
  choices: (ChartTypeInfo & { blocked: boolean })[];
  value: string;
  onChoose: (id: ChartType) => void;
  label: string;
}) {
  const [open, setOpen] = useState(false);
  const groups = [...new Set(choices.filter((c) => c.group !== 'Table').map((c) => c.group))];
  return (
    <Pop trigger={trigger} open={open} onOpenChange={setOpen} className="w-[26rem] max-w-[calc(100vw-1rem)]" label={label}>
      <div className="max-h-[70vh] space-y-3 overflow-y-auto">
        {groups.map((g) => {
          const items = choices.filter((c) => c.group === g);
          return (
            <section key={g} aria-label={items[0].groupLabel}>
              <h3 className="mb-1 text-xs font-semibold text-ink-soft">{items[0].groupLabel}</h3>
              <div role="radiogroup" aria-label={items[0].groupLabel} className="grid grid-cols-4 gap-1">
                {items.map((c) => {
                  const Icon = CHART_ICONS[c.id] ?? ChartColumnBig;
                  const off = c.blocked && value !== c.id;
                  return (
                    <button
                      key={c.id}
                      type="button"
                      role="radio"
                      aria-checked={value === c.id}
                      disabled={off}
                      title={c.blocked ? `${c.label} (${NEEDS_SUMS_HINT})` : c.label}
                      onClick={() => {
                        onChoose(c.id);
                        setOpen(false);
                      }}
                      className={cx(
                        'flex flex-col items-center gap-1 rounded-md border px-1 py-2 text-center text-xs leading-tight',
                        value === c.id ? 'border-accent bg-accent-soft text-accent-strong' : 'border-line text-ink hover:border-accent hover:bg-sunken',
                        off && 'cursor-not-allowed opacity-40 hover:border-line hover:bg-transparent',
                      )}
                    >
                      <Icon size={22} aria-hidden="true" strokeWidth={1.6} />
                      <span className="line-clamp-2">{c.label}</span>
                    </button>
                  );
                })}
              </div>
            </section>
          );
        })}
      </div>
    </Pop>
  );
}

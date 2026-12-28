/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { useQuery } from '@tanstack/react-query';
import { ChevronDown, Link2, SlidersHorizontal } from 'lucide-react';
import { useState } from 'react';
import { Button, Field, IconButton, Modal, Pop, Spinner, Toggle, cx, inputCls, toast } from '@studio/common/components/ui';
import { olapApi } from '@studio/common/lib/api';
import type { ParamValue } from '@studio/common/lib/types';
import { analyticsTexts as t } from '../i18n/analytics';
import { withNodes } from './withNodes';
import { currentMembers, type MemberFilter, type PromptFilter, type PromptValues } from './prompts';

/**
 * The viewer's prompts (CWBA-202): one control per filter the author marked "Ask viewers", shown above the analysis
 * in view mode. Choosing members re-runs the query; "Copy link" shares the analysis with these choices.
 */
export function PromptBar({ prompts, values, catalog, cube, onChange, onReset, changed }: {
  prompts: PromptFilter[];
  values: PromptValues;
  catalog: string;
  cube: string;
  onChange: (id: string, v: ParamValue[]) => void;
  onReset: () => void;
  changed: boolean;
}) {
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(window.location.href);
      toast(t('prompts.copied'));
    } catch {
      window.prompt(t('prompts.copyThis'), window.location.href);
    }
  };
  return (
    <div role="region" aria-label={t('prompts.region')} className="no-print flex flex-wrap items-end gap-3 border-b border-line bg-surface px-3 py-2">
      {prompts.map((f) => (
        <MemberPicker key={f.id} filter={f} value={currentMembers(f, values)} catalog={catalog} cube={cube} onChange={(v) => onChange(f.id, v)} />
      ))}
      <span className="ml-auto flex items-center gap-1">
        {changed && <Button size="sm" variant="ghost" onClick={onReset}>{t('prompts.reset')}</Button>}
        <IconButton label={t('prompts.copyLink')} onClick={copy}><Link2 size={15} /></IconButton>
      </span>
    </div>
  );
}

const summary = (v: ParamValue[]) => (!v.length ? t('prompts.all') : v.length <= 2 ? v.map((m) => m.c).join(', ') : t('prompts.andMore', { first: v[0].c, count: v.length - 1 }));

function MemberPicker({ filter, value, catalog, cube, onChange }: { filter: PromptFilter; value: ParamValue[]; catalog: string; cube: string; onChange: (v: ParamValue[]) => void }) {
  const [q, setQ] = useState('');
  const [open, setOpen] = useState(false);
  const first = useQuery({ queryKey: ['members', catalog, cube, filter.level], queryFn: () => olapApi.members(catalog, cube, filter.level, undefined, 500), enabled: open, staleTime: 5 * 60_000 });
  // a long list is searched on the server; a short one is filtered here
  const needle = q.trim();
  const searched = useQuery({
    queryKey: ['members', catalog, cube, filter.level, needle],
    queryFn: () => olapApi.members(catalog, cube, filter.level, needle, 200),
    enabled: open && !!first.data?.truncated && needle.length > 0,
    staleTime: 60_000,
  });
  const list = (searched.data ?? first.data)?.members.filter((m) => !needle || first.data?.truncated || m.c.toLowerCase().includes(needle.toLowerCase())) ?? [];
  const has = (u: string) => value.some((v) => v.u === u);
  const pick = (m: { u: string; c: string }) => {
    if (filter.prompt.multi) onChange(has(m.u) ? value.filter((v) => v.u !== m.u) : [...value, { u: m.u, c: m.c }]);
    else onChange(has(m.u) ? [] : [{ u: m.u, c: m.c }]);
  };
  const exclude = filter.mode === 'exclude';
  return (
    <div className="min-w-44">
      <div className="mb-0.5 text-xs text-ink-soft">{exclude ? t('prompts.leaveOut', { label: filter.prompt.label }) : filter.prompt.label}</div>
      <Pop
        trigger={
          <button className={cx(inputCls, 'flex h-8 w-56 items-center justify-between text-left')} aria-label={filter.prompt.label} onClick={() => setOpen(true)}>
            <span className="truncate">{exclude && !value.length ? t('prompts.nothingLeftOut') : summary(value)}</span>
            <ChevronDown size={14} className="shrink-0 text-ink-faint" />
          </button>
        }
      >
        <input type="search" autoFocus className={cx(inputCls, 'mb-2')} placeholder={t('prompts.search')} aria-label={t('prompts.searchIn', { label: filter.prompt.label })} value={q} onChange={(e) => setQ(e.target.value)} />
        <div className="max-h-64 overflow-auto" role="listbox" aria-multiselectable={filter.prompt.multi} aria-label={t('prompts.members', { label: filter.prompt.label })}>
          <label className="flex cursor-pointer items-center gap-2 py-0.5 text-sm">
            <input type={filter.prompt.multi ? 'checkbox' : 'radio'} name={filter.id} checked={!value.length} onChange={() => onChange([])} /> {exclude ? t('prompts.nothing') : t('prompts.all')}
          </label>
          {first.isLoading && <Spinner />}
          {list.map((m) => (
            <label key={m.u} className="flex cursor-pointer items-center gap-2 py-0.5 text-sm" role="option" aria-selected={has(m.u)}>
              <input type={filter.prompt.multi ? 'checkbox' : 'radio'} name={filter.id} checked={has(m.u)} onChange={() => pick(m)} /> {m.c}
            </label>
          ))}
          {first.data?.truncated && !needle && <p className="mt-1 text-xs text-ink-faint">{t('prompts.showingFirst', { count: first.data.members.length })}</p>}
        </div>
      </Pop>
    </div>
  );
}

/** The author's side: make a member filter a prompt, with its label and single or several choices. */
export function PromptDialog({ filter, onClose, onSave }: { filter: MemberFilter | null; onClose: () => void; onSave: (prompt: { label: string; multi: boolean } | undefined) => void }) {
  const [label, setLabel] = useState('');
  const [multi, setMulti] = useState(true);
  const [seen, setSeen] = useState<string | null>(null);
  if (filter && seen !== filter.id) {
    setSeen(filter.id);
    setLabel(filter.prompt?.label ?? filter.caption);
    setMulti(filter.prompt?.multi ?? filter.members.length !== 1);
  }
  return (
    <Modal
      open={!!filter}
      onOpenChange={(o) => !o && onClose()}
      title={t('promptDialog.title')}
      description={t('promptDialog.description')}
      width={460}
      footer={
        <>
          {filter?.prompt && <Button variant="ghost" className="mr-auto" onClick={() => onSave(undefined)}>{t('promptDialog.stop')}</Button>}
          <Button onClick={onClose}>{t('promptDialog.cancel')}</Button>
          <Button variant="primary" disabled={!label.trim()} onClick={() => onSave({ label: label.replace(/\s+/g, ' ').trim().slice(0, 60), multi })}><SlidersHorizontal size={14} /> {t('promptDialog.save')}</Button>
        </>
      }
    >
      <Field label={t('promptDialog.label')} hint={t('promptDialog.labelHint')}>
        <input className={inputCls} value={label} maxLength={60} onChange={(e) => setLabel(e.target.value)} autoFocus />
      </Field>
      <Toggle checked={multi} onChange={setMulti} label={t('promptDialog.multi')} />
      {filter?.mode === 'exclude' && <p className="mt-2 text-xs text-ink-soft">{t('promptDialog.exclude')}</p>}
      {filter && <p className="mt-2 text-xs text-ink-soft">{withNodes((v) => t('promptDialog.link', v), { byId: <code>f.{filter.id}=</code>, byName: <code>f.{(label || filter.caption).trim().toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '')}=</code> })}</p>}
    </Modal>
  );
}

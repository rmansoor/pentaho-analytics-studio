import { useEffect, useState } from 'react';
import { currentUser, homeFolder } from '../lib/repo';
import { buildScheduleRequest, createSchedule, scheduleProblem, type Repeat, type ScheduleForm } from '../lib/schedule';
import { Button, Field, Modal, Select, Toggle, cx, inputCls, toast } from './ui';

const DAYS = [
  { v: 2, l: 'Mon' },
  { v: 3, l: 'Tue' },
  { v: 4, l: 'Wed' },
  { v: 5, l: 'Thu' },
  { v: 6, l: 'Fri' },
  { v: 7, l: 'Sat' },
  { v: 1, l: 'Sun' },
];

/**
 * Creates a Pentaho schedule for a saved .xview/.xtable. The server runs it with the plugin's
 * background action and writes a PDF or CSV to the output folder (and emails it if asked).
 */
export function ScheduleDialog({
  open,
  onClose,
  path,
  title,
  format,
  onFormat,
}: {
  open: boolean;
  onClose: () => void;
  path: string | null;
  title: string;
  format: 'pdf' | 'csv';
  onFormat: (f: 'pdf' | 'csv') => void;
}) {
  const today = new Date();
  const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  const [f, setF] = useState<ScheduleForm>({
    name: title,
    repeat: 'weekly',
    startDate: iso(today),
    time: '07:00',
    weekdays: [2],
    dayOfMonth: 1,
    outputFolder: '/home',
    email: { enabled: false, to: '', subject: '', message: '' },
  });
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    if (!open) return;
    homeFolder().then((h) => setF((x) => ({ ...x, name: title, outputFolder: h })));
  }, [open, title]);
  const problem = !path ? 'Save the file first: schedules run the saved version.' : scheduleProblem(f);
  const set = (p: Partial<ScheduleForm>) => setF((x) => ({ ...x, ...p }));

  const submit = async () => {
    if (problem || !path) return;
    setBusy(true);
    try {
      const owner = await currentUser();
      const body = buildScheduleRequest(f, path, owner, `${f.name}.${format}`);
      await createSchedule(body);
      toast(`Scheduled “${f.name}”. Output goes to ${f.outputFolder}${f.email.enabled ? ' and by email' : ''}.`);
      onClose();
    } catch (e) {
      toast((e as Error).message, 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={open}
      onOpenChange={(o) => !o && onClose()}
      title="Schedule"
      description="Runs this file on the server on a timetable and saves the result, optionally emailing it. Manage schedules in the console’s Schedules page."
      width={560}
      footer={
        <>
          <span className="mr-auto self-center text-xs text-danger">{problem}</span>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" disabled={!!problem || busy} onClick={submit}>{busy ? 'Scheduling…' : 'Create schedule'}</Button>
        </>
      }
    >
      <Field label="Schedule name"><input className={inputCls} value={f.name} onChange={(e) => set({ name: e.target.value })} /></Field>
      <div className="grid grid-cols-3 gap-2">
        <Field label="Repeat">
          <Select value={f.repeat} onChange={(repeat: Repeat) => set({ repeat })} options={[{ value: 'once', label: 'Once' }, { value: 'daily', label: 'Daily' }, { value: 'weekly', label: 'Weekly' }, { value: 'monthly', label: 'Monthly' }]} />
        </Field>
        <Field label={f.repeat === 'once' ? 'Date' : 'Starting'}><input className={inputCls} type="date" value={f.startDate} onChange={(e) => set({ startDate: e.target.value })} /></Field>
        <Field label="Time"><input className={inputCls} type="time" value={f.time} onChange={(e) => set({ time: e.target.value })} /></Field>
      </div>
      {f.repeat === 'weekly' && (
        <div className="mb-3 flex flex-wrap gap-1" role="group" aria-label="Days of the week">
          {DAYS.map((d) => (
            <button key={d.v} className={cx('rounded-full border px-3 py-1 text-xs font-medium', f.weekdays.includes(d.v) ? 'border-accent bg-accent text-white' : 'border-line hover:bg-sunken')} onClick={() => set({ weekdays: f.weekdays.includes(d.v) ? f.weekdays.filter((x) => x !== d.v) : [...f.weekdays, d.v] })}>
              {d.l}
            </button>
          ))}
        </div>
      )}
      {f.repeat === 'monthly' && <Field label="Day of month"><input className={cx(inputCls, 'w-24')} inputMode="numeric" value={f.dayOfMonth} onChange={(e) => set({ dayOfMonth: Number(e.target.value) || 0 })} /></Field>}
      <div className="grid grid-cols-[1fr_140px] gap-2">
        <Field label="Save output to folder"><input className={cx(inputCls, 'font-mono text-xs')} value={f.outputFolder} onChange={(e) => set({ outputFolder: e.target.value })} /></Field>
        <Field label="Format"><Select value={format} onChange={onFormat} options={[{ value: 'pdf', label: 'PDF' }, { value: 'csv', label: 'CSV' }]} /></Field>
      </div>
      <div className="rounded-lg border border-line p-3">
        <Toggle checked={f.email.enabled} onChange={(enabled) => set({ email: { ...f.email, enabled } })} label="Also email the result" />
        {f.email.enabled && (
          <div className="mt-2">
            <Field label="To" hint="Separate several addresses with commas. Uses the server’s mail settings."><input className={inputCls} value={f.email.to} onChange={(e) => set({ email: { ...f.email, to: e.target.value } })} placeholder="team@example.com" /></Field>
            <Field label="Subject"><input className={inputCls} value={f.email.subject} onChange={(e) => set({ email: { ...f.email, subject: e.target.value } })} placeholder={f.name} /></Field>
            <Field label="Message"><textarea className={cx(inputCls, 'h-16 py-1.5')} value={f.email.message} onChange={(e) => set({ email: { ...f.email, message: e.target.value } })} /></Field>
          </div>
        )}
      </div>
    </Modal>
  );
}

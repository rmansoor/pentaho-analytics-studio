import { CONTEXT, send } from './api';

/**
 * Scheduler plugin REST (v1): POST {ctx}/plugin/scheduler-plugin/api/scheduler/job.
 * Encoding matches what the GWT and Helix schedule dialogs send:
 *  - once / daily  -> simpleJobTrigger { uiPassParam, repeatInterval (s), repeatCount, start* }
 *  - weekly / monthly -> cronJobTrigger { uiPassParam: "CRON", cronString, start* }
 *  Weekdays are Quartz numbers (SUN=1..SAT=7). startYear = year-1900, startMonth = month-1.
 *  Email goes in as _SCH_EMAIL_* job parameters; the owner as ActionAdapterQuartzJob-ActionUser.
 */
export type Repeat = 'once' | 'daily' | 'weekly' | 'monthly';

export interface ScheduleForm {
  name: string;
  repeat: Repeat;
  startDate: string; // yyyy-mm-dd
  time: string; // HH:mm
  weekdays: number[]; // 1..7, Sunday = 1
  dayOfMonth: number;
  outputFolder: string;
  email: { enabled: boolean; to: string; subject: string; message: string };
}

const param = (name: string, value: string) => ({ name, type: 'string', stringValue: [value] });

/**
 * Seven-field Quartz cron (sec min hour day-of-month month day-of-week YEAR). The year field is
 * optional for Quartz, but the 11.1 scheduler's ComplexJobTrigger parser rejects six-field
 * expressions (ERROR_0001), and a bad trigger breaks getJobs for every user.
 */
export function cronFor(f: ScheduleForm): string {
  const [h, m] = f.time.split(':').map(Number);
  if (f.repeat === 'weekly') return `0 ${m} ${h} ? * ${[...new Set(f.weekdays)].sort((a, b) => a - b).join(',')} *`;
  return `0 ${m} ${h} ${f.dayOfMonth} * ? *`;
}

export function buildScheduleRequest(f: ScheduleForm, inputFile: string, owner: string, attachmentName: string) {
  const [year, month, day] = f.startDate.split('-').map(Number);
  const [hour, minute] = f.time.split(':').map(Number);
  const start = { startHour: hour, startMin: minute, startYear: year - 1900, startMonth: month - 1, startDay: day };
  const trigger =
    f.repeat === 'once' || f.repeat === 'daily'
      ? {
          simpleJobTrigger: {
            uiPassParam: f.repeat === 'once' ? 'RUN_ONCE' : 'DAILY',
            repeatInterval: f.repeat === 'once' ? 0 : 86400,
            repeatCount: f.repeat === 'once' ? 0 : -1,
            ...start,
            endTime: null,
          },
        }
      : { cronJobTrigger: { uiPassParam: 'CRON', cronString: cronFor(f), ...start, endTime: null } };
  const email = f.email.enabled
    ? [
        param('_SCH_EMAIL_TO', f.email.to.trim()),
        param('_SCH_EMAIL_CC', ''),
        param('_SCH_EMAIL_BCC', ''),
        param('_SCH_EMAIL_SUBJECT', f.email.subject.trim() || f.name),
        param('_SCH_EMAIL_MESSAGE', f.email.message.trim()),
        param('_SCH_EMAIL_ATTACHMENT_NAME', attachmentName),
      ]
    : [];
  return {
    jobName: f.name.trim(),
    inputFile,
    outputFile: f.outputFolder,
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
    ...trigger,
    jobParameters: [...email, param('ActionAdapterQuartzJob-ActionUser', owner)],
  };
}

export function scheduleProblem(f: ScheduleForm): string | null {
  if (!f.name.trim()) return 'Give the schedule a name.';
  if (/[\\/:*?"<>|]/.test(f.name)) return 'The name cannot contain \\ / : * ? " < > |';
  if (!/^\d{4}-\d{2}-\d{2}$/.test(f.startDate) || !/^\d{2}:\d{2}$/.test(f.time)) return 'Choose a start date and time.';
  if (f.repeat === 'weekly' && !f.weekdays.length) return 'Pick at least one day of the week.';
  if (f.repeat === 'monthly' && !(f.dayOfMonth >= 1 && f.dayOfMonth <= 31)) return 'Day of month must be 1–31.';
  if (!f.outputFolder.startsWith('/')) return 'Choose an output folder.';
  if (f.email.enabled && !/^[^\s@,;]+@[^\s@,;]+\.[^\s@,;]+(\s*[,;]\s*[^\s@,;]+@[^\s@,;]+\.[^\s@,;]+)*$/.test(f.email.to.trim()))
    return 'Enter one or more valid email addresses.';
  return null;
}

export async function createSchedule(body: unknown): Promise<string> {
  const res = await send('POST', `${CONTEXT}/plugin/scheduler-plugin/api/scheduler/job`, {
    body: JSON.stringify(body),
    headers: { 'Content-Type': 'application/json', Accept: 'text/plain' },
  });
  const text = await res.text();
  if (!res.ok) throw new Error(text && !text.startsWith('<') ? text : `Scheduling failed (${res.status})`);
  return text; // job id
}

/** Downloads a server-rendered export (PDF/CSV) of a Studio document. */
export async function serverExport(format: 'pdf' | 'csv', file: unknown, fileName: string, chartPng?: string | null) {
  const res = await send('POST', `${CONTEXT}/plugin/analytics-studio/api/export/${format}`, {
    body: JSON.stringify({ file, chartPng: chartPng ?? null }),
    headers: { 'Content-Type': 'application/json' },
  });
  if (!res.ok) {
    let msg = await res.text();
    try {
      msg = JSON.parse(msg).error ?? msg;
    } catch {
      /* text */
    }
    throw new Error(msg || `Export failed (${res.status})`);
  }
  const blob = await res.blob();
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}

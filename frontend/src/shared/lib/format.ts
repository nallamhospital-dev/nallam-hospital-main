// docs/ai/11 "Formatting": every screen and print uses these, never hand-made formats.
const HOSPITAL_TIME_ZONE = 'Asia/Kolkata';

const rupees = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

const dateFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: HOSPITAL_TIME_ZONE,
  day: '2-digit',
  month: 'short',
  year: 'numeric',
});

const timeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: HOSPITAL_TIME_ZONE,
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});

/**
 * ₹1,23,456.00. Money arrives from the API as a decimal string ("1234.50"); it is formatted as a
 * string so no float rounding ever touches it.
 */
export function formatRupees(amount: `${number}` | number): string {
  return rupees.format(amount);
}

/** 06 Dec 2026. Accepts an ISO date ("2026-12-06") or date-time. */
export function formatDate(value: string | Date): string {
  return dateFormat.format(toDate(value));
}

/** The demo's relTime(): "just now", "5 min ago", "3 h ago", "2 d ago", then the date. */
export function formatRelative(value: string | Date, now: Date = new Date()): string {
  const seconds = (now.getTime() - toDate(value).getTime()) / 1000;
  if (seconds < 60) return 'just now';
  if (seconds < 3600) return `${String(Math.floor(seconds / 60))} min ago`;
  if (seconds < 86400) return `${String(Math.floor(seconds / 3600))} h ago`;
  if (seconds < 86400 * 7) return `${String(Math.floor(seconds / 86400))} d ago`;
  return formatDate(value);
}

/** 06 Dec 2026, 10:15 (IST). */
export function formatDateTime(value: string | Date): string {
  const date = toDate(value);
  return `${dateFormat.format(date)}, ${timeFormat.format(date)}`;
}

const longDateFormat = new Intl.DateTimeFormat('en-IN', {
  timeZone: HOSPITAL_TIME_ZONE,
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
});

const hourFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: HOSPITAL_TIME_ZONE,
  hour: 'numeric',
  hourCycle: 'h23',
});

/** Friday, 11 December 2026 (the Home greeting line, as the demo). */
export function formatLongDate(value: string | Date): string {
  return longDateFormat.format(toDate(value));
}

const dayFormat = new Intl.DateTimeFormat('en-CA', {
  timeZone: HOSPITAL_TIME_ZONE,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
});

/** Today at the hospital as a date box keeps it ("2026-12-06"). */
export function today(): string {
  return dayFormat.format(new Date());
}

/** The hour (0–23) at the hospital, whatever the browser's own time zone. */
export function hospitalHour(value: string | Date): number {
  return Number(hourFormat.format(toDate(value)));
}

/** +91 98431 20011 for an Indian mobile number; anything else is returned trimmed. */
export function formatPhone(phone: string): string {
  const digits = phone.replace(/\D/g, '');
  const local = digits.length === 12 && digits.startsWith('91') ? digits.slice(2) : digits;
  // Indian mobile numbers are 10 digits starting 6–9; landlines (0 + STD code) stay as typed.
  if (!/^[6-9]\d{9}$/.test(local)) {
    return phone.trim();
  }
  return `+91 ${local.slice(0, 5)} ${local.slice(5)}`;
}

function toDate(value: string | Date): Date {
  if (value instanceof Date) {
    return value;
  }
  // A plain date is a hospital (IST) calendar day, not UTC midnight.
  const date = /^\d{4}-\d{2}-\d{2}$/.test(value)
    ? new Date(`${value}T00:00:00+05:30`)
    : new Date(value);
  if (Number.isNaN(date.getTime())) {
    throw new RangeError(`Not a date: ${value}`);
  }
  return date;
}

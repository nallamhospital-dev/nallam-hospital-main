import type { Container, LabTest } from './api';
import { ageFromParts, ageToParts, daysFrom, daysTo, type AgeUnit } from './age';

/** What is typed in the editor: every number stays text until it is saved. */
export interface RangeDraft {
  key: number;
  label: string;
  sex: 'ANY' | 'M' | 'F';
  ageFrom: string;
  ageFromUnit: AgeUnit;
  ageTo: string;
  ageToUnit: AgeUnit;
  pregnant: boolean;
  low: string;
  high: string;
  critLow: string;
  critHigh: string;
}

export interface RowDraft {
  key: number;
  name: string;
  kind: 'NUM' | 'TEXT';
  unit: string;
  low: string;
  high: string;
  critLow: string;
  critHigh: string;
  expected: string;
  ranges: RangeDraft[];
}

export interface TestDraft {
  code: string;
  name: string;
  price: string;
  department: string;
  sampleType: string;
  container: Container;
  tatHours: string;
  method: string;
  note: string;
  rxRequired: boolean;
  consentRequired: boolean;
  confidential: boolean;
  notifiable: string;
  parameters: RowDraft[];
}

export const DEPARTMENTS = [
  'Biochemistry',
  'Clinical Pathology',
  'Haematology',
  'Immunoassay',
  'Microbiology',
  'Serology',
];

/** Tests with the same tube and the same sample share a tube, so after-food blood has its own. */
export const SAMPLES: { sample: string; container: Container }[] = [
  { sample: 'Blood (EDTA)', container: 'EDTA' },
  { sample: 'Blood (Plain)', container: 'PLAIN' },
  { sample: 'Blood (Fluoride)', container: 'FLUORIDE' },
  { sample: 'Blood (Fluoride), after food', container: 'FLUORIDE' },
  { sample: 'Urine (random)', container: 'URINE' },
  { sample: 'Urine (24 hours)', container: 'URINE' },
  { sample: 'Stool', container: 'URINE' },
  { sample: 'Sputum', container: 'URINE' },
  { sample: 'Swab', container: 'PLAIN' },
];

let lastKey = 0;
const nextKey = () => ++lastKey;
const text = (v: number | string | null) => (v === null ? '' : String(v));

export const newRow = (kind: 'NUM' | 'TEXT'): RowDraft => ({
  key: nextKey(),
  name: '',
  kind,
  unit: '',
  low: '',
  high: '',
  critLow: '',
  critHigh: '',
  expected: '',
  ranges: [],
});

export const newRange = (): RangeDraft => ({
  key: nextKey(),
  label: '',
  sex: 'ANY',
  ageFrom: '',
  ageFromUnit: 'y',
  ageTo: '',
  ageToUnit: 'y',
  pregnant: false,
  low: '',
  high: '',
  critLow: '',
  critHigh: '',
});

export function toDraft(t: LabTest | null): TestDraft {
  if (!t)
    return {
      code: '',
      name: '',
      price: '',
      department: '',
      sampleType: 'Blood (Plain)',
      container: 'PLAIN',
      tatHours: '4',
      method: '',
      note: '',
      rxRequired: false,
      consentRequired: false,
      confidential: false,
      notifiable: '',
      parameters: [newRow('NUM')],
    };
  const x = t.test;
  return {
    code: x.code,
    name: x.name,
    price: text(x.price),
    department: x.department,
    sampleType: x.sampleType,
    container: x.container,
    tatHours: text(x.tatHours),
    method: text(x.method),
    note: text(x.note),
    rxRequired: x.rxRequired,
    consentRequired: x.consentRequired,
    confidential: x.confidential,
    notifiable: text(x.notifiable),
    parameters: x.parameters.map((p) => ({
      key: nextKey(),
      name: p.name,
      kind: p.kind,
      unit: text(p.unit),
      low: text(p.low),
      high: text(p.high),
      critLow: text(p.critLow),
      critHigh: text(p.critHigh),
      expected: text(p.expected),
      ranges: p.ranges.map((r) => {
        const from = ageFromParts(r.ageFromDays);
        const to = r.ageToDays === null ? null : ageToParts(r.ageToDays);
        return {
          key: nextKey(),
          label: r.label,
          sex: r.sex,
          ageFrom: text(from.v),
          ageFromUnit: from.unit,
          ageTo: to ? text(to.v) : '',
          ageToUnit: to ? to.unit : 'y',
          pregnant: r.pregnant,
          low: text(r.low),
          high: text(r.high),
          critLow: text(r.critLow),
          critHigh: text(r.critHigh),
        };
      }),
    })),
  };
}

const orNull = (v: string) => (v.trim() === '' ? null : v.trim());

/** The body the server expects. */
export const toBody = (d: TestDraft) => ({
  ...d,
  price: orNull(d.price),
  tatHours: Number(d.tatHours),
  method: orNull(d.method),
  note: orNull(d.note),
  notifiable: orNull(d.notifiable),
  parameters: d.parameters.map((p) => ({
    name: p.name,
    kind: p.kind,
    unit: orNull(p.unit),
    low: orNull(p.low),
    high: orNull(p.high),
    critLow: orNull(p.critLow),
    critHigh: orNull(p.critHigh),
    expected: orNull(p.expected),
    ranges: p.ranges.map((r) => ({
      label: r.label,
      sex: r.sex,
      ageFromDays: daysFrom(Number(r.ageFrom || 0), r.ageFromUnit),
      ageToDays: r.ageTo === '' ? null : daysTo(Number(r.ageTo), r.ageToUnit),
      pregnant: r.pregnant,
      low: orNull(r.low),
      high: orNull(r.high),
      critLow: orNull(r.critLow),
      critHigh: orNull(r.critHigh),
    })),
  })),
});

type Limits = Pick<RangeDraft, 'low' | 'high' | 'critLow' | 'critHigh'>;

function limitProblem(at: string, l: Limits): string | null {
  if (l.low.trim() === '' || l.high.trim() === '')
    return `${at}: enter both normal low and normal high.`;
  const [low, high] = [Number(l.low), Number(l.high)];
  if (low > high) return `${at}: normal low is more than normal high.`;
  if (l.critLow.trim() !== '' && Number(l.critLow) >= low)
    return `${at}: critical low must be below the normal low.`;
  if (l.critHigh.trim() !== '' && Number(l.critHigh) <= high)
    return `${at}: critical high must be above the normal high.`;
  return null;
}

const whole = (v: string) => /^\d*$/.test(v.trim());

/** The first thing still wrong, in plain words; the server checks everything again. */
export function draftProblem(d: TestDraft): string | null {
  if (!d.name.trim()) return 'Enter the test name.';
  if (!/^[A-Z0-9][A-Z0-9-]{1,11}$/.test(d.code))
    return 'Code: 2 to 12 letters, numbers or -, no spaces.';
  if (d.price.trim() === '' || !(Number(d.price) >= 0)) return 'Enter a price of ₹0 or more.';
  if (!d.department.trim()) return 'Choose the department.';
  const hours = Number(d.tatHours);
  if (!Number.isInteger(hours) || hours < 1 || hours > 720)
    return 'Report ready in: enter 1 to 720 hours.';
  if (!d.parameters.length) return 'Add at least one result row.';
  const names = new Set<string>();
  for (const [i, p] of d.parameters.entries()) {
    const name = p.name.trim();
    if (!name) return `Result row ${String(i + 1)}: enter its name.`;
    if (names.has(name.toLowerCase())) return `${name}: the name is repeated.`;
    names.add(name.toLowerCase());
    if (p.kind === 'TEXT') {
      if (!p.expected.trim()) return `${name}: enter the normal result, for example Negative.`;
      continue;
    }
    const wrong = limitProblem(name, p);
    if (wrong) return wrong;
    for (const r of p.ranges) {
      if (!r.label.trim()) return `${name}: give every range a name, for example Child 1–12 y.`;
      const at = `${name}, range ${r.label.trim()}`;
      if (!whole(r.ageFrom) || !whole(r.ageTo)) return `${at}: enter the age in whole numbers.`;
      const bad = limitProblem(at, r);
      if (bad) return bad;
    }
  }
  return null;
}
